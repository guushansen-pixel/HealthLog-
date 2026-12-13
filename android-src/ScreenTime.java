package __PACKAGE__;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Bildschirmzeit (seit HealthLog 2.8): liest aus Androids Nutzungsprotokoll nur,
 * wann der Bildschirm an- und ausging (SCREEN_INTERACTIVE / NON_INTERACTIVE), keine
 * App-Namen. Daraus je Tag D:
 *   tag_min    Minuten Bildschirm an, D 00:00 bis 24:00
 *   abend_min  Minuten Bildschirm an, D 21:00 bis D+1 03:00 (zur Nacht nach D)
 *   spaet_min  Minuten Bildschirm an, D 23:00 bis D+1 03:00
 *   letzte     letztes Ausschalten zwischen D 21:00 und D+1 03:00 ("HH:MM")
 *   komplett   true, wenn das Abendfenster schon vorbei ist
 * Braucht die Freigabe "Zugriff auf Nutzungsdaten", die Daniel selbst in den
 * Einstellungen erteilt (openSettings). Android haelt die Ereignisse nur einige Tage.
 */
public final class ScreenTime {
    private ScreenTime() {}

    public static boolean granted(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = Build.VERSION.SDK_INT >= 29
                ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    public static void openSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            i.setData(android.net.Uri.parse("package:" + c.getPackageName()));
            c.startActivity(i);
        } catch (Exception e) {
            try { c.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    /** JSON {datum: {tag_min, abend_min, spaet_min, letzte, komplett}} fuer die letzten days Tage, oder {"error": "..."} */
    public static String json(Context c, int days) {
        JSONObject out = new JSONObject();
        try {
            if (!granted(c)) return "{\"error\":\"keine Freigabe\"}";
            if (Build.VERSION.SDK_INT < 28) return "{\"error\":\"Android zu alt\"}";
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
            cal.add(Calendar.DAY_OF_MONTH, -days);
            long from = cal.getTimeInMillis();
            // Intervalle "Bildschirm an" sammeln
            List<long[]> on = new ArrayList<>();
            UsageEvents ev = um.queryEvents(from - 6 * 3600_000L, now);
            UsageEvents.Event e = new UsageEvents.Event();
            long start = -1, firstEvent = -1;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int t = e.getEventType();
                if (t != UsageEvents.Event.SCREEN_INTERACTIVE && t != UsageEvents.Event.SCREEN_NON_INTERACTIVE) continue;
                if (firstEvent < 0) firstEvent = e.getTimeStamp();
                if (t == UsageEvents.Event.SCREEN_INTERACTIVE) { if (start < 0) start = e.getTimeStamp(); }
                else if (start >= 0) { on.add(new long[] { start, e.getTimeStamp() }); start = -1; }
            }
            if (start >= 0) on.add(new long[] { start, now });
            if (firstEvent < 0) return "{\"error\":\"keine Daten\"}";
            Calendar d = (Calendar) cal.clone();
            for (int i = 0; i <= days; i++) {
                long d0 = d.getTimeInMillis();
                String key = String.format(Locale.ROOT, "%04d-%02d-%02d", d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH));
                Calendar n = (Calendar) d.clone(); n.add(Calendar.DAY_OF_MONTH, 1);
                long d1 = n.getTimeInMillis();                    // Mitternacht danach (Sommerzeit-fest)
                long a0 = d0 + 21 * 3600_000L, s0 = d0 + 23 * 3600_000L, a1 = d1 + 3 * 3600_000L;
                if (d0 >= firstEvent && d0 < now) {               // nur Tage, die das Protokoll ganz abdeckt
                    JSONObject o = new JSONObject();
                    o.put("tag_min", Math.round(overlap(on, d0, Math.min(d1, now)) / 60000.0));
                    if (a0 < now) {
                        o.put("abend_min", Math.round(overlap(on, a0, Math.min(a1, now)) / 60000.0));
                        o.put("spaet_min", Math.round(overlap(on, s0, Math.min(a1, now)) / 60000.0));
                        long last = -1;
                        for (long[] iv : on) if (iv[1] >= a0 && iv[1] <= Math.min(a1, now) && iv[1] > last) last = iv[1];
                        if (last > 0) {
                            Calendar lc = Calendar.getInstance(); lc.setTimeInMillis(last);
                            o.put("letzte", String.format(Locale.ROOT, "%02d:%02d", lc.get(Calendar.HOUR_OF_DAY), lc.get(Calendar.MINUTE)));
                        }
                    }
                    o.put("komplett", now >= a1);
                    out.put(key, o);
                }
                d = n;
            }
            return out.toString();
        } catch (Exception ex) {
            try { return new JSONObject().put("error", String.valueOf(ex)).toString(); } catch (Exception ignored) { return "{\"error\":\"?\"}"; }
        }
    }

    /**
     * Seit 2.13 ("Deine Apps"): nur Daniels eigene Apps (com.daniel.*), keine fremden.
     * JSON {paket: {last, fg_min, tage}} ueber die letzten days Tage: zuletzt im Vordergrund (ms),
     * Minuten im Vordergrund, Zahl der Tage mit Nutzung. Oder {"error": "..."}.
     */
    public static String apps(Context c, int days) {
        try {
            if (!granted(c)) return "{\"error\":\"keine Freigabe\"}";
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis(), from = now - days * 24L * 3600_000L;
            JSONObject out = new JSONObject();
            java.util.Map<String, java.util.Set<String>> tage = new java.util.HashMap<>();
            List<android.app.usage.UsageStats> daily = um.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, from, now);
            Calendar k = Calendar.getInstance();
            for (android.app.usage.UsageStats s : daily) {
                String p = s.getPackageName();
                if (p == null || !p.matches("com\\.daniel\\.[a-z0-9]+")) continue;
                JSONObject o = out.optJSONObject(p);
                if (o == null) { o = new JSONObject().put("last", 0L).put("fg_min", 0L); out.put(p, o); }
                if (s.getLastTimeUsed() > o.getLong("last") && s.getTotalTimeInForeground() > 0) o.put("last", s.getLastTimeUsed());
                o.put("fg_min", o.getLong("fg_min") + Math.round(s.getTotalTimeInForeground() / 60000.0));
                if (s.getTotalTimeInForeground() >= 30_000L) {   // mind. 30 s am Tag zaehlt als Nutzung
                    k.setTimeInMillis(s.getLastTimeUsed());
                    String d = String.format(Locale.ROOT, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
                    java.util.Set<String> set = tage.get(p); if (set == null) { set = new java.util.HashSet<>(); tage.put(p, set); }
                    set.add(d);
                }
            }
            java.util.Iterator<String> it = out.keys();
            while (it.hasNext()) { String p = it.next(); java.util.Set<String> set = tage.get(p); out.getJSONObject(p).put("tage", set == null ? 0 : set.size()); }
            return out.toString();
        } catch (Exception ex) {
            try { return new JSONObject().put("error", String.valueOf(ex)).toString(); } catch (Exception ignored) { return "{\"error\":\"?\"}"; }
        }
    }

    private static long overlap(List<long[]> on, long a, long b) {
        long sum = 0;
        for (long[] iv : on) { long x = Math.max(a, iv[0]), y = Math.min(b, iv[1]); if (y > x) sum += y - x; }
        return sum;
    }
}
