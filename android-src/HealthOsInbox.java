package __PACKAGE__;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;
import java.util.Map;

/**
 * Briefkasten fuer den Health-OS-Tagesbericht. Die anderen Apps (Koerper-Labor,
 * Gym-Coach, Reha-Coach, Breathe Well, Sehkraft, Lichtblick, Sorgenkompass)
 * legen hier still ihren heutigen Exporttext ab (HealthOsBridge.java ->
 * content://com.daniel.healthlog.inbox/day, Werte date + text). HealthLog
 * buendelt ihn mit dem eigenen HEALTHLOG-Text zu einem Bericht fuer Claude.
 *
 * Annehmen nur von Apps mit derselben Signatur (Daniels Schluessel): fremde
 * Apps bekommen eine SecurityException. Je App und Tag gilt der neueste Text;
 * aufgehoben werden 14 Tage.
 *
 * Seit v1.3 (Sprachassistent in Fundus): .../cmd nimmt Befehle an (Wert "cmd",
 * JSON wie {"cmd":"protein","g":40,"date":…}), die die Web-App beim naechsten
 * Sichtbarwerden anwendet (takeCommands). query .../status liefert eine Zeile
 * "json" = {status (von der Web-App per publishStatus), pending, inbox (7 Tage)}.
 *
 * Seit v1.7 (Gedaechtnis in Fundus): query .../history liefert je Tag eine Zeile
 * (date, json) aus der Datei, die die Web-App per publishHistory schreibt;
 * selectionArgs[0] = erstes Datum (optional).
 *
 * Seit v2.5 (Tagesform in Morgenblatt): query .../oura liefert eine Zeile "json"
 * mit den kompakten Oura-Werten der letzten 15 Naechte (OuraClient.morning).
 *
 * Seit v1.5 (gemeinsame Sicherung, BackupHub.java): .../backup/<paket>
 * openFile "w" schreibt, "r" liest die Sicherung; insert .../done uebernimmt
 * sie, insert .../restored loescht die Vormerkung, query .../pending hat eine
 * Zeile, wenn die App sie einspielen soll. Jede App nur ihre eigene.
 */
public class HealthOsInbox extends ContentProvider {
    static final String PREFS = "healthos_inbox";
    private static final int MAX_TEXT = 64 * 1024;
    private static final long KEEP_MS = 14L * 24 * 60 * 60 * 1000;

    static final String CMD = "healthos_cmd";

    @Override public boolean onCreate() { return true; }

    /** Nur HealthLog selbst und Apps mit Daniels Signatur. */
    private static void check(Context c) {
        int uid = Binder.getCallingUid();
        if (uid != Process.myUid() && c.getPackageManager().checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH)
            throw new SecurityException("Nur Daniels eigene Apps");
    }

