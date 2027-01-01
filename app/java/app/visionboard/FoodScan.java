package app.visionboard;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Says which foods a photo looks like. Everything runs on the phone: the photo is never sent anywhere.
 * The recogniser (SigLIP 2, Apache 2.0) is a one-time download, so app updates stay small.
 * foods.bin holds one fingerprint for each line of foods.txt that has a description, then a few for things that are not food.
 */
final class FoodScan {
    static final int SIZE = 54_630_849;
    private static final String NAME = "download/food-model-1/food-model.onnx", SHA = "a0740d409b91ba59c273efa530b238efcf603fd968c7940bf313f071a5de27ed";
    private static final int WIDTH = 768;
    private static boolean busy;

    interface Says { void say(String state, int pct); }

    private static File model(Context c) { return new File(c.getFilesDir(), "food-model.onnx"); }
    static boolean ready(Context c) { return model(c).length() == SIZE; }
    static void remove(Context c) { model(c).delete(); }
    private static synchronized boolean begin() { if (busy) return false; busy = true; return true; }

    static void download(Context c, Says to) {
        if (!begin()) return;
        to.say("loading", 0);
        new Thread(() -> {
            File part = new File(c.getCacheDir(), "food-model.part");
            try {
                java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
                int[] last = {0};
                try (OutputStream o = new java.security.DigestOutputStream(new BufferedOutputStream(new FileOutputStream(part)), d)) {
                    Updater.fetch(NAME, o, SIZE, pct -> { if (pct > last[0]) { last[0] = pct; to.say("loading", pct); } });
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : d.digest()) hex.append(String.format("%02x", b));
                if (!hex.toString().equals(SHA)) throw new IOException("wrong file");
                java.nio.file.Files.move(part.toPath(), model(c).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                to.say("ready", 100);
            } catch (IOException | java.security.GeneralSecurityException e) {
                android.util.Log.w("VisionBoard", "food model", e); to.say("failed", 0);
            } finally { part.delete(); busy = false; }
        }).start();
    }

    /** {"foods":[best first], "pic":"small preview"}; an empty list when it does not look like food; {"error":true} when it could not look. */
    static String look(Context c, Uri photo) {
        try {
            Bitmap b = open(c, photo);
            List<String> foods = match(c, b);
            float k = 360f / Math.max(b.getWidth(), b.getHeight());
            Bitmap s = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            ByteArrayOutputStream o = new ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, 80, o);
            return new JSONObject().put("foods", new JSONArray(foods)).put("pic", "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)).toString();
        } catch (IOException | OrtException | JSONException | RuntimeException | OutOfMemoryError | UnsatisfiedLinkError e) {
            android.util.Log.w("VisionBoard", "food scan", e); return "{\"error\":true}";
        }
    }

    private static Bitmap open(Context c, Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        try (InputStream i = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(i, null, o); }
        o.inJustDecodeBounds = false; o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth, o.outHeight) / 448)));
        Bitmap b; int turn = 0;
        try (InputStream i = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(i, null, o); }
        if (b == null) throw new IOException("not a picture");
        try (InputStream i = c.getContentResolver().openInputStream(u)) {
            int e = new ExifInterface(i).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            turn = e == 6 ? 90 : e == 3 ? 180 : e == 8 ? 270 : 0;
        } catch (IOException e) { /* no rotation noted */ }
        if (turn == 0) return b;
        Matrix m = new Matrix(); m.postRotate(turn);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static List<String> match(Context c, Bitmap photo) throws IOException, OrtException {
        int[] px = new int[224 * 224]; Bitmap.createScaledBitmap(photo, 224, 224, true).getPixels(px, 0, 224, 0, 0, 224, 224);
        float[] in = new float[3 * px.length];
        for (int i = 0; i < px.length; i++) for (int ch = 0; ch < 3; ch++) in[ch * px.length + i] = ((px[i] >> (16 - 8 * ch)) & 255) / 127.5f - 1;
        float[] v;
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions so = new OrtSession.SessionOptions()) {
            so.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
            try (OrtSession s = env.createSession(model(c).getPath(), so); // opened for one photo, then let go: it is large
                 OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(in), new long[]{1, 3, 224, 224});
                 OrtSession.Result r = s.run(Collections.singletonMap("pixel_values", t), Collections.singleton("pooler_output"))) {
                v = ((float[][]) r.get(0).getValue())[0];
            }
        }
        List<String> names = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("foods.txt"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) { String[] p = l.split("\\|", -1); if (!p[3].isEmpty()) names.add(p[0]); }
        }
        List<Object[]> found = new ArrayList<>(); double not = -9;
        try (DataInputStream d = new DataInputStream(new BufferedInputStream(c.getAssets().open("foods.bin")))) {
            int n = d.readInt(); byte[] row = new byte[WIDTH];
            for (int i = 0; i < n; i++) {
                d.readFully(row); double dot = 0, len = 0;
                for (int j = 0; j < WIDTH; j++) { dot += row[j] * v[j]; len += row[j] * row[j]; }
                double score = dot / Math.sqrt(len);
                if (i < names.size()) found.add(new Object[]{score, names.get(i)}); else not = Math.max(not, score);
            }
        }
        found.sort((a, b) -> Double.compare((Double) b[0], (Double) a[0]));
        List<String> out = new ArrayList<>();
        if ((Double) found.get(0)[0] > not) for (int i = 0; i < 5; i++) out.add((String) found.get(i)[1]);
        return out;
    }
    private FoodScan() {}
}
