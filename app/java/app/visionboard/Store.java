package app.visionboard;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Board data on disk, plus the words used by notifications and the widget. */
final class Store {
    private static final Object LOCK = new Object();

    static File photos(Context c) { File f = new File(c.getFilesDir(), "photos"); f.mkdirs(); return f; }

    static String read(Context c) {
        synchronized (LOCK) {
            try { return new String(Files.readAllBytes(new File(c.getFilesDir(), "board.json").toPath()), StandardCharsets.UTF_8); }
            catch (IOException e) { return ""; }
        }
    }

    static void write(Context c, String json) throws IOException {
        synchronized (LOCK) { atomic(new File(c.getFilesDir(), "board.json"), json.getBytes(StandardCharsets.UTF_8)); }
    }

    static void atomic(File target, byte[] data) throws IOException {
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(data); o.getFD().sync(); }
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    static JSONObject board(Context c) {
        try { return new JSONObject(read(c)); } catch (JSONException e) { return new JSONObject(); }
    }

    /** [title, line, line, ...] describing what to work on now. */
    static List<String> focus(Context c) {
        JSONArray goals = board(c).optJSONArray("goals");
        List<String> out = new ArrayList<>();
        if (goals == null || goals.length() == 0) {
            out.add("Your board is empty"); out.add("Open it and pin your first goal."); return out;
        }
        Calendar now = Calendar.getInstance();
        String month = String.format(Locale.US, "%d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1);
        List<String> due = new ArrayList<>(), anytime = new ArrayList<>();
        JSONObject next = null; int open = 0;
        for (int i = 0; i < goals.length(); i++) {
            JSONObject g = goals.optJSONObject(i);
            if (g == null || g.optBoolean("done")) continue;
            open++;
            String d = g.optString("d");
            if (d.isEmpty()) anytime.add(line(g));
            else if (d.compareTo(month) <= 0) due.add(line(g));
            else if (next == null || d.compareTo(next.optString("d")) < 0) next = g;
        }
        if (open == 0) { out.add("Every goal is done"); out.add("Pin another one if you have room for it."); return out; }
        String name = now.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.ENGLISH);
        if (!due.isEmpty()) {
            out.add(due.size() == 1 ? "1 goal to work on in " + name : due.size() + " goals to work on in " + name);
            out.addAll(due);
        } else if (next != null) {
            String m = new java.text.DateFormatSymbols(Locale.ENGLISH).getMonths()[Integer.parseInt(next.optString("d").substring(5, 7)) - 1];
            out.add("Coming up in " + m); out.add(line(next));
        } else { out.add("Goals for any time this year"); out.addAll(anytime); }
        return out;
    }

    static String day(Calendar c) {
        return String.format(Locale.US, "%d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** What was logged on a day: ml water, g gym, s steps typed in, j journal. Never null. */
    static JSONObject log(JSONObject board, String day) {
        JSONObject days = board.optJSONObject("days"), d = days == null ? null : days.optJSONObject(day);
        return d == null ? new JSONObject() : d;
    }

    static int target(JSONObject board, String key, int fallback) {
        JSONObject t = board.optJSONObject("targets");
        return t == null ? fallback : t.optInt(key, fallback);
    }

    /** Version 3 counted glasses (w); one glass is 250 ml. */
    static int ml(JSONObject o) { return o == null ? 0 : o.optInt("ml") + o.optInt("w") * 250; }

    /** Grams of protein in what was eaten; r is grams in one serving and q is how many. */
    static int protein(JSONObject log) {
        JSONArray f = log.optJSONArray("f"); int n = 0;
        for (int i = 0; f != null && i < f.length(); i++) { JSONObject x = f.optJSONObject(i); if (x != null) n += x.optInt("r") * x.optInt("q", 1); }
        return n;
    }

    static String litres(int ml) { return new java.text.DecimalFormat("0.##", new java.text.DecimalFormatSymbols(Locale.ENGLISH)).format(ml / 1000.0) + " L"; }

    private static android.content.SharedPreferences water(Context c) { return c.getSharedPreferences("water", Context.MODE_PRIVATE); }

    static int pendingWater(Context c, String day) { synchronized (LOCK) { int n = water(c).getInt(day, 0); return n < 50 ? n * 250 : n; } }

    static void drink(Context c) {
        synchronized (LOCK) { String d = day(Calendar.getInstance()); water(c).edit().putInt(d, pendingWater(c, d) + 250).commit(); }
    }

    static String takeWater(Context c) {
        synchronized (LOCK) { String s = new JSONObject(water(c).getAll()).toString(); water(c).edit().clear().commit(); return s; }
    }

    private static String line(JSONObject g) {
        JSONArray steps = g.optJSONArray("steps");
        for (int i = 0; steps != null && i < steps.length(); i++) {
            JSONObject s = steps.optJSONObject(i);
            if (s != null && !s.optBoolean("x")) return g.optString("t") + ". Next: " + s.optString("t");
        }
        return g.optString("t");
    }
    private Store() {}
}
