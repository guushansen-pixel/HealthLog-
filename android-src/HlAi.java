package __PACKAGE__;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.genai.common.DownloadCallback;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.common.GenAiException;
import com.google.mlkit.genai.prompt.Content;
import com.google.mlkit.genai.prompt.GenerateContentRequest;
import com.google.mlkit.genai.prompt.GenerateContentResponse;
import com.google.mlkit.genai.prompt.Generation;
import com.google.mlkit.genai.prompt.ImagePart;
import com.google.mlkit.genai.prompt.TextPart;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gemini Nano auf dem Geraet (ML Kit GenAI Prompt API ueber Android AICore),
 * aus der Web-App erreichbar ueber dieselbe Bruecke
 * "HlAndroid" (FileBridge reicht die Aufrufe hierher weiter). Kopie von second-brain/android-src/FundusAi.java (seit HealthLog 1.9, Essensfoto).
 *
 * Inhalte bleiben auf dem Geraet. Die Web-App ruft das nur auf, wenn der
 * Nutzer ein Essensfoto auswerten laesst.
 *
 * aiStatus(): "bereit" | "herunterladbar" | "laedt" | "nicht verfuegbar" | "pruefe"
 * aiDownload(): Modell ueber AICore laden lassen.
 * aiPrompt(id, text, bildB64): Antwort per window.hlAi(id, ok, text).
 */
public class HlAi {
    private final Activity activity;
    private final WebView webView;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private GenerativeModelFutures model;
    private volatile String status = "pruefe";

    HlAi(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
        exec.execute(this::init);
    }

    private void init() {
        try {
            model = GenerativeModelFutures.from(Generation.INSTANCE.getClient());
            refresh();
        } catch (Throwable t) {
            status = "nicht verfuegbar";
        }
    }

    private void refresh() {
        if (model == null) { status = "nicht verfuegbar"; return; }
        try {
            int s = model.checkStatus().get();
            if (s == FeatureStatus.AVAILABLE) status = "bereit";
            else if (s == FeatureStatus.DOWNLOADABLE) status = "herunterladbar";
            else if (s == FeatureStatus.DOWNLOADING) status = "laedt";
            else status = "nicht verfuegbar";
        } catch (Throwable t) {
            status = "nicht verfuegbar";
        }
        js("window.hlAiStatus && window.hlAiStatus(" + JSONObject.quote(status) + ")");
    }

    String status() {
        return status;
    }

    void download() {
        exec.execute(() -> {
            if (model == null) return;
            status = "laedt";
            try {
                model.download(new DownloadCallback() {
                    @Override public void onDownloadStarted(long bytesToDownload) { }
                    @Override public void onDownloadProgress(long totalBytesDownloaded) { }
                    @Override public void onDownloadCompleted() { exec.execute(HlAi.this::refresh); }
                    @Override public void onDownloadFailed(GenAiException e) { exec.execute(HlAi.this::refresh); }
                });
            } catch (Throwable t) {
                refresh();
            }
        });
    }

    void prompt(final int id, final String text, final String imageB64) {
        prompt(id, text, imageB64, 0, false);
    }

    /** maxTokens > 0: laengere Antworten erlauben (Abschreiben einer Buchseite);
     *  fullRes: Bild nicht verkleinern (Texterkennung braucht jedes Pixel). */
    void prompt(final int id, final String text, final String imageB64, final int maxTokens, final boolean fullRes) {
        exec.execute(() -> {
            if (model == null || !"bereit".equals(status)) {
                answer(id, false, "Gemini Nano ist nicht bereit (" + status + ")");
                return;
            }
            try {
                ListenableFuture<GenerateContentResponse> f;
                Bitmap bmp = null;
                if (imageB64 != null && !imageB64.isEmpty()) {
                    byte[] b = Base64.decode(imageB64, Base64.DEFAULT);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = fullRes ? 1 : 2;
                    bmp = BitmapFactory.decodeByteArray(b, 0, b.length, o);
                }
                if (bmp != null) {
                    GenerateContentRequest.Builder rb = new GenerateContentRequest.Builder(
                            new Content.Builder().addPart(new ImagePart(bmp)).addPart(new TextPart(text)).build());
                    rb.setTemperature(fullRes ? 0f : 0.2f);
                    if (maxTokens > 0) rb.setMaxOutputTokens(maxTokens);
                    f = model.generateContent(rb.build());
                } else {
                    GenerateContentRequest.Builder rb = new GenerateContentRequest.Builder(new TextPart(text));
                    rb.setTemperature(0.2f);
                    f = model.generateContent(rb.build());
                }
                GenerateContentResponse r = f.get();
                String out = r.getCandidates().isEmpty() ? "" : r.getCandidates().get(0).getText();
                answer(id, true, out == null ? "" : out);
            } catch (Throwable t) {
                answer(id, false, String.valueOf(t.getMessage()));
            }
        });
    }

    private void answer(int id, boolean ok, String text) {
        js("window.hlAi && window.hlAi(" + id + "," + ok + "," + JSONObject.quote(text) + ")");
    }

    private void js(final String call) {
        webView.post(() -> webView.evaluateJavascript(call, null));
    }
}
