package __PACKAGE__;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * Oura-Abruf (seit v1.6). Einziger Netzzugriff von HealthLog: nur
 * cloud.ouraring.com (Anmeldung) und api.ouraring.com (Daten, Token).
 *
 * Anmeldung per OAuth2 mit Daniels eigener Oura-App (Client-ID/-Secret tippt er
 * in HealthLog ein). Redirect wie am Laptop: http://localhost:3000/callback -
 * HealthLog lauscht dafuer kurz auf 127.0.0.1:3000, der Browser liefert den Code
 * dorthin. Tokens liegen nur in den SharedPreferences "oura" (MODE_PRIVATE,
 * nicht in der Web-App). Refresh-Tokens gelten nur einmal: jeder Refresh
 * speichert sofort das neue Paar.
 */
final class OuraClient {
    private static final String TAG = "OuraClient";
    private static final String UA = "HealthLog/1.6.5 (Android)";
    private static final String AUTH = "https://cloud.ouraring.com/oauth/authorize";
    private static final String TOKEN = "https://api.ouraring.com/oauth/token";
    private static final String API = "https://api.ouraring.com/v2/usercollection/";
    static final String REDIRECT = "http://localhost:3000/callback";
    private static final int PORT = 3000;
    private static final String SCOPES = "daily heartrate personal spo2 workout";
    // Seit v2.6 (Koerper-Alter): Gefaessalter und VO2max brauchen zusaetzlich heart_health.
    // Nur auf Wunsch angefragt ("Herz-Daten freischalten"); fehlt die Freigabe, laeuft alles andere wie bisher.
    private static final String SCOPES_HEART = SCOPES + " heart_health";
    static final String[] HEART = { "daily_cardiovascular_age", "vO2_max" };
    static final String[] ENDPOINTS = { "sleep", "daily_sleep", "daily_readiness", "daily_activity", "daily_spo2", "daily_stress", "workout" };   // workout seit 2.17 (Oura tief)
    private static volatile ServerSocket server;

