package com.masarif.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

import org.json.JSONObject;

/** Home screen widget: available to spend, the next due payment, and a "+" that opens a new entry. */
public class Widget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        refresh(ctx);
    }

    static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, Widget.class));
        if (ids == null || ids.length == 0) return;
        JSONObject o;
        try { o = new JSONObject(ctx.getSharedPreferences("masarif", Context.MODE_PRIVATE).getString("widget", "{}")); }
        catch (Exception e) { o = new JSONObject(); }
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.w_t1, o.optString("t1", "مصاريفي"));
        v.setTextViewText(R.id.w_v1, o.optString("v1", "—"));
        v.setTextViewText(R.id.w_v2, o.optString("t2", "").isEmpty() ? "" : o.optString("t2") + ": " + o.optString("v2"));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 8001, open, flags));
        Intent add = new Intent(ctx, MainActivity.class).putExtra("add", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.w_add, PendingIntent.getActivity(ctx, 8002, add, flags));
        mgr.updateAppWidget(ids, v);
    }
}
