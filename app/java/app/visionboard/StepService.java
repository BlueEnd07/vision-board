package app.visionboard;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.*;
import android.os.*;
import java.util.*;
import org.json.JSONObject;

/** Counts steps with the phone's own step sensor. Android only delivers it in the background to a visible service. */
public class StepService extends Service implements SensorEventListener {
    static final String CHANNEL = "steps";
    private static final int NOTE = 60; // away from the alarm numbers
    private long shownAt;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("steps", MODE_PRIVATE); }
    static Sensor sensor(Context c) { return c.getSystemService(SensorManager.class).getDefaultSensor(Sensor.TYPE_STEP_COUNTER); }
    static boolean isOn(Context c) { return prefs(c).getBoolean("on", false) && permitted(c); }
    static boolean permitted(Context c) {
        return Build.VERSION.SDK_INT < 29 || c.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") == PackageManager.PERMISSION_GRANTED;
    }

    static void turnOn(Context c) { prefs(c).edit().putBoolean("on", true).remove("last").apply(); start(c); }
    static void turnOff(Context c) { prefs(c).edit().putBoolean("on", false).remove("last").apply(); c.stopService(new Intent(c, StepService.class)); }

    static void start(Context c) {
        if (!isOn(c) || sensor(c) == null) return;
        try { c.startForegroundService(new Intent(c, StepService.class)); }
        catch (RuntimeException e) { /* not allowed right now; it starts again when the app opens */ }
    }

    /** {phone: {day: steps}, health: {day: steps}} */
    static String counts(Context c) {
        try { return new JSONObject().put("phone", days(prefs(c).getAll())).put("health", days(Health.all(c))).toString(); }
        catch (org.json.JSONException e) { return "{}"; }
    }

    private static JSONObject days(Map<String, ?> from) {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : from.entrySet())
            if (e.getKey().startsWith("20") && e.getValue() instanceof Integer)
                try { o.put(e.getKey(), e.getValue()); } catch (org.json.JSONException x) { /* skip */ }
        return o;
    }

    static int today(Context c, JSONObject board) {
        String d = Store.day(Calendar.getInstance());
        return Math.max(Health.on(c, d), prefs(c).getInt(d, 0) + Store.log(board, d).optInt("s"));
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        ReminderReceiver.channels(this);
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE, note(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
            else startForeground(NOTE, note());
        } catch (RuntimeException e) { stopSelf(); return START_NOT_STICKY; }
        SensorManager m = getSystemService(SensorManager.class);
        m.unregisterListener(this);
        m.registerListener(this, sensor(this), SensorManager.SENSOR_DELAY_NORMAL, 5_000_000);
        return START_STICKY;
    }

    @Override public void onSensorChanged(SensorEvent e) { count(this, (int) e.values[0]); if (SystemClock.elapsedRealtime() - shownAt > 15000) refresh(); }

    /** The sensor reports steps since the phone started, so each reading adds the difference to today. */
    static void count(Context c, int total) {
        SharedPreferences p = prefs(c);
        int last = p.getInt("last", -1), add = last < 0 ? 0 : total >= last ? total - last : total;
        String d = Store.day(Calendar.getInstance());
        p.edit().putInt("last", total).putInt(d, p.getInt(d, 0) + add).apply();
    }

    private void refresh() { shownAt = SystemClock.elapsedRealtime(); getSystemService(NotificationManager.class).notify(NOTE, note()); }

    private Notification note() {
        PendingIntent open = PendingIntent.getActivity(this, NOTE, new Intent(this, MainActivity.class).putExtra("tab", "Today"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_pin).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentTitle(String.format(Locale.ENGLISH, "%,d steps today", today(this, Store.board(this)))).setContentIntent(open).build();
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}
    @Override public void onDestroy() { getSystemService(SensorManager.class).unregisterListener(this); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
