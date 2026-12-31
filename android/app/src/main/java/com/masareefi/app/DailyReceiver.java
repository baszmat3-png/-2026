package com.masareefi.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Daily "did you receive your wage?" notification. Also re-arms the alarm after reboot or update. */
public class DailyReceiver extends BroadcastReceiver {
    static final String PREFS = "daily", TIME = "time", ALARM = "com.masareefi.app.DAILY", EXTRA_DAY = "daily_day";

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ALARM.equals(intent.getAction()) && !time(c).isEmpty()) show(c);
        if (REMIND.equals(intent.getAction())) showReminders(c);
        schedule(c);
        scheduleReminders(c);
    }

    static final String REMIND = "com.masareefi.app.REMIND", LIST = "reminders", AT = "remind_at";

    /** Arms one alarm for the nearest upcoming reminder in the stored list */
    static void scheduleReminders(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 4, new Intent(c, DailyReceiver.class).setAction(REMIND),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray list = new JSONArray(prefs.getString(LIST, "[]"));
            for (int i = 0; i < list.length(); i++) {
                long at = list.getJSONObject(i).getLong("at");
                if (at > now && at < next) next = at;
            }
        } catch (JSONException e) {
            next = Long.MAX_VALUE;
        }
        if (next == Long.MAX_VALUE) { am.cancel(pi); return; }
        prefs.edit().putLong(AT, next).apply();
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
    }

    private static void showReminders(Context c) {
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long due = prefs.getLong(AT, 0);
        try {
            JSONArray list = new JSONArray(prefs.getString(LIST, "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject r = list.getJSONObject(i);
                if (r.getLong("at") == due) notify(c, 100 + i, "تذكير بمعاملة", r.getString("text"));
            }
        } catch (JSONException ignored) {
        }
    }

    private static void notify(Context c, int id, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("remind", "التذكيرات", NotificationManager.IMPORTANCE_HIGH));
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        nm.notify(id, new Notification.Builder(c, "remind")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(c, 5, open, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    private static String time(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TIME, "");
    }

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, DailyReceiver.class).setAction(ALARM),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String[] hm = time(c).split(":");
        if (hm.length != 2) { am.cancel(pi); return; }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, Integer.parseInt(hm[0]));
        next.set(Calendar.MINUTE, Integer.parseInt(hm[1]));
        next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis() + 1000) next.add(Calendar.DAY_OF_MONTH, 1);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pi);
    }

    private static void show(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("daily", "اليومية", NotificationManager.IMPORTANCE_HIGH));
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Intent yes = new Intent(open).setAction("yes").putExtra(EXTRA_DAY, day);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        nm.notify(1, new Notification.Builder(c, "daily")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("مصاريفي")
                .setContentText("هل استلمت يوميتك؟")
                .setContentIntent(PendingIntent.getActivity(c, 2, open, flags))
                .addAction(new Notification.Action.Builder(null, "نعم", PendingIntent.getActivity(c, 3, yes, flags)).build())
                .setAutoCancel(true)
                .build());
    }
}
