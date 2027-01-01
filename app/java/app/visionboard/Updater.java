package app.visionboard;

import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.function.*;
import org.json.*;

/** Gets new versions from the project's GitHub releases. Nothing about the user is sent; it only downloads two files. */
public final class Updater extends BroadcastReceiver {
    private static final String BASE = "https://github.com/BlueEnd07/vision-board/releases/";
    private static final int MAX = 50_000_000;
    private static Consumer<JSONObject> screen; // the open page, told how things are going
    private static boolean busy;

    static void listen(Consumer<JSONObject> c) { screen = c; }

    private static void say(String state, Object... more) {
        try {
            JSONObject o = new JSONObject().put("state", state);
            for (int i = 0; i < more.length; i += 2) o.put((String) more[i], more[i + 1]);
            Consumer<JSONObject> s = screen; if (s != null) s.accept(o);
        } catch (JSONException e) { /* never: the keys are fixed */ }
    }

    static long version(Context c) {
        try { return code(c.getPackageManager().getPackageInfo(c.getPackageName(), 0)); }
        catch (PackageManager.NameNotFoundException e) { return 0; }
    }
    private static long code(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }

    private static synchronized boolean begin() { if (busy) return false; busy = true; return true; }

    /** quiet: the look every few hours when the app opens, which says nothing unless there is a new version. */
    static void check(Context c, boolean quiet) {
        SharedPreferences p = c.getSharedPreferences("update", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis(), since = now - p.getLong("at", 0);
        if (quiet && p.getLong("found", 0) > version(c)) say("ready", "version", p.getLong("found", 0), "notes", p.getString("notes", "")); // found earlier, not installed yet
        if (quiet && since >= 0 && since < 6 * 3600_000L || !begin()) return;
        new Thread(() -> {
            try {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                fetch("latest/download/latest.json", b, 100_000, n -> {});
                JSONObject o = new JSONObject(new String(b.toByteArray(), StandardCharsets.UTF_8));
                p.edit().putLong("at", now).putLong("found", o.getLong("version")).putString("notes", o.optString("notes")).apply();
                if (o.getLong("version") > version(c)) say("ready", "version", o.getLong("version"), "notes", o.optString("notes"));
                else if (!quiet) say("latest");
            } catch (IOException | JSONException e) { if (!quiet) say("failed", "why", "Could not reach GitHub. Check your internet and try again."); }
            finally { busy = false; }
        }).start();
    }

    private static void fetch(String name, OutputStream to, int max, IntConsumer progress) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(BASE + name).openConnection();
        h.setConnectTimeout(15000); h.setReadTimeout(20000); h.setUseCaches(false); h.setRequestProperty("User-Agent", "vision-board-app");
        try {
            if (h.getResponseCode() != 200) throw new IOException("status " + h.getResponseCode());
            int size = h.getContentLength(), got = 0, n; byte[] buf = new byte[16384];
            try (InputStream in = h.getInputStream()) {
                while ((n = in.read(buf)) > 0) {
                    got += n; if (got > max) throw new IOException("too big");
                    to.write(buf, 0, n); progress.accept(size > 0 ? (int) (got * 100L / size) : 0);
                }
            }
            if (size > 0 && got != size) throw new IOException("cut short");
        } finally { h.disconnect(); }
    }

    /** Android asks the user before installing, and refuses any file not signed with this app's own key. */
    static void install(Context c) {
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            say("allow");
            try { c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()))); }
            catch (ActivityNotFoundException e) { say("failed", "why", "In your phone settings, allow this app to install apps, then try again."); }
            return;
        }
        if (!begin()) return;
        say("loading", "pct", 0);
        new Thread(() -> {
            File f = new File(c.getCacheDir(), "update.apk");
            // The exact version offered: just after a release, "latest" can still give the one before.
            long want = c.getSharedPreferences("update", Context.MODE_PRIVATE).getLong("found", 0);
            try {
                int[] last = {0};
                try (OutputStream o = new FileOutputStream(f)) { fetch("download/v" + want + "/vision-board.apk", o, MAX, pct -> { if (pct >= last[0] + 5) { last[0] = pct; say("loading", "pct", pct); } }); }
                PackageInfo got = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                if (got == null || !c.getPackageName().equals(got.packageName) || code(got) != want || want <= version(c)) throw new IOException("not a newer version of this app");
                PackageInstaller pi = c.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(c.getPackageName());
                int id = pi.createSession(params);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("app", 0, f.length())) {
                        byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                        s.fsync(o);
                    }
                    s.commit(PendingIntent.getBroadcast(c, 70, new Intent(c, Updater.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
                }
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("VisionBoard", "update failed", e);
                say("failed", "why", "The update did not download. Check your internet and try again.");
            } finally { f.delete(); busy = false; }
        }).start();
    }

    /** Android reports back here: first to ask the user, then only if it did not work. */
    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            say("asking");
            if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) say("again");
        else if (status != PackageInstaller.STATUS_SUCCESS) {
            android.util.Log.w("VisionBoard", "install refused: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            say("failed", "why", "Android did not install the update. Free some space and try again.");
        }
    }
}
