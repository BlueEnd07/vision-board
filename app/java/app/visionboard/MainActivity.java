package app.visionboard;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final String HOST = "board.local";
    private static final int PICK = 1, EXPORT = 2, NOTIFY = 3, STEPS = 4, HEALTH = 5, PLACE = 6, SHOOT = 7, CHOOSE = 8;
    private WebView web;
    private ValueCallback<Uri[]> picking;
    private String exporting, startTab = "";
    private long askedAt;
    private static String scanned = ""; // kept until the page takes it, because Android may restart the app behind the camera

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ReminderReceiver.channels(this);
        StepService.start(this);
        startTab = tabOf(getIntent());
        SharedPreferences look = getPreferences(MODE_PRIVATE);
        web = new WebView(this);
        paint(look.getInt("bg", 0xFFFFF8E3), look.getInt("nav", 0xFFFFFFFF), look.getBoolean("light", true));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picking != null) picking.onReceiveValue(null);
                picking = cb;
                try { startActivityForResult(p.createIntent(), PICK); return true; }
                catch (ActivityNotFoundException e) { picking = null; return false; }
            }
        });
        Updater.listen(o -> js("window.updateSays && updateSays(" + o + ")"));
        setContentView(web);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    /** Everything the page loads comes from the app itself; only Updater, Weather and the food scanner's one download ever go online. */
    private WebResourceResponse serve(Uri u) {
        String p = String.valueOf(u.getPath());
        try {
            if (HOST.equals(u.getHost())) {
                if (p.startsWith("/photo/") && photoName(p.substring(7)))
                    return new WebResourceResponse("image/jpeg", null, new FileInputStream(new File(Store.photos(this), p.substring(7))));
                if (p.equals("/index.html")) return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                if (p.matches("/season/(1[0-2]|[1-9])\\.webp")) return new WebResourceResponse("image/webp", null, getAssets().open(p.substring(1)));
                if (p.startsWith("/poster/") && PosterWidget.ART.contains(p.substring(8).replace(".webp", ""))) return new WebResourceResponse("image/webp", null, getAssets().open(p.substring(1)));
                if (p.equals("/bricolage.woff2")) return new WebResourceResponse("font/woff2", null, getAssets().open("bricolage.woff2"));
            }
        } catch (IOException e) { /* falls through to 404 */ }
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }

    private static boolean photoName(String n) { return n.matches("[a-z0-9]{1,40}\\.jpg"); }

    private static String tabOf(Intent i) {
        String t = i == null ? null : i.getStringExtra("tab");
        if (i != null && "android.intent.action.VIEW_PERMISSION_USAGE".equals(i.getAction())) return "Settings";
        return "Board".equals(t) || "Cycle".equals(t) || "Food".equals(t) ? t : "Today";
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        startTab = tabOf(i); // for when Android had closed the app and the page is still loading
        if (i.hasExtra("tab") || "Settings".equals(tabOf(i))) js("window.openTab && openTab('" + tabOf(i) + "')");
    }

    /** Colours the system bars and the blank page behind the board to match the chosen design. */
    private void paint(int bg, int nav, boolean light) {
        web.setBackgroundColor(bg);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(nav);
        getWindow().getDecorView().setSystemUiVisibility(light
            ? android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
    }

    private void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    private boolean allowed() { return getSystemService(NotificationManager.class).areNotificationsEnabled(); }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBack ? goBack() : false", r -> { if (!"true".equals(r)) finish(); });
    }

    @Override protected void onResume() { super.onResume(); web.onResume(); js("window.resumed && resumed()"); pullSteps(); }

    /** Stops the moving pictures while the app is out of sight, to save battery. */
    @Override protected void onPause() { super.onPause(); js("window.flush && flush()"); new Thread(() -> BoardWidget.refresh(getApplicationContext())).start(); web.postDelayed(() -> { if (!hasWindowFocus()) web.onPause(); }, 400); }

    private void pullSteps() {
        if (!Health.isOn(this)) return;
        if (StepService.isOn(this)) StepService.turnOff(this);
        Health.sync(this, () -> js("window.healthIn && healthIn()"));
    }

    private void pullWeather() { Weather.sync(getApplicationContext(), ok -> js("window.weatherIn && weatherIn()")); }

    private void locate() {
        js("window.placeSays && placeSays('Looking for where you are.')");
        Weather.locate(this, l -> {
            if (l == null) { js("window.placeSays && placeSays('Your phone could not tell where it is. Turn on Location, or type your city.')"); return; }
            Weather.set(this, "Near you", l.getLatitude(), l.getLongitude(), true); pullWeather(); js("window.placeSet && placeSet()");
        });
    }

    private void scan(Uri photo) {
        js("window.scanSays && scanSays('looking',0)");
        Context c = getApplicationContext();
        new Thread(() -> {
            String r = FoodScan.look(c, photo); ShotProvider.file(c).delete();
            scanned = r; js("window.scanDone && scanDone()");
        }).start();
    }

    private void openHealth() {
        for (String action : new String[]{"android.health.connect.action.MANAGE_HEALTH_PERMISSIONS", "android.health.connect.action.HEALTH_HOME_SETTINGS"})
            try { startActivity(new Intent(action).putExtra(Intent.EXTRA_PACKAGE_NAME, getPackageName())); return; }
            catch (ActivityNotFoundException | SecurityException e) { /* try the next screen */ }
        js("toast('Open your phone settings and search for Health Connect.')");
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        if (code == STEPS) {
            if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) StepService.turnOn(this);
            else js("toast('To count steps, allow Physical activity for this app in your phone settings.')");
        }
        if (code == HEALTH) {
            if (Health.allowed(this)) { Health.set(this, true); StepService.turnOff(this); pullSteps(); }
            else if (System.currentTimeMillis() - askedAt < 700) openHealth(); // Android stops asking after two refusals
            else js("toast('Steps were not connected. Allow Steps to use Samsung Health.')");
        }
        if (code == PLACE) {
            if (Weather.allowed(this)) locate(); else js("window.placeSays && placeSays('Location is not allowed. Type your city instead.')");
            return;
        }
        js("resumed()");
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == PICK && picking != null) {
            picking.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            picking = null;
        } else if (req == SHOOT) {
            if (res == RESULT_OK && ShotProvider.file(this).length() > 0) scan(ShotProvider.SHOT); else ShotProvider.file(this).delete();
        } else if (req == CHOOSE) {
            if (res == RESULT_OK && data != null && data.getData() != null) scan(data.getData());
        } else if (req == EXPORT) {
            String text = exporting; exporting = null;
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            if (text == null) { js("toast('The backup was not saved. Try again.')"); return; }
            Uri to = data.getData();
            new Thread(() -> {
                try (OutputStream o = getContentResolver().openOutputStream(to, "wt")) {
                    o.write(text.getBytes(StandardCharsets.UTF_8)); o.flush();
                    js("toast('Backup saved')");
                } catch (Exception e) { js("toast('The backup was not saved. Try another folder.')"); }
            }).start();
        }
    }

    private final class Bridge {
        @JavascriptInterface public String load() { return Store.read(MainActivity.this); }

        @JavascriptInterface public boolean save(String json) {
            try { Store.write(MainActivity.this, json); } catch (IOException e) { return false; }
            ReminderReceiver.schedule(MainActivity.this);
            BoardWidget.refresh(MainActivity.this);
            return true;
        }

        @JavascriptInterface public boolean savePhoto(String name, String base64) {
            if (!photoName(name)) return false;
            try { Store.atomic(new File(Store.photos(MainActivity.this), name), Base64.decode(base64, Base64.DEFAULT)); return true; }
            catch (IOException | IllegalArgumentException e) { return false; }
        }

        @JavascriptInterface public String readPhoto(String name) {
            if (!photoName(name)) return "";
            try { return Base64.encodeToString(java.nio.file.Files.readAllBytes(new File(Store.photos(MainActivity.this), name).toPath()), Base64.NO_WRAP); }
            catch (IOException e) { return ""; }
        }

        /** Deletes photos no goal uses any more. */
        @JavascriptInterface public void prune(String keepJson) {
            try {
                Set<String> keep = new HashSet<>(); JSONArray a = new JSONArray(keepJson);
                for (int i = 0; i < a.length(); i++) keep.add(a.getString(i));
                File[] all = Store.photos(MainActivity.this).listFiles();
                if (all != null) for (File f : all) if (!keep.contains(f.getName())) f.delete();
            } catch (org.json.JSONException e) { /* keep everything */ }
        }

        @JavascriptInterface public boolean canNotify() { return allowed(); }

        @JavascriptInterface public void askNotify(boolean fromSettings) {
            runOnUiThread(() -> {
                if (allowed()) return;
                SharedPreferences sp = getPreferences(MODE_PRIVATE);
                boolean canAsk = Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                    && (!sp.getBoolean("asked", false) || shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS"));
                if (canAsk) {
                    sp.edit().putBoolean("asked", true).apply();
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, NOTIFY);
                } else if (fromSettings) {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            });
        }

        @JavascriptInterface public void notifyNow(String kind) { ReminderReceiver.show(MainActivity.this, kind, true); }

        @JavascriptInterface public String startTab() { return startTab; }

        @JavascriptInterface public void look(int bg, int nav, boolean light) {
            getPreferences(MODE_PRIVATE).edit().putInt("bg", bg).putInt("nav", nav).putBoolean("light", light).apply();
            runOnUiThread(() -> paint(bg, nav, light));
        }

        /** Glasses logged from notifications since the page last asked. */
        @JavascriptInterface public String takeWater() { return Store.takeWater(MainActivity.this); }

        @JavascriptInterface public String steps() { return StepService.counts(MainActivity.this); }
        @JavascriptInterface public boolean hasStepSensor() { return StepService.sensor(MainActivity.this) != null; }
        @JavascriptInterface public boolean stepsOn() { return StepService.isOn(MainActivity.this); }
        @JavascriptInterface public void stopSteps() { StepService.turnOff(MainActivity.this); }
        @JavascriptInterface public void startSteps() {
            runOnUiThread(() -> {
                if (StepService.permitted(MainActivity.this)) { StepService.turnOn(MainActivity.this); js("resumed()"); }
                else requestPermissions(new String[]{"android.permission.ACTIVITY_RECOGNITION"}, STEPS);
            });
        }

        /** "none" on phones without Health Connect built in, otherwise "on" or "off". */
        @JavascriptInterface public String health() { return !Health.supported(MainActivity.this) ? "none" : Health.isOn(MainActivity.this) ? "on" : "off"; }
        @JavascriptInterface public String healthState() {
            try {
                return new org.json.JSONObject().put("source", Health.source(MainActivity.this)).put("problem", Health.problem(MainActivity.this))
                    .put("at", Health.checked(MainActivity.this)).put("seen", new org.json.JSONObject(Health.seen(MainActivity.this))).toString();
            } catch (org.json.JSONException e) { return "{}"; }
        }
        @JavascriptInterface public String healthSource() { return Health.source(MainActivity.this); }
        @JavascriptInterface public void pullHealth() { runOnUiThread(MainActivity.this::pullSteps); }
        @JavascriptInterface public void disconnectHealth() { Health.set(MainActivity.this, false); }
        @JavascriptInterface public void openHealthSettings() { runOnUiThread(MainActivity.this::openHealth); }
        @JavascriptInterface public void connectHealth() {
            runOnUiThread(() -> {
                if (Health.allowed(MainActivity.this)) { Health.set(MainActivity.this, true); StepService.turnOff(MainActivity.this); pullSteps(); js("resumed()"); }
                else { askedAt = System.currentTimeMillis(); requestPermissions(Health.permissions(MainActivity.this), HEALTH); }
            });
        }

        @JavascriptInterface public String weather() { return Weather.state(MainActivity.this); }
        @JavascriptInterface public void pullWeather() { MainActivity.this.pullWeather(); }
        @JavascriptInterface public void clearPlace() { Weather.clear(MainActivity.this); }
        @JavascriptInterface public void setPlace(String name, double lat, double lon) { Weather.set(MainActivity.this, name, lat, lon, false); MainActivity.this.pullWeather(); }
        @JavascriptInterface public void findPlace(String name) {
            new Thread(() -> js("window.placesIn && placesIn(" + Weather.find(name) + ")")).start();
        }
        @JavascriptInterface public void locate() {
            runOnUiThread(() -> { if (Weather.allowed(MainActivity.this)) MainActivity.this.locate(); else requestPermissions(new String[]{"android.permission.ACCESS_COARSE_LOCATION"}, PLACE); });
        }

        @JavascriptInterface public boolean scanReady() { return FoodScan.ready(MainActivity.this); }
        @JavascriptInterface public void scanDownload() { FoodScan.download(getApplicationContext(), (state, pct) -> js("window.scanSays && scanSays('" + state + "'," + pct + ")")); }
        @JavascriptInterface public void scanRemove() { FoodScan.remove(MainActivity.this); }
        @JavascriptInterface public String scanResult() { String s = scanned; scanned = ""; return s; }
        @JavascriptInterface public void scanFood(boolean camera) {
            runOnUiThread(() -> {
                try {
                    if (camera) {
                        ShotProvider.file(MainActivity.this).delete();
                        Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, ShotProvider.SHOT)
                            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        i.setClipData(ClipData.newRawUri("", ShotProvider.SHOT));
                        startActivityForResult(i, SHOOT);
                    } else startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), CHOOSE);
                } catch (ActivityNotFoundException | SecurityException e) { js("toast('" + (camera ? "The camera did not open. Choose a photo instead." : "No app on this phone can choose a photo.") + "')"); }
            });
        }

        @JavascriptInterface public int version() { return (int) Updater.version(MainActivity.this); }
        @JavascriptInterface public void checkUpdate(boolean quiet) { Updater.check(getApplicationContext(), quiet); }
        @JavascriptInterface public void installUpdate() { runOnUiThread(() -> Updater.install(MainActivity.this)); }

        @JavascriptInterface public String poster() { return PosterWidget.now(MainActivity.this).toString(); }
        @JavascriptInterface public boolean hasPoster() { return PosterWidget.ids(MainActivity.this).length > 0; }
        @JavascriptInterface public void addPoster() { pin(PosterWidget.class, "Picture for today"); }
        @JavascriptInterface public void addWidget() { pin(BoardWidget.class, "This month\u2019s goals"); }

        private void pin(Class<?> widget, String name) {
            runOnUiThread(() -> {
                android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(MainActivity.this);
                if (!m.isRequestPinAppWidgetSupported()
                    || !m.requestPinAppWidget(new ComponentName(MainActivity.this, widget), null, null))
                    js("toast('Press and hold your home screen, choose Widgets, then Vision board, then " + name + ".')");
            });
        }

        @JavascriptInterface public void export(String name, String json) {
            exporting = json;
            runOnUiThread(() -> {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), EXPORT);
                } catch (ActivityNotFoundException e) { js("toast('No app on this phone can save files.')"); }
            });
        }
    }
}
