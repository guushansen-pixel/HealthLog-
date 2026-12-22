package __PACKAGE__;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Native Bruecke, aus der Web-App erreichbar als window.HlAndroid.
 * Uebernommen aus gym-coach\android-src\FileBridge.java und sehkraft-trainer.
 *
 * saveFile(name, text): System-Dialog "Speichern unter", danach
 *   window.hlFileSaved(true|false).
 * openFile(): System-Dateiauswahl; ist die Datei gelesen, ruft die Bruecke
 *   window.hlFileReady(), die Web-App holt den Inhalt per takePickedFile().
 * shareText(text): Android-Teilen-Menue (z.B. an die Claude-App).
 *
 * Die Quelle liegt in health-logger\android-src und wird von build.ps1 ins
 * generierte Projekt kopiert; MainActivity leitet onActivityResult an
 * onResult() weiter.
 */
public class FileBridge {
    static final int REQ_SAVE = 4821;
    static final int REQ_OPEN = 4822;
    private static final int MAX_BYTES = 30 * 1024 * 1024;

    private final Activity activity;
    private final WebView webView;
    private final Object lock = new Object();
    private String pendingSave = null;
    private String picked = null;

    /** Health-OS-Tagesbericht: was die anderen Apps fuer diesen Tag geliefert haben (JSON {paket: {text, at}}). */
    @android.webkit.JavascriptInterface
    public String inbox(String date) { return HealthOsInbox.list(activity, date == null ? "" : date); }

    /** Sprachassistent (Fundus): ausstehende Befehle holen (JSON-Array) und leeren. */
    @android.webkit.JavascriptInterface
    public String takeCommands() { return HealthOsInbox.takeCommands(activity); }

    /** Tagesstand fuer den Sprachassistenten freigeben (liest nur Fundus mit Daniels Signatur). */
    @android.webkit.JavascriptInterface
    public void publishStatus(String json) { if (json != null && json.length() < 100000) HealthOsInbox.publishStatus(activity, json); }

    /** Ganzer Verlauf fuer Fundus (Tageskarten, seit v1.7); liest nur eine App mit Daniels Signatur. */
    @android.webkit.JavascriptInterface
    public void publishHistory(String json) { if (json != null && json.length() < 8000000) HealthOsInbox.publishHistory(activity, json); }

    // ---- Bildschirmzeit (seit v2.8): nur Bildschirm an/aus, siehe ScreenTime.java ----
    @android.webkit.JavascriptInterface
    public boolean screenGranted() { return ScreenTime.granted(activity); }

    @android.webkit.JavascriptInterface
    public void screenSettings() { activity.runOnUiThread(() -> ScreenTime.openSettings(activity)); }

    @android.webkit.JavascriptInterface
    public String screenTime(int days) { return ScreenTime.json(activity, Math.max(1, Math.min(days, 30))); }

    /** Seit 2.13: Nutzung der eigenen Apps (com.daniel.*), siehe ScreenTime.apps. */
    @android.webkit.JavascriptInterface
    public String appUsage(int days) { return ScreenTime.apps(activity, Math.max(1, Math.min(days, 60))); }

    // ---- Abend-Erinnerung (seit 2.15), siehe Reminder.java ----------------------
    @android.webkit.JavascriptInterface
    public void remindConfig(boolean on, String hm) { Reminder.config(activity.getApplicationContext(), on, hm); }

    /** Stand des heutigen Tags {date, n, text}; bei jeder Aenderung aus der Web-App. */
    @android.webkit.JavascriptInterface
    public void remindState(String json) { Reminder.state(activity.getApplicationContext(), json); }

    @android.webkit.JavascriptInterface
    public String remindStatus() { return Reminder.status(activity.getApplicationContext()); }

