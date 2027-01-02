package app.visionboard;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.Build;
import android.text.TextUtils;
import java.util.*;
import org.json.*;

/** Schedules and shows the alarms. */
public class ReminderReceiver extends BroadcastReceiver {
    static final String FIRE = "app.visionboard.FIRE", DRINK = "app.visionboard.DRINK", CHANNEL = "goals", RING = "ring";
    static final String[] KINDS = {"goals", "water", "gym", "steps", "journal", "cycle", "protein"};

    @Override public void onReceive(Context c, Intent i) {
        if (DRINK.equals(i.getAction())) {
            Store.drink(c); BoardWidget.refresh(c); c.getSystemService(NotificationManager.class).cancel(id("water")); return;
        }
        if (FIRE.equals(i.getAction())) {
            String kind = i.getStringExtra("kind");
            if ("steps".equals(kind) && Health.isOn(c)) { // fetch the newest count first, but never wait long for it
                PendingResult wait = goAsync(); boolean[] shown = {false};
                Runnable once = () -> { if (!shown[0]) { shown[0] = true; show(c, kind, false); wait.finish(); } };
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(once, 5000);
                Health.sync(c, once);
            } else show(c, kind, false);
            BoardWidget.refresh(c);
        } else StepService.start(c);
        schedule(c);
    }

    private static int id(String kind) { return Arrays.asList(KINDS).indexOf(kind) + 1; }

