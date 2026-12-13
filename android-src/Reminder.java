package __PACKAGE__;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Abend-Erinnerung (seit HealthLog 2.15). Die Web-App legt bei jeder Aenderung den Stand des
 * Tages ab (remindState: Datum, Zahl der offenen Punkte, Text). Zur eingestellten Uhrzeit weckt ein
 * ungenauer Alarm (setAndAllowWhileIdle, keine Sonderberechtigung) und zeigt eine Benachrichtigung
 * mit den Luecken; ist alles erfasst, kommt keine. Ein Tipp oeffnet HealthLog.
 * Nach Neustart und App-Update plant der Receiver neu.
 */
public class Reminder extends BroadcastReceiver {
    private static final String TAG = "Reminder";
    static final String ACTION = "com.daniel.healthlog.REMIND";
    private static final String CH = "abend";
    private static final String PREFS = "remind";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        Context c = ctx.getApplicationContext();
        String a = intent == null ? null : intent.getAction();
        if (ACTION.equals(a)) { try { notifyNow(c, false); } catch (Exception e) { Log.w(TAG, "notify", e); } }
        schedule(c);
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static void config(Context c, boolean on, String hm) {
        if (hm == null || !hm.matches("\\d{2}:\\d{2}")) hm = "21:00";
        prefs(c).edit().putBoolean("on", on).putString("hm", hm).apply();
        schedule(c);
    }

    static void state(Context c, String json) { if (json != null && json.length() < 4000) prefs(c).edit().putString("state", json).apply(); }

    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    static String status(Context c) {
        SharedPreferences p = prefs(c);
        try {
            JSONObject o = new JSONObject();
            o.put("on", p.getBoolean("on", false)); o.put("hm", p.getString("hm", "21:00"));
            o.put("allowed", allowed(c)); o.put("next", p.getBoolean("on", false) ? next(p.getString("hm", "21:00"), System.currentTimeMillis()) : 0);
            o.put("lastShown", p.getLong("lastShown", 0));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, Reminder.class).setAction(ACTION);
            PendingIntent pi = PendingIntent.getBroadcast(c, 4712, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            SharedPreferences p = prefs(c);
            if (!p.getBoolean("on", false)) { am.cancel(pi); return; }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(p.getString("hm", "21:00"), System.currentTimeMillis()), pi);
        } catch (Exception e) { Log.w(TAG, "schedule", e); }
    }

    static long next(String hm, long now) {
        int h = 21, m = 0;
        try { h = Integer.parseInt(hm.substring(0, 2)); m = Integer.parseInt(hm.substring(3, 5)); } catch (Exception ignored) {}
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        if (k.getTimeInMillis() <= now + 30_000) k.add(Calendar.DAY_OF_YEAR, 1);
        return k.getTimeInMillis();
    }

    /** Benachrichtigung zeigen. test=true: immer, auch wenn alles erfasst ist. Liefert, ob etwas gezeigt wurde. */
    static boolean notifyNow(Context c, boolean test) throws Exception {
        if (!allowed(c)) { Log.i(TAG, "keine Freigabe"); return false; }
        SharedPreferences p = prefs(c);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        JSONObject st = new JSONObject(p.getString("state", "{}"));
        String title, text;
        if (today.equals(st.optString("date"))) {
            int n = st.optInt("n", 0);
            if (n == 0 && !test) { Log.i(TAG, "alles erfasst"); return false; }
            title = n == 0 ? "HealthLog: alles erfasst" : n == 1 ? "HealthLog: 1 Punkt offen" : "HealthLog: " + n + " Punkte offen";
            text = st.optString("text", "");
        } else {
            title = "HealthLog: heute noch nichts eingetragen";
            text = "Ein Tipp öffnet den Tag.";
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        nm.createNotificationChannel(new NotificationChannel(CH, "Abend-Erinnerung", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open == null) return false;
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        PendingIntent pi = PendingIntent.getActivity(c, 4713, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification nt = new Notification.Builder(c, CH)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).build();
        nm.notify(4713, nt);
        p.edit().putLong("lastShown", System.currentTimeMillis()).apply();
        return true;
    }
}
