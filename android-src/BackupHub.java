package __PACKAGE__;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Gemeinsame Sicherung aller Apps (seit v1.5). Jede App mit dem
 * apk-builder-Template (AppBackup.java) schickt hoechstens einmal am Tag einen
 * Schnappschuss ihrer Daten hierher (HealthOsInbox .../backup/<paket>). Hier
 * liegt je App der neueste Stand in files/backups/<paket>.zip.
 *
 * Von hier aus: alles in eine Datei (apps-sicherung-JJJJ-MM-TT.zip, darin je
 * App eine ZIP plus sicherung.json), so eine Datei wieder einlesen, taeglich
 * automatisch in einen gewaehlten Ordner (die 3 neuesten bleiben) und eine
 * App zum Wiederherstellen vormerken (die App holt ihre Sicherung beim
 * naechsten Start selbst ab).
 */
final class BackupHub {
    static final String META = "healthos_backup";
    private static final long AUTO_EVERY = 20L * 3600 * 1000, AUTO_RETRY = 3600L * 1000;   // nach einem Fehlschlag frueher
    private static final int AUTO_KEEP = 3;

    private BackupHub() { }

    static boolean validPkg(String p) { return p != null && p.matches("com\\.daniel\\.[a-z0-9]+"); }

    private static File dir(Context c) { File d = new File(c.getFilesDir(), "backups"); d.mkdirs(); return d; }
    static File file(Context c, String pkg) { return new File(dir(c), pkg + ".zip"); }
    static File tmp(Context c, String pkg) { return new File(dir(c), pkg + ".zip.tmp"); }
    private static SharedPreferences meta(Context c) { return c.getSharedPreferences(META, Context.MODE_PRIVATE); }

    /** Fertig geschriebene Sicherung uebernehmen (leere/kaputte verwerfen). */
    static synchronized boolean commit(Context c, String pkg, long at) {
        File t = tmp(c, pkg), f = file(c, pkg);
        if (!t.isFile() || t.length() < 22 || !looksLikeZip(t)) { t.delete(); return false; }
        if (!t.renameTo(f)) return false;   // ersetzt den alten Stand; scheitert es, bleibt er erhalten
        try {
            meta(c).edit().putString("app:" + pkg, new JSONObject().put("at", at).put("size", f.length()).toString()).apply();
        } catch (Exception e) { return false; }
        return true;
    }

    private static boolean looksLikeZip(File f) {
        try (InputStream in = new FileInputStream(f)) {
            return in.read() == 'P' && in.read() == 'K';
        } catch (Exception e) { return false; }
    }

    static void setPending(Context c, String pkg, boolean on) {
        SharedPreferences.Editor e = meta(c).edit();
        if (on) e.putLong("pending:" + pkg, System.currentTimeMillis()); else e.remove("pending:" + pkg);
        e.apply();
    }

    static boolean pending(Context c, String pkg) { return meta(c).contains("pending:" + pkg) && file(c, pkg).isFile(); }

    /** [{pkg, at, size, pending}] fuer die Web-App. */
    static String list(Context c) {
        JSONArray out = new JSONArray();
        ArrayList<String> keys = new ArrayList<>();
        for (String k : meta(c).getAll().keySet()) if (k.startsWith("app:")) keys.add(k.substring(4));
        Collections.sort(keys);
        for (String pkg : keys) {
            if (!file(c, pkg).isFile()) continue;
            try {
                JSONObject m = new JSONObject(meta(c).getString("app:" + pkg, "{}"));
                out.put(new JSONObject().put("pkg", pkg).put("at", m.optLong("at")).put("size", m.optLong("size")).put("pending", pending(c, pkg)));
            } catch (Exception ignored) { }
        }
        return out.toString();
    }

    // ---- Alles in einer Datei -------------------------------------------------

