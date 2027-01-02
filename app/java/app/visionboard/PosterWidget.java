package app.visionboard;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.io.*;
import java.util.*;
import org.json.*;

/** The small picture for the home screen: it shows something still to do today, and how far along it is. */
public class PosterWidget extends AppWidgetProvider {
    static final List<String> ART = Arrays.asList("protein", "water", "gym", "steps", "read", "rest");
    private static final int[] BACK = {0xFFE2603A, 0xFFA9DCEC, 0xFFEF8FA6, 0xFF2F8F6B, 0xFFF5C52F, 0xFF2C3566};
    private static final int[][] ROWS = {{R.id.t0, R.id.b0}, {R.id.t1, R.id.b1}, {R.id.t2, R.id.b2}, {R.id.t3, R.id.b3}};

    /** Android calls this every half hour. */
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        refresh(c);
        if (!Health.isOn(c) || c.checkSelfPermission("android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND") != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        PendingResult wait = goAsync(); boolean[] over = {false}; // show newer steps if they come quickly
        Runnable once = () -> { if (!over[0]) { over[0] = true; refresh(c); wait.finish(); } };
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(once, 5000);
        Health.sync(c, once);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { refresh(c); }

    static int[] ids(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, PosterWidget.class)); }

    private static String num(int n) { return String.format(Locale.ENGLISH, "%,d", n); }

    private static JSONObject item(String kind, int have, int goal, String say) throws JSONException {
        return new JSONObject().put("kind", kind).put("part", Math.min(100, have * 100L / Math.max(1, goal))).put("done", have >= goal).put("say", say);
    }

    /** What to show now: kind (or photo), say, part 0 to 100 (-1 for no bar), and items with every count for today. */
    static JSONObject now(Context c) {
        JSONObject out = new JSONObject();
        try {
            JSONObject board = Store.board(c), set = board.optJSONObject("poster");
            Calendar t = Calendar.getInstance(); String today = Store.day(t); JSONObject log = Store.log(board, today);
            int pr = Store.protein(log), prGoal = Store.target(board, "pr", 60), ml = Store.ml(log) + Store.pendingWater(c, today),
                mlGoal = Store.ml(board.optJSONObject("targets")), steps = StepService.today(c, board), stGoal = Store.target(board, "s", 8000), gym = 0, gymGoal = Store.target(board, "g", 3);
            if (mlGoal == 0) mlGoal = 2000;
            for (Calendar d = (Calendar) t.clone(); ; d.add(Calendar.DATE, -1)) {
                if (Store.log(board, Store.day(d)).optBoolean("g")) gym++;
                if (d.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) break;
            }
            List<JSONObject> items = new ArrayList<>();
            items.add(item("protein", pr, prGoal, "Protein " + pr + " of " + prGoal + " g"));
            items.add(item("water", ml, mlGoal, "Water " + Store.litres(ml).replace(" L", "") + " of " + Store.litres(mlGoal)));
            items.add(item("gym", gym, gymGoal, "Gym " + gym + " of " + gymGoal + " this week"));
            items.add(item("steps", steps, stGoal, "Steps " + num(steps) + " of " + num(stGoal)));
            int done = 0; for (JSONObject i : items) if (i.getBoolean("done")) done++;

            JSONArray on = set == null ? null : set.optJSONArray("on"), own = set == null ? null : set.optJSONArray("own");
            Set<String> use = new HashSet<>(ART);
            if (on != null) { use.clear(); for (int i = 0; i < on.length(); i++) use.add(on.optString(i)); }
            int hour = t.get(Calendar.HOUR_OF_DAY); boolean late = hour >= 22 || hour < 5;
            List<String> pick = new ArrayList<>();
            if (!late) for (JSONObject i : items) { // the gym rests once you have been today
                String k = i.getString("kind");
                if (use.contains(k) && !i.getBoolean("done") && !(k.equals("gym") && log.optBoolean("g"))) pick.add(k);
            }
            if (!late && use.contains("read") && (hour >= 17 || done == items.size())) pick.add("read");
            if (use.contains("rest") && (late || done == items.size())) pick.add("rest");
            for (int i = 0; own != null && i < own.length(); i++) if (new File(Store.photos(c), own.optString(i)).isFile()) pick.add(own.optString(i));
            if (pick.isEmpty()) for (String k : ART) if (use.contains(k)) pick.add(k);
            if (pick.isEmpty()) pick.add("rest");
            String k = pick.get((t.get(Calendar.DAY_OF_YEAR) * 24 + hour) % pick.size()); // a new one every hour
            out.put("items", new JSONArray(items)).put(ART.contains(k) ? "kind" : "photo", k);
            for (JSONObject i : items) if (i.getString("kind").equals(k)) return out.put("say", i.getString("say")).put("part", i.getInt("part"));
            if (k.equals("read")) return out.put("say", "Read a few pages").put("part", -1);
            return out.put("say", done + " of " + items.size() + " goals reached").put("part", done * 100 / items.size());
        } catch (JSONException e) { return out; }
    }

    static void refresh(Context c) {
        int[] ids = ids(c); if (ids.length == 0) return;
        AppWidgetManager m = AppWidgetManager.getInstance(c); JSONObject o = now(c);
        String kind = o.optString("kind"); boolean protein = kind.equals("protein");
        Bitmap art = kind.isEmpty() ? photo(new File(Store.photos(c), o.optString("photo"))) : poster(c, kind);
        if (art == null) { kind = "rest"; art = poster(c, kind); }
        for (int id : ids) {
            Bundle size = m.getAppWidgetOptions(id); boolean wide = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 250;
            RemoteViews v = new RemoteViews(c.getPackageName(), wide ? R.layout.poster_wide : R.layout.poster);
            boolean mine = kind.isEmpty();
            v.setInt(R.id.back, "setColorFilter", mine ? 0xFF2C3566 : BACK[ART.indexOf(kind)]);
            v.setViewVisibility(R.id.art, mine ? View.GONE : View.VISIBLE); v.setViewVisibility(R.id.photo, mine ? View.VISIBLE : View.GONE);
            v.setImageViewBitmap(mine ? R.id.photo : R.id.art, art);
            if (wide) {
                JSONArray all = o.optJSONArray("items");
                for (int i = 0; all != null && i < ROWS.length; i++) {
                    JSONObject x = all.optJSONObject(i);
                    v.setTextViewText(ROWS[i][0], x.optString("say")); v.setProgressBar(ROWS[i][1], 100, x.optInt("part"), false);
                }
            } else {
                int part = o.optInt("part", -1);
                v.setTextViewText(R.id.t0, o.optString("say")); v.setProgressBar(R.id.b0, 100, Math.max(0, part), false);
                v.setViewVisibility(R.id.b0, part < 0 ? View.GONE : View.VISIBLE);
                v.setViewPadding(R.id.art, 0, 0, 0, part < 0 ? 0 : Math.round(10 * c.getResources().getDisplayMetrics().density)); // the slip is taller with a bar
            }
            v.setContentDescription(R.id.root, o.optString("say"));
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 30, new Intent(c, MainActivity.class).putExtra("tab", protein ? "Food" : "Today"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            m.updateAppWidget(id, v);
        }
    }

    private static Bitmap poster(Context c, String kind) {
        try (InputStream i = c.getAssets().open("poster/" + kind + ".webp")) { return BitmapFactory.decodeStream(i); } catch (IOException e) { return null; }
    }

    /** The user's own picture, made small enough to hand to the home screen. */
    private static Bitmap photo(File f) {
        Bitmap b = BitmapFactory.decodeFile(f.getPath()); if (b == null) return null;
        float s = Math.min(1, 720f / Math.max(b.getWidth(), b.getHeight()));
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
    }
}
