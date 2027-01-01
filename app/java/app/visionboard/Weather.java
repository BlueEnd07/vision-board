package app.visionboard;

import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.json.*;

/** The temperature outside, from Open-Meteo. Off until the user picks a place. Only a rough position (about 10 km) is ever sent. */
final class Weather {
    private static boolean busy;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("weather", Context.MODE_PRIVATE); }

    /** {"place":"...","near":bool,"at":ms,"data":{...}} or {} when no place is chosen. */
    static String state(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("lat")) return "{}";
        try {
            JSONObject o = new JSONObject().put("place", p.getString("place", "")).put("near", p.getBoolean("near", false)).put("at", p.getLong("at", 0));
            String d = p.getString("data", ""); if (!d.isEmpty()) o.put("data", new JSONObject(d));
            return o.toString();
        } catch (JSONException e) { return "{}"; }
    }

    private static float rough(double v) { return Math.round(v * 10) / 10f; }

    static void set(Context c, String place, double lat, double lon, boolean near) {
        prefs(c).edit().clear().putString("place", place).putFloat("lat", rough(lat)).putFloat("lon", rough(lon)).putBoolean("near", near).commit();
    }
    static void clear(Context c) { prefs(c).edit().clear().commit(); }

    /** Fetches again when the last answer is over 30 minutes old. done(false) only when it tried and could not. */
    static void sync(Context c, Consumer<Boolean> done) {
        SharedPreferences p = prefs(c);
        long age = System.currentTimeMillis() - p.getLong("at", 0);
        if (!p.contains("lat") || age >= 0 && age < 30 * 60_000L) return;
        synchronized (Weather.class) { if (busy) return; busy = true; }
        if (p.getBoolean("near", false)) { // follow the phone when Android already knows where it is
            Location l = last(c, 360); if (l != null) p.edit().putFloat("lat", rough(l.getLatitude())).putFloat("lon", rough(l.getLongitude())).commit();
        }
        float lat = p.getFloat("lat", 0), lon = p.getFloat("lon", 0);
        new Thread(() -> {
            boolean ok = false;
            try {
                JSONObject o = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current=temperature_2m,apparent_temperature,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"));
                JSONObject n = o.getJSONObject("current"), d = o.getJSONObject("daily");
                JSONObject keep = new JSONObject().put("t", n.getDouble("temperature_2m")).put("feels", n.getDouble("apparent_temperature")).put("code", n.getInt("weather_code"))
                    .put("day", n.getInt("is_day") == 1).put("hi", d.getJSONArray("temperature_2m_max").getDouble(0)).put("lo", d.getJSONArray("temperature_2m_min").getDouble(0));
                if (p.contains("lat") && p.getFloat("lat", 0) == lat && p.getFloat("lon", 0) == lon) // the place may have changed meanwhile
                    p.edit().putString("data", keep.toString()).putLong("at", System.currentTimeMillis()).commit();
                ok = true;
            } catch (IOException | JSONException e) { android.util.Log.w("VisionBoard", "weather", e); }
            synchronized (Weather.class) { busy = false; }
            done.accept(ok);
        }).start();
    }

    /** Places with this name, as [{"n":"Hyderabad","r":"Telangana, India","lat":..,"lon":..}]; null when it could not look. */
    static String find(String name) {
        try {
            JSONArray a = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&format=json&name=" + URLEncoder.encode(name, "UTF-8"))).optJSONArray("results"), out = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i); String s = x.optString("admin1"), k = x.optString("country");
                out.put(new JSONObject().put("n", x.getString("name")).put("r", s.isEmpty() ? k : s + ", " + k).put("lat", x.getDouble("latitude")).put("lon", x.getDouble("longitude")));
            }
            return out.toString();
        } catch (IOException | JSONException e) { return null; }
    }

    private static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12000); h.setReadTimeout(12000); h.setRequestProperty("User-Agent", "vision-board-app");
        try {
            if (h.getResponseCode() != 200) throw new IOException("status " + h.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096];
            try (InputStream i = h.getInputStream()) { for (int n; (n = i.read(buf)) > 0; ) { b.write(buf, 0, n); if (b.size() > 200_000) throw new IOException("too big"); } }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } finally { h.disconnect(); }
    }

    static boolean allowed(Context c) { return c.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED; }

    /** The newest position the phone already has, if it is no older than this many minutes. */
    private static Location last(Context c, long minutes) {
        if (!allowed(c)) return null;
        LocationManager m = c.getSystemService(LocationManager.class); Location best = null;
        for (String p : m.getProviders(true)) try {
            Location l = m.getLastKnownLocation(p);
            if (l != null && System.currentTimeMillis() - l.getTime() < minutes * 60_000L && (best == null || l.getTime() > best.getTime())) best = l;
        } catch (SecurityException e) { /* this source needs the exact position, which the app does not ask for */ }
        return best;
    }

    /** Main thread. Finds roughly where the phone is, or gives null after 20 seconds. */
    @SuppressWarnings("deprecation")
    static void locate(Context c, Consumer<Location> done) {
        Location l = last(c, 30); if (l != null) { done.accept(l); return; }
        LocationManager m = c.getSystemService(LocationManager.class); Handler h = new Handler(Looper.getMainLooper()); boolean[] over = {false};
        LocationListener[] on = new LocationListener[1];
        Consumer<Location> end = x -> { if (over[0]) return; over[0] = true; m.removeUpdates(on[0]); h.removeCallbacksAndMessages(null); done.accept(x); };
        on[0] = new LocationListener() {
            @Override public void onLocationChanged(Location x) { end.accept(x); }
            @Override public void onProviderDisabled(String p) {}
            @Override public void onProviderEnabled(String p) {}
            @Override public void onStatusChanged(String p, int s, Bundle b) {}
        };
        boolean any = false;
        for (String p : m.getProviders(true)) if (!p.equals(LocationManager.PASSIVE_PROVIDER))
            try { m.requestLocationUpdates(p, 0, 0, on[0], Looper.getMainLooper()); any = true; } catch (SecurityException e) { /* as above */ }
        if (any) h.postDelayed(() -> end.accept(last(c, 360)), 20000); else end.accept(last(c, 360));
    }
    private Weather() {}
}
