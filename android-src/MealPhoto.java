package __PACKAGE__;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;

/**
 * Essensfoto (seit HealthLog 1.9): Kamera oder Galerie, verkleinert auf hoechstens
 * 1024 px, als JPEG-Base64 fuer Gemini Nano. Das Foto wird nirgends gespeichert:
 * die Kamera schreibt in eine Datei im Cache (ueber diesen Provider, ohne
 * Kamera-Berechtigung), die nach dem Lesen geloescht wird.
 */
public class MealPhoto extends ContentProvider {
    static final int REQ_PHOTO = 4830;
    private static final int MAX_PX = 1024;

    static File file(android.content.Context c) {
        File dir = new File(c.getCacheDir(), "meal");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "meal.jpg");
    }

    static Uri uri(android.content.Context c) {
        return Uri.parse("content://" + c.getPackageName() + ".photo/meal.jpg");
    }

    /** Kamera (true) oder Galerie (false) starten. false, wenn keine passende App da ist. */
    static boolean start(Activity a, boolean camera) {
        try {
            if (camera) {
                File f = file(a);
                if (f.exists()) f.delete();
                Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                i.putExtra(MediaStore.EXTRA_OUTPUT, uri(a));
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.startActivityForResult(i, REQ_PHOTO);
            } else {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                a.startActivityForResult(i, REQ_PHOTO);
            }
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }

    /** Ergebnis lesen: Base64-JPEG oder Exception. data == null bei der Kamera. */
    static String read(Activity a, Intent data) throws Exception {
        Uri src = data != null && data.getData() != null ? data.getData() : null;
        File f = file(a);
        byte[] bytes;
        if (src == null) {
            if (!f.exists() || f.length() == 0) throw new Exception("Kein Foto bekommen");
            bytes = readAll(new java.io.FileInputStream(f));
        } else {
            InputStream in = a.getContentResolver().openInputStream(src);
            if (in == null) throw new Exception("Bild nicht lesbar");
            bytes = readAll(in);
        }
        try {
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, b);
            int s = 1;
            while (Math.max(b.outWidth, b.outHeight) / (s * 2) >= MAX_PX) s *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (bmp == null) throw new Exception("Kein Bild");
            int rot = 0;
            try {
                ExifInterface ex = new ExifInterface(new java.io.ByteArrayInputStream(bytes));
                int or = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                rot = or == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : or == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : or == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            } catch (Exception ignored) { }
            float k = Math.min(1f, (float) MAX_PX / Math.max(bmp.getWidth(), bmp.getHeight()));
            Matrix m = new Matrix();
            m.postScale(k, k);
            if (rot != 0) m.postRotate(rot);
            Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            ByteArrayOutputStream jo = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 85, jo);
            return Base64.encodeToString(jo.toByteArray(), Base64.NO_WRAP);
        } finally {
            if (f.exists()) f.delete();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try (InputStream s = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = s.read(buf)) > 0) {
                o.write(buf, 0, n);
                if (o.size() > 40 * 1024 * 1024) throw new Exception("Bild zu gross");
            }
            return o.toByteArray();
        }
    }

    // ---- Provider: nur die eine Cache-Datei, nur fuer die Kamera-App mit Freigabe ----
    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"meal.jpg".equals(uri.getLastPathSegment())) throw new FileNotFoundException();
        File f = file(getContext());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode == null ? "rw" : mode));
    }

    @Override public String getType(Uri uri) { return "image/jpeg"; }
    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
