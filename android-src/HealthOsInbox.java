package __PACKAGE__;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;

import org.json.JSONObject;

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
 * aufgehoben werden 14 Tage. Lesen nur innerhalb von HealthLog (list()).
 */
public class HealthOsInbox extends ContentProvider {
    static final String PREFS = "healthos_inbox";
    private static final int MAX_TEXT = 64 * 1024;
    private static final long KEEP_MS = 14L * 24 * 60 * 60 * 1000;

    @Override public boolean onCreate() { return true; }

    @Override
    public Uri insert(Uri uri, ContentValues v) {
        Context c = getContext();
        if (c == null || v == null) return null;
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

    // Lesen von aussen gibt es nicht.
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
