package com.masarif.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * In-app updates. Reads the latest GitHub release (its body carries "android=<version>" and the
 * Arabic change notes), tells the page or posts a notification when a newer version exists, and on
 * request downloads this edition's APK and hands it to Android's package installer. The installer
 * shows its own "Update this app?" confirmation; the new build is signed with the same key, so data stays.
 */
public class Updater {
    static final String API = "https://api.github.com/repos/eslamelfayoumy94-design/masarif/releases/latest";
    static final String CH = "updates";

    interface Sink { void send(String kind, String text); }

    static String installedVersion(Context ctx) {
        try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    /** -1, 0, 1 comparing dotted versions numerically (7.3.1 < 7.10). */
    static int cmp(String a, String b) {
        String[] x = a.trim().split("\\."), y = b.trim().split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (Exception e) { return 0; }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "masarif-app");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }

    /** {ok, cur, ver, notes, url, newer} for this edition, or {ok:false, err}. Runs on the calling thread. */
    static boolean isTest(Context ctx) { return ctx.getPackageName().endsWith(".test"); }

    /** The real app reads the latest release; the test app reads its branch's pre-release. */
    static String api(Context ctx) {
        if (!isTest(ctx)) return API;
        String ch = "";
        try { ch = ctx.getString(R.string.test_channel); } catch (Exception ignored) { }
        if (ch == null || ch.isEmpty()) ch = "test";
        return "https://api.github.com/repos/eslamelfayoumy94-design/masarif/releases/tags/" + ch;
    }

    static JSONObject check(Context ctx, boolean lite) {
        JSONObject r = new JSONObject();
        try {
            JSONObject rel = new JSONObject(get(api(ctx)));
            String body = rel.optString("body", ""), ver = "", notes = "";
            int at = body.indexOf("notes:");
            for (String line : body.split("\n")) {
                String l = line.trim();
                if (l.startsWith("android=")) ver = l.substring(8).trim();
            }
            if (at >= 0) notes = body.substring(at + 6).trim();
            String want = lite ? "masarif-lite.apk" : "masarif.apk", url = "";
            JSONArray as = rel.optJSONArray("assets");
            if (as != null) for (int i = 0; i < as.length(); i++) {
                JSONObject a = as.optJSONObject(i);
                if (a != null && want.equals(a.optString("name"))) url = a.optString("browser_download_url");
            }
            String cur = installedVersion(ctx);
            r.put("ok", true).put("cur", cur).put("ver", ver).put("notes", notes).put("url", url)
                    .put("newer", ver.length() > 0 && url.length() > 0 && cmp(ver, cur) > 0);
        } catch (Exception e) {
            try { r.put("ok", false).put("err", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
        }
        return r;
    }

    static boolean isLite(Context ctx) {
        try {
            String[] req = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
            if (req != null) for (String p : req) if ("android.permission.READ_SMS".equals(p)) return false;
        } catch (Exception ignored) { }
        return true;
    }

    /** Daily background check: one notification per new version, unless turned off in settings. */
    static void bgCheck(Context ctx, BroadcastReceiver.PendingResult done) {
        new Thread(() -> {
            try {
                SharedPreferences prefs = ctx.getSharedPreferences("masarif", Context.MODE_PRIVATE);
                if (!prefs.getBoolean("updNotify", true)) return;
                long last = prefs.getLong("updChecked", 0);
                if (System.currentTimeMillis() - last < 6 * 3600_000L) return;
                JSONObject r = check(ctx, isLite(ctx));
                if (!r.optBoolean("ok")) return;
                prefs.edit().putLong("updChecked", System.currentTimeMillis()).apply();
                String ver = r.optString("ver");
                if (!r.optBoolean("newer") || ver.equals(prefs.getString("updNotified", ""))) return;
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
                    nm.createNotificationChannel(new NotificationChannel(CH, "Updates · التحديثات", NotificationManager.IMPORTANCE_DEFAULT));
                Intent open = new Intent(ctx, MainActivity.class).putExtra("update", true)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
                PendingIntent pi = PendingIntent.getActivity(ctx, 7300, open, fl);
                android.app.Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                        ? new android.app.Notification.Builder(ctx, CH) : new android.app.Notification.Builder(ctx);
                String text = "نسخة " + ver + " جاهزة. افتح التطبيق ودوس «حدّث دلوقتي».";
                nb.setSmallIcon(R.drawable.ic_stat).setContentTitle(isTest(ctx) ? "مصاريفي تجريبي · في تحديث تجريبي" : "مصاريفي · في تحديث جديد").setContentText(text)
                        .setStyle(new android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true);
                nm.notify(7300, nb.build());
                prefs.edit().putString("updNotified", ver).apply();
            } catch (Exception ignored) {
            } finally { if (done != null) done.finish(); }
        }).start();
    }

    /** Downloads the APK (progress 0-100 to the page as "updprog") then opens the system installer. */
    static void install(Context ctx, String url, Sink page) {
        new Thread(() -> {
            File f = new File(ctx.getCacheDir(), "update.apk");
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "masarif-app");
                int code = c.getResponseCode();
                for (int hop = 0; hop < 5 && code >= 300 && code < 400; hop++) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    c = (HttpURLConnection) new URL(loc).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "masarif-app");
                    code = c.getResponseCode();
                }
                long len = c.getContentLengthLong(), got = 0;
                int lastPct = -1;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        int pct = len > 0 ? (int) (got * 100 / len) : -1;
                        if (pct != lastPct && pct >= 0) { lastPct = pct; page.send("updprog", String.valueOf(pct)); }
                    }
                } finally { c.disconnect(); }
                if (len > 0 && got != len) throw new Exception("incomplete");
                page.send("updprog", "100");

                PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(ctx.getPackageName());
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("app.apk", 0, f.length())) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    Intent done = new Intent(ctx, Status.class);
                    int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(ctx, id, done, fl).getIntentSender());
                }
                page.send("updready", "1");
            } catch (Exception e) {
                page.send("upderr", String.valueOf(e.getMessage()));
            }
        }).start();
    }

    /** Receives the installer's result; opens its confirmation screen when the user has to approve. */
    public static class Status extends BroadcastReceiver {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { ctx.startActivity(confirm); } catch (Exception ignored) { }
                }
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                MainActivity.page("upderr", st == PackageInstaller.STATUS_FAILURE_ABORTED ? "aborted" : String.valueOf(msg));
            }
        }
    }
}
