package __PACKAGE__;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Oura-Abruf im Hintergrund (seit HealthLog 2.12). Weckt morgens um 06:30, 08:30 und 10:30
 * (ungenau, auch im Doze erlaubt, ohne Sonder-Berechtigung), holt die letzten 8 Tage genau wie der
 * Abruf in der App (OuraClient.fetch) und legt das Ergebnis in files/oura_bg.json ab. Die App mischt
 * es beim naechsten Oeffnen ein (FileBridge.ouraBgTake). Nur wenn mit Oura verbunden; kein anderer Server.
 */
public class OuraBg extends BroadcastReceiver {
    private static final String TAG = "OuraBg";
    static final String ACTION = "com.daniel.healthlog.OURA_BG";
    private static final int[][] TIMES = { { 6, 30 }, { 8, 30 }, { 10, 30 } };

    @Override
    public void onReceive(Context ctx, Intent intent) {
        final Context c = ctx.getApplicationContext();
        final String a = intent == null ? null : intent.getAction();
        if (!ACTION.equals(a)) { schedule(c); return; }   // Neustart oder App-Update: nur neu planen
        schedule(c);   // zuerst: bricht Android den Abruf ab, bleibt der naechste Wecker trotzdem stehen
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try { run(c); } catch (Exception e) { Log.w(TAG, "run", e); }
            finally { pr.finish(); }
        }, "OuraBg").start();
    }

    private static void run(Context c) throws Exception {
        Log.i(TAG, "Abruf startet");
        if (!OuraClient.status(c).contains("\"connected\":true")) { Log.i(TAG, "nicht verbunden"); return; }
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        long now = System.currentTimeMillis();
        String r = OuraClient.fetch(c, f.format(new Date(now - 8L * 24 * 3600 * 1000)), f.format(new Date(now + 24L * 3600 * 1000)));
        if (r == null || r.contains("\"error\"")) { Log.i(TAG, "kein Ergebnis: " + (r == null ? "null" : r.substring(0, Math.min(120, r.length())))); return; }
        String out = "{\"at\":" + now + ",\"data\":" + r + "}";
        File tmp = new File(c.getFilesDir(), "oura_bg.json.tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(out.getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(new File(c.getFilesDir(), "oura_bg.json"))) Log.w(TAG, "rename"); else Log.i(TAG, "abgelegt, " + out.length() + " Zeichen");
        OuraClient.morningFetch(c);   // seit 2.14: Tagesform fuer Morgenblatt gleich mit auffrischen
    }

    /** Naechsten Weckzeitpunkt setzen (ersetzt einen vorhandenen). */
    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, OuraBg.class).setAction(ACTION);
            PendingIntent pi = PendingIntent.getBroadcast(c, 4711, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(System.currentTimeMillis()), pi);
        } catch (Exception e) { Log.w(TAG, "schedule", e); }
    }

    static long next(long now) {
        Calendar k = Calendar.getInstance();
        for (int day = 0; day < 2; day++) for (int[] t : TIMES) {
            k.setTimeInMillis(now); k.add(Calendar.DAY_OF_YEAR, day);
            k.set(Calendar.HOUR_OF_DAY, t[0]); k.set(Calendar.MINUTE, t[1]); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            if (k.getTimeInMillis() > now + 60_000) return k.getTimeInMillis();
        }
        return now + 6L * 3600 * 1000;
    }

    /** Abgelegtes Ergebnis holen und loeschen ("" wenn keins). */
    static String take(Context c) {
        File f = new File(c.getFilesDir(), "oura_bg.json");
        if (!f.exists()) { Log.i(TAG, "take: keine Datei"); return ""; }
        Log.i(TAG, "take: Datei uebernommen");
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
        finally { if (!f.delete()) Log.w(TAG, "delete"); }
    }
}
