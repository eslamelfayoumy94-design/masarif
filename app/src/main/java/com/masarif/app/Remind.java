package com.masarif.app;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Due-date reminders. The page sends the list of upcoming reminders (date to notify, title, text);
 * a daily alarm around 9:00 (and the app opening, and the phone restarting) posts the ones that are due.
 */
public class Remind extends BroadcastReceiver {
    static final String CH = "reminders";
    static final String ACT = "com.masarif.app.REMIND";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) schedule(ctx);
        check(ctx);
        if (!"android.intent.action.MY_PACKAGE_REPLACED".equals(a)) Updater.bgCheck(ctx, goAsync());
    }

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(ctx, Remind.class).setAction(ACT);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 7001, i, flags);
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_MONTH, 1);
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }

    /** Posts every reminder whose day has come (up to 2 days late, e.g. after the phone was off), once each. */
    static void check(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences("masarif", Context.MODE_PRIVATE);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String today = f.format(new Date());
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, -2);
        String early = f.format(c.getTime());
        try {
            JSONArray list = new JSONArray(prefs.getString("reminders", "[]"));
            JSONArray done = new JSONArray(prefs.getString("reminded", "[]"));
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < done.length(); i++) seen.add(done.optString(i));
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
                nm.createNotificationChannel(new NotificationChannel(CH, "Reminders · التنبيهات", NotificationManager.IMPORTANCE_HIGH));
            }
            boolean changed = false;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o == null) continue;
                String at = o.optString("at"), id = o.optString("id");
                if (at.compareTo(today) > 0 || at.compareTo(early) < 0 || seen.contains(id)) continue;
                Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                PendingIntent pi = PendingIntent.getActivity(ctx, id.hashCode(), open, flags);
                android.app.Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                        ? new android.app.Notification.Builder(ctx, CH) : new android.app.Notification.Builder(ctx);
                nb.setSmallIcon(R.drawable.ic_stat).setContentTitle(o.optString("title")).setContentText(o.optString("text"))
                        .setStyle(new android.app.Notification.BigTextStyle().bigText(o.optString("text")))
                        .setContentIntent(pi).setAutoCancel(true);
                nm.notify(id.hashCode(), nb.build());
                done.put(id);
                changed = true;
            }
            if (changed) {
                while (done.length() > 400) done.remove(0);
                prefs.edit().putString("reminded", done.toString()).apply();
            }
        } catch (Exception ignored) { }
    }
}
