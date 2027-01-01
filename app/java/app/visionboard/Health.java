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
    static boolean isOn(Context c) { return prefs(c).getBoolean("on", false) && allowed(c); }
    static void set(Context c, boolean on) { prefs(c).edit().putBoolean("on", on).apply(); }
    static int on(Context c, String day) { return prefs(c).getInt(day, 0); }
    static Map<String, ?> all(Context c) { return prefs(c).getAll(); }
    static String source(Context c) { return prefs(c).getString("source", ""); }
    static boolean fresh(Context c) { return System.currentTimeMillis() - prefs(c).getLong("at", 0) < 20 * 60_000L; }

    static String[] permissions(Context c) {
        try { c.getPackageManager().getPermissionInfo(BACKGROUND, 0); return new String[]{READ, BACKGROUND}; }
        catch (PackageManager.NameNotFoundException e) { return new String[]{READ}; }
    }

    /** Copies the last 30 days of step totals, then runs done on some thread. Health Connect already removes double counting. */
    static void sync(Context c, Runnable done) {
        if (!isOn(c)) { done.run(); return; }
        LocalDate today = LocalDate.now(), from = today.minusDays(29);
        try {
            LocalTimeRangeFilter range = new LocalTimeRangeFilter.Builder().setStartTime(from.atStartOfDay()).setEndTime(today.plusDays(1).atStartOfDay()).build();
            AggregateRecordsRequest<Long> ask = new AggregateRecordsRequest.Builder<Long>(range).addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
            c.getSystemService(HealthConnectManager.class).aggregateGroupByPeriod(ask, Period.ofDays(1), c.getMainExecutor(),
                new OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<Long>>, HealthConnectException>() {
                    @Override public void onResult(List<AggregateRecordsGroupedByPeriodResponse<Long>> list) {
                        SharedPreferences.Editor e = prefs(c).edit();
                        for (int i = 0; i < 30; i++) e.remove(from.plusDays(i).toString());
                        for (AggregateRecordsGroupedByPeriodResponse<Long> r : list) {
                            Long n = r.get(StepsRecord.STEPS_COUNT_TOTAL);
                            if (n == null || n <= 0) continue;
                            e.putInt(r.getStartTime().toLocalDate().toString(), (int) Math.min(n, 300000));
                        }
                        e.putLong("at", System.currentTimeMillis()).apply();
                        findSource(c, ask, done);
                    }
                    @Override public void onError(HealthConnectException x) { android.util.Log.w("VisionBoard", "steps not read", x); done.run(); }
                });
        } catch (RuntimeException x) { android.util.Log.w("VisionBoard", "steps not read", x); done.run(); }
    }

    /** Which app the steps came from, to show under the number. */
    private static void findSource(Context c, AggregateRecordsRequest<Long> ask, Runnable done) {
        c.getSystemService(HealthConnectManager.class).aggregate(ask, c.getMainExecutor(), new OutcomeReceiver<AggregateRecordsResponse<Long>, HealthConnectException>() {
            @Override public void onResult(AggregateRecordsResponse<Long> r) {
                String source = "";
                for (DataOrigin o : r.getDataOrigins(StepsRecord.STEPS_COUNT_TOTAL)) source = name(String.valueOf(o.getPackageName()), source);
                prefs(c).edit().putString("source", source).apply(); done.run();
            }
            @Override public void onError(HealthConnectException x) { done.run(); }
        });
    }

    private static String name(String pkg, String before) {
        if ("com.sec.android.app.shealth".equals(pkg)) return "Samsung Health";
        if (!before.isEmpty() && !before.equals("Health Connect")) return before;
        return "com.google.android.apps.fitness".equals(pkg) ? "Google Fit" : "com.fitbit.FitbitMobile".equals(pkg) ? "Fitbit" : "Health Connect";
    }
    private Health() {}
}