    /** Alle Sicherungen in eine ZIP schreiben. Liefert die Zahl der Apps. */
    static int writeAll(Context c, OutputStream os) throws Exception {
        JSONObject apps = new JSONObject();
        ArrayList<String> pkgs = new ArrayList<>();
        for (Map.Entry<String, ?> en : meta(c).getAll().entrySet()) {
            String k = en.getKey();
            if (!k.startsWith("app:")) continue;
            String pkg = k.substring(4);
            if (!file(c, pkg).isFile()) continue;
            pkgs.add(pkg);
            apps.put(pkg, new JSONObject(String.valueOf(en.getValue())));
        }
        Collections.sort(pkgs);
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(os, 1 << 16))) {
            z.setLevel(0);   // die Einzel-ZIPs sind schon gepackt
            z.putNextEntry(new ZipEntry("sicherung.json"));
            z.write(new JSONObject().put("app", "healthos-sicherung").put("version", 1).put("made", System.currentTimeMillis()).put("apps", apps)
                    .toString().getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            byte[] buf = new byte[1 << 16];
            for (String pkg : pkgs) {
                z.putNextEntry(new ZipEntry(pkg + ".zip"));
                try (InputStream in = new FileInputStream(file(c, pkg))) {
                    int r;
                    while ((r = in.read(buf)) > 0) z.write(buf, 0, r);
                }
                z.closeEntry();
            }
        }
        return pkgs.size();
    }

    /** Eine Sammel-Sicherung einlesen: ersetzt die hier liegenden Staende. Liefert die Zahl der Apps. */
    static int readAll(Context c, InputStream is) throws Exception {
        int n = 0;
        JSONObject apps = new JSONObject();
        boolean seenHead = false;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(is, 1 << 16))) {
            ZipEntry e;
            byte[] buf = new byte[1 << 16];
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if ("sicherung.json".equals(name)) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    int r;
                    while ((r = z.read(buf)) > 0 && b.size() < 1_000_000) b.write(buf, 0, r);
                    JSONObject head = new JSONObject(new String(b.toByteArray(), StandardCharsets.UTF_8));
                    if (!"healthos-sicherung".equals(head.optString("app"))) throw new IllegalArgumentException("Keine Sammel-Sicherung");
                    apps = head.optJSONObject("apps") == null ? new JSONObject() : head.optJSONObject("apps");
                    seenHead = true;
                    continue;
                }
                if (!seenHead || !name.endsWith(".zip")) continue;
                String pkg = name.substring(0, name.length() - 4);
                if (!validPkg(pkg)) continue;
                File t = tmp(c, pkg);
                try (OutputStream out = new FileOutputStream(t)) {
                    int r;
                    while ((r = z.read(buf)) > 0) out.write(buf, 0, r);
                }
                JSONObject m = apps.optJSONObject(pkg);
                if (commit(c, pkg, m != null ? m.optLong("at", System.currentTimeMillis()) : System.currentTimeMillis())) n++;
            }
        }
        if (!seenHead) throw new IllegalArgumentException("Keine Sammel-Sicherung");
        return n;
    }

    static String fileName() { return "apps-sicherung-" + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".zip"; }

    // ---- Taeglich in einen Ordner ---------------------------------------------

    static void setFolder(Context c, Uri tree) { meta(c).edit().putString("tree", tree.toString()).remove("autoAt").apply(); }

    /** {folder, autoAt, autoOk, autoName} */
    static String folderInfo(Context c) {
        SharedPreferences p = meta(c);
        String t = p.getString("tree", "");
        String label = "";
        if (!t.isEmpty()) {
            try {
                String id = DocumentsContract.getTreeDocumentId(Uri.parse(t));
                int i = id.indexOf(':');
                label = i >= 0 ? id.substring(i + 1) : id;
                if (label.isEmpty()) label = "Hauptordner";
            } catch (Exception e) { label = "?"; }
        }
        try {
            return new JSONObject().put("folder", label).put("autoAt", p.getLong("autoAt", 0)).put("autoOk", p.getBoolean("autoOk", false))
                    .put("autoName", p.getString("autoName", "")).toString();
        } catch (Exception e) { return "{}"; }
    }

    /** Faellig? Dann in den Ordner schreiben und alte aufraeumen. -1 = nicht faellig/kein Ordner. */
    static int autoIfDue(Context c, boolean force) {
        SharedPreferences p = meta(c);
        String t = p.getString("tree", "");
        if (t.isEmpty()) return -1;
        if (!force && System.currentTimeMillis() - p.getLong("autoAt", 0) < (p.getBoolean("autoOk", false) ? AUTO_EVERY : AUTO_RETRY)) return -1;
        Uri tree = Uri.parse(t);
        ContentResolver cr = c.getContentResolver();
        int n = 0;
        boolean ok = false;
        String name = fileName();
        Uri doc = null;
        try {
            String rootId = DocumentsContract.getTreeDocumentId(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootId);
            doc = DocumentsContract.createDocument(cr, parent, "application/zip", name);
            if (doc == null) throw new java.io.IOException("Ordner nicht beschreibbar");
            try (OutputStream os = cr.openOutputStream(doc, "w")) {
                if (os == null) throw new java.io.IOException("kein Stream");
                n = writeAll(c, os);
            }
            ok = true;
            cleanup(cr, tree, rootId);
        } catch (Exception e) {
            android.util.Log.w("BackupHub", "Ordner", e);
            if (doc != null) try { DocumentsContract.deleteDocument(cr, doc); } catch (Exception ignored) { }
        }
        p.edit().putLong("autoAt", System.currentTimeMillis()).putBoolean("autoOk", ok).putString("autoName", ok ? name : "").apply();
        return ok ? n : -2;
    }

    /** Nur die neuesten AUTO_KEEP Dateien apps-sicherung-*.zip behalten. */
    private static void cleanup(ContentResolver cr, Uri tree, String rootId) {
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId);
        ArrayList<String[]> found = new ArrayList<>();
        try (Cursor q = cr.query(kids, new String[] { DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME }, null, null, null)) {
            while (q != null && q.moveToNext()) {
                String nm = q.getString(1);
                if (nm != null && nm.matches("apps-sicherung-\\d{4}-\\d{2}-\\d{2}( \\(\\d+\\))?\\.zip")) found.add(new String[] { q.getString(0), nm });
            }
        } catch (Exception e) { return; }
        found.sort((a, b) -> b[1].compareTo(a[1]));
        for (int i = AUTO_KEEP; i < found.size(); i++) {
            try { DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, found.get(i)[0])); } catch (Exception ignored) { }
        }
    }
}