    private static JSONObject setting(JSONObject board, String kind) {
        if (kind.equals("goals")) return board.optJSONObject("rem");
        JSONObject a = board.optJSONObject("alarms"), s = a == null ? null : a.optJSONObject(kind);
        if (s == null || !s.optBoolean("on")) return null;
        if (kind.equals("cycle")) { // the predicted date is kept with the cycle itself
            JSONObject cycle = board.optJSONObject("cycle");
            try { s.put("next", cycle == null ? "" : cycle.optString("next")); } catch (JSONException e) { return null; }
        }
        return s;
    }

    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        JSONObject board = Store.board(c);
        am.cancel(PendingIntent.getBroadcast(c, 1, new Intent(c, ReminderReceiver.class).setAction(FIRE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        for (String kind : KINDS) {
            PendingIntent pi = PendingIntent.getBroadcast(c, 10 + id(kind), new Intent(c, ReminderReceiver.class).setAction(FIRE).putExtra("kind", kind),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            long at = next(kind, setting(board, kind), Calendar.getInstance());
            if (at == 0) am.cancel(pi);
            else if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    private static int minutes(String time, int fallback) {
        try { String[] t = time.split(":"); return Integer.parseInt(t[0]) * 60 + Integer.parseInt(t[1]); }
        catch (RuntimeException e) { return fallback; }
    }

    /** Next time to alert, or 0 when this alarm is off. */
    static long next(String kind, JSONObject s, Calendar now) {
        if (s == null) return 0;
        String freq = kind.equals("goals") ? s.optString("freq", "off") : "";
        if (freq.equals("off")) return 0;
        if (kind.equals("cycle")) { // the page works out the date; this only rings a few days before it
            try {
                int m = minutes(s.optString("time"), 540);
                long at = java.time.LocalDate.parse(s.optString("next")).minusDays(s.optInt("before", 2)).atTime(m / 60, m % 60)
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
                return at > now.getTimeInMillis() ? at : 0;
            } catch (java.time.DateTimeException e) { return 0; }
        }
        List<Integer> times = new ArrayList<>();
        if (kind.equals("water")) {
            int from = minutes(s.optString("from"), 540), to = minutes(s.optString("to"), 1260), every = Math.max(1, s.optInt("every", 2)) * 60;
            for (int m = from; m <= to; m += every) times.add(m);
            if (times.isEmpty()) times.add(from);
        } else times.add(minutes(s.optString("time"), 540));
        JSONArray days = kind.equals("gym") ? s.optJSONArray("days") : null;
        Calendar t = (Calendar) now.clone();
        for (int i = 0; i < 40; i++, t.add(Calendar.DATE, 1)) {
            int w = t.get(Calendar.DAY_OF_WEEK);
            if (freq.equals("weekly") && w != s.optInt("day", 1)) continue;
            if (freq.equals("monthly") && t.get(Calendar.DAY_OF_MONTH) != 1) continue;
            if (days != null && !has(days, w)) continue;
            for (int m : times) {
                Calendar at = (Calendar) t.clone();
                at.set(Calendar.HOUR_OF_DAY, m / 60); at.set(Calendar.MINUTE, m % 60); at.set(Calendar.SECOND, 0); at.set(Calendar.MILLISECOND, 0);
                if (at.after(now)) return at.getTimeInMillis();
            }
        }
        return 0;
    }

    private static boolean has(JSONArray a, int v) { for (int i = 0; i < a.length(); i++) if (a.optInt(i) == v) return true; return false; }

    static void channels(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT));
        NotificationChannel ring = new NotificationChannel(RING, "Loud alarms", NotificationManager.IMPORTANCE_HIGH);
        ring.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ring.enableVibration(true); ring.setVibrationPattern(new long[]{0, 500, 300, 500, 300, 500});
        m.createNotificationChannel(ring);
        m.createNotificationChannel(new NotificationChannel(StepService.CHANNEL, "Step counter", NotificationManager.IMPORTANCE_MIN));
    }

    /** Shows one alert. Unless it is a test, water, steps and journal stay quiet once they are done for the day. */
    static void show(Context c, String kind, boolean test) {
        if (kind == null || id(kind) == 0) return;
        channels(c);
        JSONObject board = Store.board(c), s = setting(board, kind);
        if (s == null && !test) return;
        Calendar now = Calendar.getInstance();
        String today = Store.day(now), title, text;
        JSONObject log = Store.log(board, today);
        int water = Store.ml(log) + Store.pendingWater(c, today);
        switch (kind) {
            case "water": {
                int goal = Store.ml(board.optJSONObject("targets")); if (goal == 0) goal = 2000;
                if (water >= goal && !test) return;
                title = "Time to drink some water"; text = Store.litres(water) + " of " + Store.litres(goal) + " so far today."; break;
            }
            case "gym": {
                if (log.optBoolean("g") && !test) return;
                int n = 0; Calendar d = (Calendar) now.clone();
                while (true) {
                    if (Store.log(board, Store.day(d)).optBoolean("g")) n++;
                    if (d.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) break;
                    d.add(Calendar.DATE, -1);
                }
                title = "Time for the gym"; text = n + " of " + Store.target(board, "g", 3) + " visits this week."; break;
            }
            case "steps": {
                int n = StepService.today(c, board), goal = Store.target(board, "s", 8000);
                if (n >= goal && !test) return;
                if (Health.isOn(c) && !Health.fresh(c)) { title = "How are your steps today?"; text = "Open the app to get the newest count."; break; }
                title = String.format(Locale.ENGLISH, "%,d steps so far", n);
                text = n >= goal ? "You reached your goal today." : String.format(Locale.ENGLISH, "%,d more to reach %,d.", goal - n, goal); break;
            }
            case "protein": {
                int n = Store.protein(log), goal = Store.target(board, "pr", 60);
                if (n >= goal && !test) return;
                title = n + " of " + goal + " g of protein so far"; text = n >= goal ? "You reached your goal today." : goal - n + " g more to reach your goal."; break;
            }
            case "cycle": {
                String d = s == null ? "" : s.optString("next");
                long left = d.isEmpty() ? -1 : java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(d));
                title = left < 0 ? "Your period reminder" : left == 0 ? "Your period may start today" : left == 1 ? "Your period may start tomorrow" : "Your period may start in " + left + " days";
                text = "An estimate from the dates you logged."; break;
            }
            case "journal":
                if (!log.optString("j").isEmpty() && !test) return;
                title = "How was today?"; text = "Write a line in your journal."; break;
            default: {
                List<String> f = Store.focus(c); title = f.get(0); text = TextUtils.join("\n", f.subList(1, f.size()));
            }
        }
        boolean loud = s != null && s.optBoolean("ring");
        PendingIntent open = PendingIntent.getActivity(c, id(kind), new Intent(c, MainActivity.class).putExtra("tab", kind.equals("goals") ? "Board" : kind.equals("cycle") ? "Cycle" : kind.equals("protein") ? "Food" : "Today"),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, loud ? RING : CHANNEL)
            .setSmallIcon(R.drawable.ic_pin).setColor(0xFF1F6F7A).setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true);
        if (kind.equals("cycle")) b.setVisibility(Notification.VISIBILITY_SECRET); // never on the lock screen
        if (loud) b.setCategory(Notification.CATEGORY_ALARM);
        if (kind.equals("water")) b.addAction(new Notification.Action.Builder(null, "I drank 250 ml",
            PendingIntent.getBroadcast(c, 20, new Intent(c, ReminderReceiver.class).setAction(DRINK), PendingIntent.FLAG_IMMUTABLE)).build());
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.cancel(id(kind)); m.notify(id(kind), b.build());
    }
}