    /** Pfad backup/<paket>[/aktion] einer App, die nur sich selbst meinen darf; sonst null. */
    private static String backupPkg(Context c, Uri uri, int size) {
        List<String> s = uri == null ? null : uri.getPathSegments();
        if (s == null || s.size() != size || !"backup".equals(s.get(0)) || !BackupHub.validPkg(s.get(1))) return null;
        check(c);
        String[] pk = c.getPackageManager().getPackagesForUid(Binder.getCallingUid());
        if (pk != null) for (String p : pk) if (p.equals(s.get(1))) return p;
        throw new SecurityException("Nur die eigene Sicherung");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context c = getContext();
        String pkg = c == null ? null : backupPkg(c, uri, 2);
        if (pkg == null) throw new FileNotFoundException("unbekannt");
        if (mode == null || mode.startsWith("r")) {
            File f = BackupHub.file(c, pkg);
            if (!f.isFile()) throw new FileNotFoundException("keine Sicherung");
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        File t = BackupHub.tmp(c, pkg);
        return ParcelFileDescriptor.open(t, ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
    }

    static synchronized void addCommand(Context c, String json) throws Exception {
        SharedPreferences p = c.getSharedPreferences(CMD, Context.MODE_PRIVATE);
        JSONArray a = new JSONArray(p.getString("q", "[]"));
        JSONObject o = new JSONObject(json);
        o.put("at", System.currentTimeMillis());
        a.put(o);
        while (a.length() > 200) a.remove(0);
        p.edit().putString("q", a.toString()).apply();
    }

    /** Ausstehende Befehle holen und leeren (nur aus HealthLog selbst). */
    static synchronized String takeCommands(Context c) {
        SharedPreferences p = c.getSharedPreferences(CMD, Context.MODE_PRIVATE);
        String q = p.getString("q", "[]");
        p.edit().putString("q", "[]").apply();
        return q;
    }

    static void publishStatus(Context c, String json) {
        c.getSharedPreferences(CMD, Context.MODE_PRIVATE).edit().putString("status", json).apply();
    }

    static final String HISTORY = "healthos_history.json";

    static synchronized void publishHistory(Context c, String json) {
        File tmp = new File(c.getFilesDir(), HISTORY + ".tmp");
        try (java.io.OutputStream o = new java.io.FileOutputStream(tmp)) {
            o.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) { tmp.delete(); return; }
        if (!tmp.renameTo(new File(c.getFilesDir(), HISTORY))) tmp.delete();
    }

    private static synchronized String readHistory(Context c) throws java.io.IOException {
        File f = new File(c.getFilesDir(), HISTORY);
        if (!f.exists()) return null;
        byte[] b = new byte[(int) f.length()];
        try (java.io.InputStream in = new java.io.FileInputStream(f)) { int off = 0, n; while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n; }
        return new String(b, java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public Uri insert(Uri uri, ContentValues v) {
        Context c = getContext();
        if (c == null || v == null) return null;
        String bk = backupPkg(c, uri, 3);
        if (bk != null) {
            String act = uri.getLastPathSegment();
            if ("done".equals(act)) return BackupHub.commit(c, bk, System.currentTimeMillis()) ? uri : null;
            if ("restored".equals(act)) { BackupHub.setPending(c, bk, false); return uri; }
            return null;
        }
        if (uri != null && "cmd".equals(uri.getLastPathSegment())) {
            check(c);
            String cmd = v.getAsString("cmd");
            if (cmd == null || cmd.length() > 4000) return null;
            try { addCommand(c, cmd); } catch (Exception ex) { return null; }
            return uri;
        }
        int uid = Binder.getCallingUid();
        if (uid != Process.myUid() && c.getPackageManager().checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH)
            throw new SecurityException("Nur Daniels eigene Apps");
        String[] pk = c.getPackageManager().getPackagesForUid(uid);
        String app = pk != null && pk.length > 0 ? pk[0] : "unbekannt";
        String date = v.getAsString("date"), text = v.getAsString("text");
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}") || text == null) return null;
        if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        try {
            JSONObject o = new JSONObject();
            o.put("text", text);
            o.put("at", System.currentTimeMillis());
            e.putString(date + "|" + app, o.toString());
        } catch (Exception ex) { return null; }
        // Altes aufraeumen
        long cut = System.currentTimeMillis() - KEEP_MS;
        for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
            try { if (new JSONObject(String.valueOf(en.getValue())).optLong("at", 0) < cut) e.remove(en.getKey()); } catch (Exception ex) { e.remove(en.getKey()); }
        }
        e.apply();
        return Uri.withAppendedPath(uri, date);
    }

    /** Alles fuer einen Tag als JSON {paket: {text, at}} (nur aus HealthLog selbst). */
    static String list(Context c, String date) {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> en : c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getAll().entrySet()) {
            String k = en.getKey();
            if (!k.startsWith(date + "|")) continue;
            try { out.put(k.substring(date.length() + 1), new JSONObject(String.valueOf(en.getValue()))); } catch (Exception ignored) { }
        }
        return out.toString();
    }

    /** Nur .../status: Stand, ausstehende Befehle und die Lieferungen der letzten 7 Tage. */
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        Context c = getContext();
        String bk = c == null ? null : backupPkg(c, u, 3);
        if (bk != null && "pending".equals(u.getLastPathSegment())) {
            MatrixCursor m = new MatrixCursor(new String[] { "pending" });
            if (BackupHub.pending(c, bk)) m.addRow(new Object[] { 1 });
            return m;
        }
        if (c != null && u != null && "history".equals(u.getLastPathSegment())) {
            check(c);
            String since = a != null && a.length > 0 && a[0] != null ? a[0] : "";
            MatrixCursor m = new MatrixCursor(new String[] { "date", "json" });
            try {
                String raw = readHistory(c);
                if (raw == null) return m;
                JSONObject days = new JSONObject(raw).optJSONObject("days");
                if (days == null) return m;
                java.util.List<String> keys = new java.util.ArrayList<>();
                for (java.util.Iterator<String> it = days.keys(); it.hasNext(); ) { String k = it.next(); if (k.compareTo(since) >= 0) keys.add(k); }
                java.util.Collections.sort(keys);
                for (String k : keys) m.addRow(new Object[] { k, days.get(k).toString() });
            } catch (Exception e) { android.util.Log.w("HealthOsInbox", "history", e); }
            return m;
        }
        if (c != null && u != null && "oura".equals(u.getLastPathSegment())) {
            check(c);   // seit v2.5: Tagesform fuer Morgenblatt, frisch von Oura (OuraClient.morning)
            MatrixCursor m = new MatrixCursor(new String[] { "json" });
            m.addRow(new Object[] { OuraClient.morning(c) });
            return m;
        }
        if (c == null || u == null || !"status".equals(u.getLastPathSegment())) return null;
        check(c);
        try {
            SharedPreferences sp = c.getSharedPreferences(CMD, Context.MODE_PRIVATE);
            JSONObject out = new JSONObject();
            out.put("status", new JSONObject(sp.getString("status", "{}")));
            out.put("pending", new JSONArray(sp.getString("q", "[]")));
            JSONObject inbox = new JSONObject();
            java.util.Calendar cal = java.util.Calendar.getInstance();
            for (int i = 0; i < 7; i++) {
                String d = String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH));
                inbox.put(d, new JSONObject(list(c, d)));
                cal.add(java.util.Calendar.DAY_OF_MONTH, -1);
            }
            out.put("inbox", inbox);
            MatrixCursor m = new MatrixCursor(new String[] { "json" });
            m.addRow(new Object[] { out.toString() });
            return m;
        } catch (Exception e) { return null; }
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
