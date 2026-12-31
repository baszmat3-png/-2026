package com.masareefi.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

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
        schedule(c);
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
