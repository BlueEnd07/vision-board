package app.visionboard;

import android.annotation.TargetApi;
import android.content.*;
import android.content.pm.PackageManager;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import android.os.*;
import java.time.*;
import java.util.*;

/** Reads daily steps that Samsung Health (or Google Fit, a watch app...) shares through Android's Health Connect. Android 14+. */
@TargetApi(34)
final class Health {
    static final String READ = "android.permission.health.READ_STEPS", BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("health", Context.MODE_PRIVATE); }
    static boolean supported(Context c) {
        return Build.VERSION.SDK_INT >= 34 && c.getSystemService(HealthConnectManager.class) != null;
    }
    static boolean allowed(Context c) { return supported(c) && c.checkSelfPermission(READ) == PackageManager.PERMISSION_GRANTED; }
    /** Steps allowed from Health Connect's own screen count as connected too, unless the person switched it off here. */
    static boolean isOn(Context c) { return prefs(c).getBoolean("on", true) && allowed(c); }
    static void set(Context c, boolean on) { prefs(c).edit().putBoolean("on", on).apply(); }
    static int on(Context c, String day) { return prefs(c).getInt(day, 0); }
    static Map<String, ?> all(Context c) { return prefs(c).getAll(); }
    static String source(Context c) { return prefs(c).getString("source", ""); }
    static boolean fresh(Context c) { return System.currentTimeMillis() - prefs(c).getLong("at", 0) < 20 * 60_000L; }

    static String[] permissions(Context c) {
        try { c.getPackageManager().getPermissionInfo(BACKGROUND, 0); return new String[]{READ, BACKGROUND}; }
        catch (PackageManager.NameNotFoundException e) { return new String[]{READ}; }
    }

    /** What went wrong last time, or "". */
    static String problem(Context c) { return prefs(c).getString("problem", ""); }
    static long checked(Context c) { return prefs(c).getLong("at", 0); }
    /** {app name: steps today}, as shared with this app. */
    static String seen(Context c) { return prefs(c).getString("seen", "{}"); }

    private static boolean running;

    /** Copies recent step totals, then runs done on the main thread. Call from the main thread. */
    static void sync(Context c, Runnable done) {
        if (!isOn(c)) { done.run(); return; }
        if (running) return; // the read under way reports to the same page
        running = true;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String problem = "";
            for (int attempt = 0; attempt < 3; attempt++) {
                try { read(c); problem = ""; break; }
                catch (Exception x) {
                    android.util.Log.w("VisionBoard", "steps not read", x);
                    Throwable t = x.getCause() == null ? x : x.getCause();
                    problem = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                    SystemClock.sleep(1200); // Android can refuse for a moment while the app is still opening
                }
            }
            prefs(c).edit().putString("problem", problem).apply();
            main.post(() -> { running = false; done.run(); });
        }).start();
    }

    /** A HealthConnect call, waited for on this background thread. */
    private static final class Wait<T> extends java.util.concurrent.CompletableFuture<T> implements OutcomeReceiver<T, HealthConnectException> {
        @Override public void onResult(T r) { complete(r); }
        @Override public void onError(HealthConnectException x) { completeExceptionally(x); }
        T result() throws Exception { return get(20, java.util.concurrent.TimeUnit.SECONDS); }
    }

    /**
     * Health Connect's own daily total leaves out apps that are missing from its "Data sources and priority" list, and can
     * prefer a source that saw fewer steps. So the single records are read as well, and the fullest app of each day wins.
     * Different apps are never added together here, because they saw the same walk.
     */
    private static void read(Context c) throws Exception {
        HealthConnectManager hc = c.getSystemService(HealthConnectManager.class);
        java.util.concurrent.Executor now = Runnable::run;
        ZoneId zone = ZoneId.systemDefault(); LocalDate today = LocalDate.now(zone), from = today.minusDays(29);
        Map<String, Integer> best = new HashMap<>(); Exception first = null; int worked = 0;

        try {
            LocalTimeRangeFilter range = new LocalTimeRangeFilter.Builder().setStartTime(from.atStartOfDay()).setEndTime(today.plusDays(1).atStartOfDay()).build();
            Wait<List<AggregateRecordsGroupedByPeriodResponse<Long>>> w = new Wait<>();
            hc.aggregateGroupByPeriod(new AggregateRecordsRequest.Builder<Long>(range).addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build(), Period.ofDays(1), now, w);
            for (AggregateRecordsGroupedByPeriodResponse<Long> r : w.result()) {
                Long n = r.get(StepsRecord.STEPS_COUNT_TOTAL);
                if (n != null && n > 0) best.merge(r.getStartTime().toLocalDate().toString(), (int) Math.min(n, 300000), Math::max);
            }
            worked++;
        } catch (Exception x) { first = x; }

        Map<String, Integer> apps = new HashMap<>(); // steps today by app
        try {
            // A month of single records can be long, so after the first time only the last two days are read again.
            SharedPreferences p = prefs(c); long old = System.currentTimeMillis() - p.getLong("full", 0);
            boolean full = old < 0 || old > 6 * 3600_000L; LocalDate since = full ? from : today.minusDays(1);
            Map<String, List<StepsRecord>> byApp = new HashMap<>(); long page = -1;
            do {
                ReadRecordsRequestUsingFilters.Builder<StepsRecord> b = new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                    .setTimeRangeFilter(new TimeInstantRangeFilter.Builder().setStartTime(since.atStartOfDay(zone).toInstant()).setEndTime(today.plusDays(1).atStartOfDay(zone).toInstant()).build())
                    .setPageSize(5000);
                if (page != -1) b.setPageToken(page);
                Wait<ReadRecordsResponse<StepsRecord>> w = new Wait<>();
                hc.readRecords(b.build(), now, w);
                ReadRecordsResponse<StepsRecord> r = w.result();
                for (StepsRecord s : r.getRecords()) byApp.computeIfAbsent(String.valueOf(s.getMetadata().getDataOrigin().getPackageName()), k -> new ArrayList<>()).add(s);
                page = r.getNextPageToken();
            } while (page != -1);

            Map<String, Integer> raw = new HashMap<>();
            for (Map.Entry<String, List<StepsRecord>> e : byApp.entrySet())
                for (Map.Entry<String, Double> d : days(e.getValue(), zone).entrySet()) {
                    int n = (int) Math.min(Math.round(d.getValue()), 300000);
                    raw.merge(d.getKey(), n, Math::max);
                    if (d.getKey().equals(today.toString())) apps.merge(name(e.getKey()), n, Math::max);
                }
            SharedPreferences.Editor e = p.edit();
            for (LocalDate d = since; !d.isAfter(today); d = d.plusDays(1)) e.putInt("raw" + d, raw.getOrDefault(d.toString(), 0));
            if (full) e.putLong("full", System.currentTimeMillis());
            e.apply();
            worked++;
        } catch (Exception x) { if (first == null) first = x; }

        if (worked == 0) throw first;
        SharedPreferences p = prefs(c); SharedPreferences.Editor e = p.edit();
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            int n = Math.max(best.getOrDefault(d.toString(), 0), p.getInt("raw" + d, 0));
            if (n > 0) e.putInt(d.toString(), n); else e.remove(d.toString());
        }
        String source = ""; int most = 0;
        for (Map.Entry<String, Integer> a : apps.entrySet()) if (a.getValue() > most) { most = a.getValue(); source = a.getKey(); }
        e.putString("source", source).putString("seen", new org.json.JSONObject(apps).toString()).putLong("at", System.currentTimeMillis()).apply();
    }

    /** One app's steps per day. Where its records overlap in time, the overlap counts once. */
    private static Map<String, Double> days(List<StepsRecord> list, ZoneId zone) {
        list.sort(Comparator.comparing(StepsRecord::getStartTime).thenComparing(StepsRecord::getEndTime, Comparator.reverseOrder()).thenComparing(StepsRecord::getCount, Comparator.reverseOrder()));
        Map<String, Double> out = new HashMap<>(); Instant until = Instant.MIN;
        for (StepsRecord s : list) {
            Instant a = s.getStartTime(), b = s.getEndTime(); double share = 1;
            if (a.isBefore(until)) share = b.isAfter(until) ? (double) Duration.between(until, b).toMillis() / Math.max(1, Duration.between(a, b).toMillis()) : 0;
            if (b.isAfter(until)) until = b;
            out.merge(a.atZone(zone).toLocalDate().toString(), s.getCount() * share, Double::sum);
        }
        return out;
    }

    private static String name(String pkg) {
        switch (pkg) {
            case "com.sec.android.app.shealth": return "Samsung Health";
            case "com.google.android.apps.fitness": return "Google Fit";
            case "com.fitbit.FitbitMobile": return "Fitbit";
            case "android": return "This phone";
            default: return "Another app";
        }
    }
    private Health() {}
}