    private OuraClient() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("oura", Context.MODE_PRIVATE); }

    static void setClient(Context c, String id, String secret) {
        p(c).edit().putString("id", id == null ? "" : id.trim()).putString("secret", secret == null ? "" : secret.trim()).apply();
    }

    static void logout(Context c) { p(c).edit().remove("access").remove("refresh").remove("exp").remove("scope").apply(); }

    /** {client, connected, exp} - nie die Geheimnisse selbst. */
    static String status(Context c) {
        SharedPreferences s = p(c);
        try {
            return new JSONObject().put("client", !s.getString("id", "").isEmpty() && !s.getString("secret", "").isEmpty())
                    .put("connected", !s.getString("refresh", "").isEmpty()).put("exp", s.getLong("exp", 0)).put("scope", s.getString("scope", "")).toString();
        } catch (Exception e) { return "{}"; }
    }

    interface Done { void done(boolean ok, String err); }

    /** Browser zur Oura-Anmeldung oeffnen und auf den Rueckruf warten (max. 10 min). */
    static void login(final Activity a, final Done cb) { login(a, cb, false); }

    static void login(final Activity a, final Done cb, final boolean heart) {
        final SharedPreferences s = p(a);
        final String id = s.getString("id", ""), secret = s.getString("secret", "");
        if (id.isEmpty() || secret.isEmpty()) { cb.done(false, "Client-ID und Secret fehlen"); return; }
        s.edit().remove("scope").apply();
        byte[] rnd = new byte[16];
        new SecureRandom().nextBytes(rnd);
        StringBuilder sb = new StringBuilder();
        for (byte b : rnd) sb.append(String.format("%02x", b));
        final String state = sb.toString();
        // PKCE (von Oura empfohlen): Verifier 64 Zeichen, Challenge = base64url(SHA-256), ohne Polsterung
        byte[] vr = new byte[48];
        new SecureRandom().nextBytes(vr);
        final String verifier = android.util.Base64.encodeToString(vr, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
        String challenge;
        try {
            challenge = android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)),
                    android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
        } catch (Exception e) { cb.done(false, "SHA-256 fehlt"); return; }
        closeServer();
        final ServerSocket ss;
        try {
            ss = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"));
            ss.setSoTimeout(10 * 60 * 1000);
            server = ss;
        } catch (Exception e) {
            cb.done(false, "Port 3000 belegt");
            return;
        }
        new Thread(() -> {
            String err = null;
            try {
                while (true) {
                    try (Socket so = ss.accept()) {
                        so.setSoTimeout(5000);   // Chrome oeffnet Verbindungen auf Vorrat, ohne etwas zu senden
                        BufferedReader r = new BufferedReader(new InputStreamReader(so.getInputStream(), StandardCharsets.UTF_8));
                        String line;
                        try { line = r.readLine(); } catch (java.io.IOException e) { continue; }   // stumme Verbindung: auf die naechste warten
                        String path = line == null ? "" : line.split(" ").length > 1 ? line.split(" ")[1] : "";
                        if (!path.startsWith("/callback")) { reply(so, 404, "Nicht gefunden"); continue; }
                        String code = query(path, "code"), st = query(path, "state"), e = query(path, "error");
                        if (e != null) { err = "Oura: " + e; reply(so, 200, "Anmeldung abgebrochen."); break; }
                        if (code == null || !state.equals(st)) { err = "Antwort passt nicht"; reply(so, 400, "Antwort passt nicht."); break; }
                        reply(so, 200, null);
                        String body = "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(REDIRECT)
                                + "&client_id=" + enc(id) + "&client_secret=" + enc(secret) + "&code_verifier=" + enc(verifier);
                        if (!saveTokens(a, post(TOKEN, body))) err = "Token-Tausch fehlgeschlagen (" + (lastPostErr.isEmpty() ? "Antwort ohne Token" : lastPostErr) + ")";
                        break;
                    }
                }
            } catch (java.net.SocketTimeoutException e) {
                err = "Zeit abgelaufen";
            } catch (Exception e) {
                Log.w(TAG, "Anmeldung", e);
                err = ss.isClosed() ? "abgebrochen" : "Fehler bei der Anmeldung";
            } finally {
                closeServer(ss);   // nur den eigenen: inzwischen kann eine neue Anmeldung laufen
            }
            cb.done(err == null, err);
        }, "OuraLogin").start();
        Uri u = Uri.parse(AUTH + "?response_type=code&client_id=" + enc(id) + "&redirect_uri=" + enc(REDIRECT)
                + "&scope=" + enc(heart ? SCOPES_HEART : SCOPES) + "&state=" + enc(state) + "&code_challenge=" + enc(challenge) + "&code_challenge_method=S256");
        a.runOnUiThread(() -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, u)); }
            catch (Exception e) { closeServer(); cb.done(false, "Kein Browser"); }
        });
    }

    static void closeServer() { closeServer(server); }

    private static void closeServer(ServerSocket s) {
        if (server == s) server = null;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
    }

    private static void reply(Socket so, int status, String msg) throws Exception {
        String html = "<!DOCTYPE html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                + "<body style='font:18px system-ui;background:#12171E;color:#E8EDF2;padding:24px'>"
                + (msg != null ? "<p>" + msg + "</p>" : "<h2>HealthLog ist mit Oura verbunden.</h2><p>Du kannst diesen Tab schliessen.</p>")
                + "<p><a style='color:#3FB6A8;font-size:20px' href='intent://oura#Intent;scheme=healthlog;package=com.daniel.healthlog;end'>Zurueck zu HealthLog</a></p></body>";
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        OutputStream os = so.getOutputStream();
        os.write(("HTTP/1.1 " + status + " OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        os.write(b);
        os.flush();
    }

    private static String query(String path, String key) {
        int q = path.indexOf('?');
        if (q < 0) return null;
        for (String kv : path.substring(q + 1).split("&")) {
            int i = kv.indexOf('=');
            if (i > 0 && kv.substring(0, i).equals(key)) {
                try { return URLDecoder.decode(kv.substring(i + 1), "UTF-8"); } catch (Exception e) { return null; }
            }
        }
        return null;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; }
    }

    private static synchronized boolean saveTokens(Context c, String json) {
        if (json == null) return false;
        try {
            JSONObject j = new JSONObject(json);
            String at = j.optString("access_token", ""), rt = j.optString("refresh_token", "");
            if (at.isEmpty()) return false;
            SharedPreferences.Editor e = p(c).edit().putString("access", at)
                    .putLong("exp", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000L);
            if (!rt.isEmpty()) e.putString("refresh", rt);
            String sc = j.optString("scope", "");
            if (!sc.isEmpty()) e.putString("scope", sc);
            e.commit();
            return true;
        } catch (Exception e) { return false; }
    }

    /** Gueltiger Access-Token oder null (dann ist eine neue Anmeldung noetig). */
    private static synchronized String token(Context c, boolean force) {
        SharedPreferences s = p(c);
        String at = s.getString("access", "");
        if (!force && !at.isEmpty() && s.getLong("exp", 0) - System.currentTimeMillis() > 5 * 60 * 1000) return at;
        String rt = s.getString("refresh", "");
        if (rt.isEmpty()) { lastPostErr = "kein Refresh-Token"; return null; }
        String body = "grant_type=refresh_token&refresh_token=" + enc(rt) + "&client_id=" + enc(s.getString("id", ""))
                + "&client_secret=" + enc(s.getString("secret", ""));
        lastPostErr = "";
        String res = post(TOKEN, body);
        if (!saveTokens(c, res)) {
            if (lastPostErr.isEmpty()) lastPostErr = "Antwort ohne Token";
            Log.w(TAG, "Refresh fehlgeschlagen");
            return null;
        }
        return p(c).getString("access", "");
    }

    static volatile String lastPostErr = "", lastGetErr = "";

    /** Kurzer Fehlergrund aus Ouras Fehlerantwort (error/detail/error_description), ohne sonstigen Inhalt. */
    private static String errWhy(HttpURLConnection h) {
        try {
            InputStream es = h.getErrorStream();
            if (es == null) return "";
            JSONObject o = new JSONObject(read(es));
            String w = o.optString("error", o.optString("detail", o.optString("message", "")));
            String d = o.optString("error_description", "");
            if (!d.isEmpty()) w += ": " + d;
            if (w.length() > 90) w = w.substring(0, 90);
            return w.isEmpty() ? "" : " " + w;
        } catch (Exception e) { return ""; }
    }

    private static String post(String url, String body) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setRequestMethod("POST");
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            h.setRequestProperty("User-Agent", UA);
            try (OutputStream os = h.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
            int sc = h.getResponseCode();
            if (sc / 100 != 2) {
                // Nur Ouras Fehlercode zeigen (error/error_description), nie den Antworttext oder Anfrageinhalt.
                String why = "";
                try {
                    InputStream es = h.getErrorStream();
                    if (es != null) {
                        JSONObject o = new JSONObject(read(es));
                        why = o.optString("error", o.optString("detail", ""));
                        String d = o.optString("error_description", "");
                        if (!d.isEmpty()) why += ": " + d;
                    }
                } catch (Exception ignored) { }
                if (why.length() > 90) why = why.substring(0, 90);
                lastPostErr = "HTTP " + sc + (why.isEmpty() ? "" : " " + why);
                Log.w(TAG, "POST " + lastPostErr);
                return null;
            }
            lastPostErr = "";
            return read(h.getInputStream());
        } catch (Exception e) {
            Log.w(TAG, "POST", e);
            lastPostErr = "Netz: " + e.getClass().getSimpleName();
            return null;
        } finally { if (h != null) h.disconnect(); }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    /** GET mit Token; bei 401 einmal neu holen. -1 im Status = Netzfehler. */
    private static String get(Context c, String url, int[] status) {
        for (int attempt = 0; attempt < 2; attempt++) {
            String at = token(c, attempt > 0);
            if (at == null) {
                // Kein Netz oder Stoerung bei Oura: keine neue Anmeldung verlangen
                boolean temp = lastPostErr.startsWith("Netz:") || lastPostErr.startsWith("HTTP 5") || lastPostErr.startsWith("HTTP 429");
                status[0] = temp ? -1 : 401;
                return null;
            }
            HttpURLConnection h = null;
            try {
                h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(60000);
                h.setRequestProperty("Authorization", "Bearer " + at);
                h.setRequestProperty("User-Agent", UA);
                int code = h.getResponseCode();
                status[0] = code;
                if (code / 100 != 2) lastGetErr = "HTTP " + code + errWhy(h);
                if (code == 401) continue;
                if (code / 100 != 2) return null;
                return read(h.getInputStream());
            } catch (Exception e) {
                status[0] = -1;
                return null;
            } finally { if (h != null) h.disconnect(); }
        }
        return null;
    }

    /** Alle ENDPOINTS von start bis end (JJJJ-MM-TT) als {endpoint: [records], from, to}. Fehler: {error}. */
    static String fetch(Context c, String start, String end) {
        String r = fetch(c, start, end, ENDPOINTS);
        if (!p(c).getString("scope", "").contains("heart_health")) return r;
        try {
            JSONObject o = new JSONObject(r);
            if (o.has("error")) return r;
            JSONObject h = new JSONObject(fetch(c, start, end, HEART));
            if (!h.has("error")) for (String ep : HEART) if (h.has(ep)) o.put(ep, h.get(ep));
            JSONArray hg = h.optJSONArray("gaps");
            if (hg != null) { JSONArray g = o.optJSONArray("gaps"); if (g == null) o.put("gaps", g = new JSONArray()); for (int i = 0; i < hg.length(); i++) g.put(hg.get(i)); }
            return o.toString();
        } catch (Exception e) { return r; }   // Herz-Werte sind Zugabe, nie ein Grund zum Abbruch
    }

    /**
     * Seit v2.5 (Tagesform in Morgenblatt): kompakte Werte der letzten 15 Naechte
     * {at, days:{JJJJ-MM-TT:{readiness, schlafscore, schlaf_h, hrv, ruhepuls, temp_abw,
     * bett_start, aufwachen}}} oder {error}.
     *
     * Seit 2.14: antwortet sofort aus dem Speicher (das Feld "at" zeigt das Alter) und frischt
     * im Hintergrund auf, wenn der Stand aelter als 10 Minuten ist. Nur beim allerersten Aufruf
     * ohne Speicher wird gewartet. Vorher hing der Aufrufer (Morgenblatt) bei schlechtem Netz bis
     * zu mehreren Minuten im Provider. OuraBg frischt morgens zusaetzlich auf.
     */
    static String morning(Context c) {
        final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        SharedPreferences mp = app.getSharedPreferences("oura_morning", Context.MODE_PRIVATE);
        String cached = mp.getString("json", null);
        if (cached == null) return morningFetch(app);
        if (System.currentTimeMillis() - mp.getLong("at", 0) >= 10L * 60 * 1000 && morningBusy.compareAndSet(false, true)) {
            new Thread(() -> {
                try { morningFetch(app); } catch (Exception e) { Log.w(TAG, "morning bg", e); } finally { morningBusy.set(false); }
            }, "OuraMorning").start();
        }
        return cached;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean morningBusy = new java.util.concurrent.atomic.AtomicBoolean(false);

    /** Frisch von Oura holen und speichern; bei Fehler der alte Stand oder {error}. */
    static synchronized String morningFetch(Context c) {
        SharedPreferences mp = c.getSharedPreferences("oura_morning", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        String cached = mp.getString("json", null);
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT);
            String end = f.format(new java.util.Date(now + 24L * 3600 * 1000)), start = f.format(new java.util.Date(now - 15L * 24 * 3600 * 1000));
            JSONObject raw = new JSONObject(fetch(c, start, end, new String[] { "sleep", "daily_sleep", "daily_readiness" }));
            if (raw.has("error")) return cached != null ? cached : raw.toString();
            JSONObject days = new JSONObject();
            JSONArray sl = raw.optJSONArray("sleep");
            java.util.Map<String, JSONObject> main = new java.util.HashMap<>();
            for (int i = 0; sl != null && i < sl.length(); i++) {
                JSONObject s = sl.getJSONObject(i);
                if (!"long_sleep".equals(s.optString("type")) || s.optString("day").isEmpty()) continue;
                JSONObject m = main.get(s.optString("day"));
                if (m == null || s.optInt("total_sleep_duration") > m.optInt("total_sleep_duration")) main.put(s.optString("day"), s);
            }
            for (java.util.Map.Entry<String, JSONObject> e : main.entrySet()) {
                JSONObject s = e.getValue(), d = day(days, e.getKey());
                d.put("schlaf_h", Math.round(s.optInt("total_sleep_duration") / 360.0) / 10.0);
                if (!s.isNull("average_hrv")) d.put("hrv", s.optInt("average_hrv"));
                if (!s.isNull("lowest_heart_rate")) d.put("ruhepuls", s.optInt("lowest_heart_rate"));
                String bs = s.optString("bedtime_start"), be = s.optString("bedtime_end");
                if (bs.length() >= 16) d.put("bett_start", bs.substring(11, 16));
                if (be.length() >= 16) d.put("aufwachen", be.substring(11, 16));
            }
            JSONArray r = raw.optJSONArray("daily_readiness");
            for (int i = 0; r != null && i < r.length(); i++) { JSONObject x = r.getJSONObject(i); JSONObject d = day(days, x.optString("day"));
                if (!x.isNull("score")) d.put("readiness", x.optInt("score"));
                if (!x.isNull("temperature_deviation")) d.put("temp_abw", Math.round(x.optDouble("temperature_deviation") * 100) / 100.0); }
            JSONArray ds = raw.optJSONArray("daily_sleep");
            for (int i = 0; ds != null && i < ds.length(); i++) { JSONObject x = ds.getJSONObject(i); if (!x.isNull("score")) day(days, x.optString("day")).put("schlafscore", x.optInt("score")); }
            String out = new JSONObject().put("at", now).put("days", days).toString();
            mp.edit().putString("json", out).putLong("at", now).apply();
            return out;
        } catch (Exception e) {
            Log.w(TAG, "morning", e);
            return cached != null ? cached : "{\"error\":\"Fehler\"}";
        }
    }

    private static JSONObject day(JSONObject days, String d) throws Exception {
        JSONObject o = days.optJSONObject(d);
        if (o == null) { o = new JSONObject(); days.put(d, o); }
        return o;
    }

    static String fetch(Context c, String start, String end, String[] eps) {
        JSONObject out = new JSONObject();
        try {
            lastGetErr = ""; lastPostErr = "";
            out.put("from", start).put("to", end);
            JSONArray gaps = new JSONArray();   // seit 2.14: Endpunkte, die nicht (ganz) kamen, etwa daily_stress: HTTP 429
            for (String ep : eps) {
                JSONArray all = new JSONArray();
                String next = null;
                int pages = 0;
                do {
                    Uri.Builder u = Uri.parse(API + ep).buildUpon().appendQueryParameter("start_date", start).appendQueryParameter("end_date", end);
                    if (next != null) u.appendQueryParameter("next_token", next);
                    int[] st = { 0 };
                    String res = get(c, u.build().toString(), st);
                    if (res == null) {
                        if (st[0] == 401) return new JSONObject().put("error", "anmelden").put("detail", ep + ": " + lastGetErr + (lastPostErr.isEmpty() ? "" : "; Erneuern: " + lastPostErr)).toString();
                        if (st[0] == -1) return new JSONObject().put("error", "offline").toString();
                        gaps.put(ep + ": " + (lastGetErr.isEmpty() ? "HTTP " + st[0] : lastGetErr) + (pages > 0 ? " (nach " + pages + " Seiten)" : ""));
                        break;   // einzelner Endpunkt fehlt (z. B. ohne Abo) - der Rest zaehlt, die Luecke wird gemeldet
                    }
                    JSONObject j = new JSONObject(res);
                    JSONArray d = j.optJSONArray("data");
                    if (d != null) for (int i = 0; i < d.length(); i++) all.put(d.get(i));
                    next = j.isNull("next_token") ? null : j.optString("next_token", null);
                    pages++;
                } while (next != null && !next.isEmpty() && pages < 40);
                out.put(ep, all);
            }
            if (gaps.length() > 0) out.put("gaps", gaps);
            return out.toString();
        } catch (Exception e) {
            Log.w(TAG, "Abruf", e);
            try { return new JSONObject().put("error", "Fehler").toString(); } catch (Exception x) { return "{\"error\":\"Fehler\"}"; }
        }
    }
}