    /** Android 13+: Benachrichtigungen erlauben; Ergebnis per window.hlPermDone('notify'). */
    @android.webkit.JavascriptInterface
    public void remindAllow() {
        if (android.os.Build.VERSION.SDK_INT >= 33) activity.runOnUiThread(() -> activity.requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, REQ_NOTIFY));
        else js("hlPermDone", "'notify'");
    }

    @android.webkit.JavascriptInterface
    public boolean remindTest() { try { return Reminder.notifyNow(activity.getApplicationContext(), true); } catch (Exception e) { return false; } }

    // ---- Health Connect (seit 2.15), siehe HealthData.java ---------------------
    private String hcResult = null;
    private volatile boolean hcBusy = false;

    @android.webkit.JavascriptInterface
    public String hcStatus() { return HealthData.status(activity); }

    /** Freigabe-Dialog von Health Connect; Ergebnis per window.hlPermDone('hc'). */
    @android.webkit.JavascriptInterface
    public void hcAllow() { activity.runOnUiThread(() -> HealthData.requestPerms(activity)); }

    @android.webkit.JavascriptInterface
    public void hcSettings() { activity.runOnUiThread(() -> HealthData.openSettings(activity)); }

    /** Letzte `days` Tage im Hintergrund lesen; fertig: window.hlHcDone(), Inhalt per hcTake(). */
    @android.webkit.JavascriptInterface
    public boolean hcRead(final int days) {
        if (hcBusy) return false;
        hcBusy = true;
        new Thread(() -> {
            String r = HealthData.read(activity.getApplicationContext(), days);
            synchronized (lock) { hcResult = r; }
            hcBusy = false;
            js("hlHcDone", "");
        }, "HcRead").start();
        return true;
    }

    @android.webkit.JavascriptInterface
    public String hcTake() { synchronized (lock) { String s = hcResult; hcResult = null; return s == null ? "" : s; } }

    private static final int REQ_NOTIFY = 4715;

    /** Aus MainActivity.onRequestPermissionsResult (seit 2.15). */
    void onPerm(int requestCode) {
        if (requestCode == REQ_NOTIFY) js("hlPermDone", "'notify'");
        else if (requestCode == HealthData.REQ_PERM) js("hlPermDone", "'hc'");
    }

    // ---- Oura (seit v1.6): einziger Netzzugriff, siehe OuraClient.java ------
    private String ouraResult = null;
    private volatile boolean ouraBusy = false;

    /** {client, connected, exp} */
    @android.webkit.JavascriptInterface
    public String ouraStatus() { return OuraClient.status(activity); }

    @android.webkit.JavascriptInterface
    public void ouraSetClient(String id, String secret) { OuraClient.setClient(activity, id, secret); }

    @android.webkit.JavascriptInterface
    public void ouraLogout() { OuraClient.logout(activity); }

    /** Browser-Anmeldung; Ergebnis per window.hlOuraDone('login', ok, fehler). */
    @android.webkit.JavascriptInterface
    public void ouraLogin() {
        OuraClient.login(activity, (ok, err) -> js("hlOuraDone", "'login'," + ok + "," + org.json.JSONObject.quote(err == null ? "" : err)));
    }

    /** Wie ouraLogin, fragt aber zusaetzlich heart_health an (Gefaessalter, VO2max; seit v2.6). */
    @android.webkit.JavascriptInterface
    public void ouraLoginHeart() {
        OuraClient.login(activity, (ok, err) -> js("hlOuraDone", "'login'," + ok + "," + org.json.JSONObject.quote(err == null ? "" : err)), true);
    }

    /** Daten von start bis end im Hintergrund holen; fertig: window.hlOuraDone('fetch'), Inhalt per ouraTake(). */
    @android.webkit.JavascriptInterface
    public boolean ouraFetch(final String start, final String end) {
        if (ouraBusy || start == null || end == null || !start.matches("\\d{4}-\\d{2}-\\d{2}") || !end.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        ouraBusy = true;
        new Thread(() -> {
            String r = OuraClient.fetch(activity, start, end);
            synchronized (lock) { ouraResult = r; }
            ouraBusy = false;
            js("hlOuraDone", "'fetch',true,''");
        }, "OuraFetch").start();
        return true;
    }

    /** Seit 2.17.2: letzter Hintergrund-Versuch {try, ok, via, err} fuer die Diagnose. */
    @android.webkit.JavascriptInterface
    public String ouraBgInfo() { return OuraBg.info(activity.getApplicationContext()); }

    /** Seit 2.12: im Hintergrund geholte Oura-Daten {at, data} oder ""; wird dabei geloescht. */
    @android.webkit.JavascriptInterface
    public String ouraBgTake() { return OuraBg.take(activity.getApplicationContext()); }

    @android.webkit.JavascriptInterface
    public String ouraTake() {
        synchronized (lock) { String s = ouraResult; ouraResult = null; return s == null ? "" : s; }
    }

    // ---- Routinen (seit v1.4): Apps der Reihe nach oeffnen -----------------
    private static boolean allowedPkg(String p) { return p != null && (p.matches("com\\.daniel\\.[a-z0-9]+") || "com.anthropic.claude".equals(p)); }

    /** Welche der Pakete (JSON-Array) installiert sind, als JSON-Array. */
    @android.webkit.JavascriptInterface
    public String appsInstalled(String json) {
        org.json.JSONArray out = new org.json.JSONArray();
        try {
            org.json.JSONArray in = new org.json.JSONArray(json);
            for (int i = 0; i < in.length(); i++) {
                String p = in.optString(i);
                if (allowedPkg(p) && activity.getPackageManager().getLaunchIntentForPackage(p) != null) out.put(p);
            }
        } catch (Exception e) { /* leer */ }
        return out.toString();
    }

    /**
     * Eine von Daniels Apps oeffnen. Ohne NEW_TASK landet sie in HealthLogs
     * Task: "Zurueck" auf ihrer Startseite beendet sie und fuehrt hierher
     * zurueck, wo die Routine weitergeht. Claude oeffnet normal (eigener Task).
     */
    @android.webkit.JavascriptInterface
    public boolean launchApp(String pkg) {
        if (!allowedPkg(pkg)) return false;
        final Intent i = activity.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        if (pkg.startsWith("com.daniel.")) i.setFlags(i.getFlags() & ~Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.runOnUiThread(() -> {
            try { activity.startActivity(i); }
            catch (Exception e) { Toast.makeText(activity, "App laesst sich nicht oeffnen", Toast.LENGTH_SHORT).show(); }
        });
        return true;
    }

    // ---- Gemeinsame Sicherung aller Apps (seit v1.5, BackupHub.java) -------
    static final int REQ_BK_SAVE = 4823;
    static final int REQ_BK_OPEN = 4824;
    static final int REQ_BK_TREE = 4825;

    @android.webkit.JavascriptInterface
    public String backupList() { return BackupHub.list(activity); }

    @android.webkit.JavascriptInterface
    public String backupFolderInfo() { return BackupHub.folderInfo(activity); }

    /**
     * App zum Wiederherstellen vormerken und oeffnen: sie spielt die Sicherung
     * beim Start selbst ein. Laeuft sie noch im Hintergrund, wird sie vorher
     * beendet. HealthLog selbst beendet sich und spielt beim naechsten Oeffnen ein.
     */
    @android.webkit.JavascriptInterface
    public boolean backupRestore(String pkg) {
        if (!BackupHub.validPkg(pkg) || !BackupHub.file(activity, pkg).isFile()) return false;
        BackupHub.setPending(activity, pkg, true);
        if (pkg.equals(activity.getPackageName())) {
            activity.runOnUiThread(() -> {
                Toast.makeText(activity, "HealthLog beendet sich - bitte neu oeffnen", Toast.LENGTH_LONG).show();
                activity.finishAndRemoveTask();
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 900);
            });
            return true;
        }
        try {
            ((android.app.ActivityManager) activity.getSystemService(android.content.Context.ACTIVITY_SERVICE)).killBackgroundProcesses(pkg);
        } catch (Exception e) { /* laeuft nicht oder keine Erlaubnis: die App fragt dann nach einem Neustart */ }
        return launchApp(pkg);
    }

    @android.webkit.JavascriptInterface
    public void backupCancel(String pkg) { if (BackupHub.validPkg(pkg)) BackupHub.setPending(activity, pkg, false); }

    @android.webkit.JavascriptInterface
    public void backupExport() {
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, BackupHub.fileName());
            start(i, REQ_BK_SAVE, "hlBackupDone", "'save',false,0");
        });
    }

    @android.webkit.JavascriptInterface
    public void backupImport() {
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            start(i, REQ_BK_OPEN, "hlBackupDone", "'open',false,0");
        });
    }

    @android.webkit.JavascriptInterface
    public void backupFolder() {
        activity.runOnUiThread(() -> start(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_BK_TREE, null, null));
    }

    /** Taegliche Sicherung in den Ordner, wenn faellig (force: jetzt). Meldung per hlBackupDone('auto', ok, n). */
    @android.webkit.JavascriptInterface
    public void backupAuto(final boolean force) {
        new Thread(() -> {
            int n = BackupHub.autoIfDue(activity, force);
            if (n != -1) js("hlBackupDone", "'auto'," + (n >= 0) + "," + Math.max(0, n));
        }, "BackupAuto").start();
    }

    private boolean onBackupResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_BK_SAVE && requestCode != REQ_BK_OPEN && requestCode != REQ_BK_TREE) return false;
        final Uri uri = (resultCode == Activity.RESULT_OK && data != null) ? data.getData() : null;
        if (uri == null) return true;
        if (requestCode == REQ_BK_TREE) {
            try {
                activity.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                BackupHub.setFolder(activity, uri);
                backupAuto(true);
            } catch (Exception e) {
                Toast.makeText(activity, "Ordner laesst sich nicht dauerhaft nutzen", Toast.LENGTH_LONG).show();
            }
            js("hlBackupDone", "'folder',true,0");
            return true;
        }
        final boolean save = requestCode == REQ_BK_SAVE;
        new Thread(() -> {
            int n = 0;
            boolean ok = false;
            String err = "";
            try {
                if (save) {
                    try (OutputStream os = activity.getContentResolver().openOutputStream(uri, "wt")) {
                        if (os == null) throw new java.io.IOException("kein Stream");
                        n = BackupHub.writeAll(activity, os);
                    }
                } else {
                    try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new java.io.IOException("kein Stream");
                        n = BackupHub.readAll(activity, in);
                    }
                }
                ok = true;
            } catch (Exception e) {
                err = e.getMessage() == null ? "" : e.getMessage();
            }
            js("hlBackupDone", (save ? "'save'" : "'open'") + "," + ok + "," + n + "," + org.json.JSONObject.quote(err));
        }, "BackupFile").start();
        return true;
    }

    // ---- Essensfoto + Gemini Nano (seit 1.9, MealPhoto.java / HlAi.java) ----
    private HlAi ai;
    private volatile String photo = null;

    private HlAi ai() { if (ai == null) ai = new HlAi(activity, webView); return ai; }

    @JavascriptInterface
    public String aiStatus() { return ai().status(); }

    @JavascriptInterface
    public void aiDownload() { ai().download(); }

    @JavascriptInterface
    public void aiPrompt(int id, String text, String imageB64) { ai().prompt(id, text == null ? "" : text, imageB64 == null ? "" : imageB64); }

    /** Kamera (true) oder Galerie (false). Ergebnis: window.hlPhoto(ok, fehler), Bild per takePhoto(). */
    @JavascriptInterface
    public void photoPick(final boolean camera) {
        activity.runOnUiThread(() -> {
            if (!MealPhoto.start(activity, camera)) js("hlPhoto", "false," + org.json.JSONObject.quote(camera ? "Keine Kamera-App gefunden" : "Keine Galerie gefunden"));
        });
    }

    @JavascriptInterface
    public String takePhoto() { String p = photo; photo = null; return p == null ? "" : p; }

    private boolean onPhotoResult(int requestCode, int resultCode, final Intent data) {
        if (requestCode != MealPhoto.REQ_PHOTO) return false;
        if (resultCode != Activity.RESULT_OK) { MealPhoto.file(activity).delete(); js("hlPhoto", "false,''"); return true; }
        new Thread(() -> {
            try {
                photo = MealPhoto.read(activity, data);
                js("hlPhoto", "true,''");
            } catch (Exception e) {
                js("hlPhoto", "false," + org.json.JSONObject.quote(String.valueOf(e.getMessage())));
            }
        }, "MealPhoto").start();
        return true;
    }

    FileBridge(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
        ai();   // Status frueh pruefen, damit der Dialog sofort weiss, ob Nano bereit ist
        OuraBg.schedule(activity.getApplicationContext());   // Oura-Abruf morgens im Hintergrund (seit 2.12)
        Reminder.schedule(activity.getApplicationContext());   // Abend-Erinnerung (seit 2.15)
    }

    @JavascriptInterface
    public void saveFile(String name, String text) {
        synchronized (lock) { pendingSave = text; }
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, name);
            start(i, REQ_SAVE, "hlFileSaved", "false");
        });
    }

    /** Wie saveFile, aber mit eigenem MIME-Typ (seit 2.15 fuer CSV, sonst haengt der Dateimanager .json an). */
    @JavascriptInterface
    public void saveFileAs(String name, String text, String mime) {
        synchronized (lock) { pendingSave = text; }
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime == null || mime.isEmpty() ? "*/*" : mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            start(i, REQ_SAVE, "hlFileSaved", "false");
        });
    }

    @JavascriptInterface
    public void openFile() {
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            // JSON hat auf Android keinen verlaesslichen MIME-Typ, deshalb
            // alles zulassen und in JS pruefen.
            i.setType("*/*");
            start(i, REQ_OPEN, null, null);
        });
    }

    /**
     * Legt einen Text in die Zwischenablage (Standardweg fuer den Export in
     * den Health-OS-Chat: dort einfuegen). Nativ statt document.execCommand,
     * weil das im WebView nicht verlaesslich ist.
     */
    @JavascriptInterface
    public void copyText(String text) {
        activity.runOnUiThread(() -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                Toast.makeText(activity, "Kopieren fehlgeschlagen", Toast.LENGTH_SHORT).show();
                return;
            }
            cm.setPrimaryClip(android.content.ClipData.newPlainText("HealthLog", text));
        });
    }

    @JavascriptInterface
    public void shareText(String text) {
        activity.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, text);
            try {
                activity.startActivity(Intent.createChooser(i, "Tag senden an"));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(activity, "Keine App zum Teilen gefunden", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @JavascriptInterface
    public String takePickedFile() {
        synchronized (lock) {
            String s = picked;
            picked = null;
            return s == null ? "" : s;
        }
    }

    @SuppressWarnings("deprecation")
    private void start(Intent i, int req, String failFn, String failArg) {
        try {
            activity.startActivityForResult(i, req);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "Keine Dateiauswahl verfuegbar", Toast.LENGTH_SHORT).show();
            if (failFn != null) js(failFn, failArg);
        }
    }

    /** Aus MainActivity.onActivityResult. true, wenn das Ergebnis uns gehoert. */
    boolean onResult(int requestCode, int resultCode, Intent data) {
        if (onBackupResult(requestCode, resultCode, data)) return true;
        if (onPhotoResult(requestCode, resultCode, data)) return true;
        if (requestCode != REQ_SAVE && requestCode != REQ_OPEN) return false;
        Uri uri = (resultCode == Activity.RESULT_OK && data != null) ? data.getData() : null;

        if (requestCode == REQ_SAVE) {
            String text;
            synchronized (lock) { text = pendingSave; pendingSave = null; }
            if (uri == null || text == null) { js("hlFileSaved", "false"); return true; }
            try (OutputStream os = activity.getContentResolver().openOutputStream(uri, "wt")) {
                if (os == null) throw new java.io.IOException("kein Stream");
                os.write(text.getBytes(StandardCharsets.UTF_8));
                js("hlFileSaved", "true");
            } catch (Exception e) {
                Toast.makeText(activity, "Speichern fehlgeschlagen", Toast.LENGTH_LONG).show();
                js("hlFileSaved", "false");
            }
            return true;
        }

        if (uri == null) return true;   // Auswahl abgebrochen
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("kein Stream");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new java.io.IOException("Datei zu gross");
            }
            synchronized (lock) { picked = new String(out.toByteArray(), StandardCharsets.UTF_8); }
            js("hlFileReady", "");
        } catch (Exception e) {
            Toast.makeText(activity, "Datei konnte nicht gelesen werden", Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private void js(String fn, String arg) {
        webView.post(() -> webView.evaluateJavascript(
            "window." + fn + " && window." + fn + "(" + arg + ")", null));
    }
}
