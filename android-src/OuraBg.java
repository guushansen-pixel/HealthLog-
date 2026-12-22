package __PACKAGE__;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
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
 *
 * Seit 2.17.2: Der Wecker darf nur kurz laufen und hat nicht sicher Netz (am Geraet am 22.12. belegt: Hintergrund-
 * daten im Mobilfunk fuer HealthLog gesperrt, der Abruf brach nach 0,25 s ab). Er stellt deshalb zuerst
 * einen Auftrag (OuraBgJob), den Android startet, sobald Netz da ist, und der bis zu 10 min laufen darf.
 * Klappt der Abruf schon im Wecker, entfaellt der Auftrag. Jeder Versuch wird in den Prefs "oura_bg"
 * vermerkt (Zeit, Weg, Fehlergrund) und steht auf der Diagnose-Seite.
 */
public class OuraBg extends BroadcastReceiver {
    private static final String TAG = "OuraBg";
    static final String ACTION = "com.daniel.healthlog.OURA_BG";
    private static final int[][] TIMES = { { 6, 30 }, { 8, 30 }, { 10, 30 } };
    private static final int JOB = 4712;
    private static final long FRESH = 30L * 60 * 1000;   // so lange gilt ein Ergebnis als frisch genug

    @Override
    public void onReceive(Context ctx, Intent intent) {
        final Context c = ctx.getApplicationContext();
        final String a = intent == null ? null : intent.getAction();
        if (!ACTION.equals(a)) { schedule(c); enqueue(c); return; }   // Neustart oder App-Update: neu planen, Abruf als Auftrag
        schedule(c);   // zuerst: bricht Android den Abruf ab, bleibt der naechste Wecker trotzdem stehen
        enqueue(c);
        final PendingResult pr = goAsync();
        final Thread t = new Thread(() -> { if (attempt(c, "Wecker")) cancelJob(c); }, "OuraBg");
        t.start();
        // Den Wecker rechtzeitig quittieren, sonst beendet Android den Prozess; der Abruf laeuft weiter, notfalls als Auftrag
        new Thread(() -> {
            try { t.join(20_000); } catch (InterruptedException ignored) { }
            finally { pr.finish(); }
        }, "OuraBgFinish").start();
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("oura_bg", Context.MODE_PRIVATE); }

    /** Auftrag fuer den Fall, dass der Wecker abgebrochen wird oder kein Netz hat (90 s Vorsprung fuer den Wecker). */
    private static void enqueue(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js != null) js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, OuraBgJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(90_000)
                    .setBackoffCriteria(10L * 60 * 1000, JobInfo.BACKOFF_POLICY_LINEAR).build());
            prefs(c).edit().remove("job").apply();
        } catch (Exception e) { Log.w(TAG, "enqueue", e); prefs(c).edit().putString("job", e.getClass().getSimpleName()).apply(); }
    }

    private static void cancelJob(Context c) {
        try { JobScheduler js = c.getSystemService(JobScheduler.class); if (js != null) js.cancel(JOB); } catch (Exception e) { Log.w(TAG, "cancelJob", e); }
    }

    /** Ein Versuch, nie zwei gleichzeitig. true = nichts mehr zu tun (Ergebnis da, noch frisch oder nicht verbunden). */
    static synchronized boolean attempt(Context c, String via) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (Math.abs(now - p.getLong("ok", 0)) < FRESH) return true;
        // Vor dem Abruf vermerken: bricht Android den Prozess ab, bleibt "abgebrochen" stehen
        p.edit().putLong("try", now).putString("via", via).putString("err", "abgebrochen").commit();
        String err;
        try { err = run(c); } catch (Exception e) { Log.w(TAG, "run", e); err = e.getClass().getSimpleName(); }
        SharedPreferences.Editor ed = p.edit().putString("err", err);
        if (err.isEmpty()) ed.putLong("ok", now);
        ed.commit();
        if (!err.isEmpty()) return err.equals("nicht verbunden");
        try { OuraClient.morningFetch(c); } catch (Exception e) { Log.w(TAG, "morning", e); }   // seit 2.14: Tagesform fuer Morgenblatt gleich mit auffrischen
        return true;
    }

    /** Letzter Versuch fuer die Diagnose: {try, ok, via, err, job, mobil}. mobil = false: Android sperrt Hintergrunddaten im Mobilfunk. */
    static String info(Context c) {
        SharedPreferences p = prefs(c);
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            boolean mobil = cm == null || cm.getRestrictBackgroundStatus() != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
            return new org.json.JSONObject().put("try", p.getLong("try", 0)).put("ok", p.getLong("ok", 0))
                    .put("via", p.getString("via", "")).put("err", p.getString("err", ""))
                    .put("job", p.getString("job", "")).put("mobil", mobil).toString();
        } catch (Exception e) { return "{}"; }
    }

    /** Abruf und Ablage. "" = geklappt, sonst kurzer Grund. */
    private static String run(Context c) throws Exception {
        Log.i(TAG, "Abruf startet");
        if (!OuraClient.status(c).contains("\"connected\":true")) { Log.i(TAG, "nicht verbunden"); return "nicht verbunden"; }
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        long now = System.currentTimeMillis();
        String r = OuraClient.fetch(c, f.format(new Date(now - 8L * 24 * 3600 * 1000)), f.format(new Date(now + 24L * 3600 * 1000)));
        String why = r == null ? "kein Ergebnis" : new org.json.JSONObject(r).optString("error", "");
        if (!why.isEmpty()) { Log.i(TAG, "kein Ergebnis: " + why); return why; }
        String out = "{\"at\":" + now + ",\"data\":" + r + "}";
        File tmp = new File(c.getFilesDir(), "oura_bg.json.tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(out.getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(new File(c.getFilesDir(), "oura_bg.json"))) { Log.w(TAG, "rename"); return "Ablegen fehlgeschlagen"; }
        Log.i(TAG, "abgelegt, " + out.length() + " Zeichen");
        return "";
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
