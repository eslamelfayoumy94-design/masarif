package com.masarif.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.provider.Telephony;
import android.speech.RecognizerIntent;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Wraps the offline copy of the app (assets/index.html) in a WebView.
 * Adds what the WebView can't do alone: voice input (Google speech recognition),
 * saving files, and backup/restore to a file the user picks in Google Drive.
 */
public class MainActivity extends Activity {
    private static final int PICK_FILE = 1, VOICE = 2, CREATE_BACKUP = 3, OPEN_BACKUP = 4, CREATE_ARCH = 5, OPEN_ARCH = 6, REQ_SMS = 10, AUTH = 21;
    private boolean wantAdd = false, wantReview = false;
    private String wantSms = null;
    private WebView printView;
    private boolean pageReady = false;
    private static java.lang.ref.WeakReference<MainActivity> live;

    /** Lets the SMS receiver tell an open app to pick up new messages and notification choices now. */
    static void ping() {
        MainActivity a = live == null ? null : live.get();
        if (a != null && a.pageReady) a.runOnUiThread(() -> a.web.evaluateJavascript("window.onAndroidResume&&window.onAndroidResume()", null));
    }
    /** Lets the update installer report back to an open page. */
    static void page(String kind, String text) {
        MainActivity a = live == null ? null : live.get();
        if (a != null && a.pageReady) a.toPage(kind, text);
    }
    private boolean wantUpd = false;
    private String wantRem = null;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingBackup;
    private String pendingArch;
    private Uri lastOpened;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("masarif", MODE_PRIVATE);
        live = new java.lang.ref.WeakReference<>(this);
        wantAdd = getIntent() != null && getIntent().getBooleanExtra("add", false);
        wantReview = getIntent() != null && getIntent().getBooleanExtra("review", false);
        wantSms = smsOf(getIntent());
        wantUpd = getIntent() != null && getIntent().getBooleanExtra("update", false);
        wantRem = getIntent() != null ? getIntent().getStringExtra("rem") : null;
        Remind.schedule(this);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSaveFormData(false);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                view.evaluateJavascript("window.onAndroidResume&&window.onAndroidResume()", null);
                if (wantAdd) { wantAdd = false; view.postDelayed(() -> toPage("add", "1"), 900); }
                if (wantSms != null) { final String m = wantSms; wantSms = null; wantReview = false; view.postDelayed(() -> toPage("opensms", m), 1200); }
                if (wantReview) { wantReview = false; view.postDelayed(() -> toPage("review", "1"), 1200); }
                if (wantUpd) { wantUpd = false; view.postDelayed(() -> toPage("openupd", "1"), 1500); }
                if (wantRem != null) { final String r = wantRem; wantRem = null; view.postDelayed(() -> toPage("openrem", r), 1300); }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "اختار ملف"), PICK_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        if (state != null) web.restoreState(state);
        else web.loadUrl("file:///android_asset/index.html");
    }

    /** The widget's "+" while the app is already open. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("add", false)) {
            if (pageReady) web.postDelayed(() -> toPage("add", "1"), 300); else wantAdd = true;
        }
        if (intent != null && intent.getBooleanExtra("update", false)) {
            if (pageReady) web.postDelayed(() -> toPage("openupd", "1"), 300); else wantUpd = true;
        }
        final String rem = intent != null ? intent.getStringExtra("rem") : null;
        if (rem != null) {
            if (pageReady) web.postDelayed(() -> toPage("openrem", rem), 300); else wantRem = rem;
        }
        String m = smsOf(intent);
        if (m != null) {
            if (pageReady) web.postDelayed(() -> toPage("opensms", m), 800); else wantSms = m;
        } else if (intent != null && intent.getBooleanExtra("review", false)) {
            if (pageReady) web.postDelayed(() -> toPage("review", "1"), 800); else wantReview = true;
        }
    }

    /** The bank message a notification was opened from, as JSON for the page. */
    private static String smsOf(Intent i) {
        if (i == null || i.getStringExtra("smsb") == null) return null;
        try {
            return new JSONObject().put("b", i.getStringExtra("smsb")).put("dt", i.getLongExtra("smsdt", 0)).put("f", i.getStringExtra("smsf")).toString();
        } catch (Exception e) { return null; }
    }

    /** Each time the app comes back to the front, the page may read new bank messages. */
    @Override
    protected void onResume() {
        super.onResume();
        if (pageReady && web != null) web.evaluateJavascript("window.onAndroidResume&&window.onAndroidResume()", null);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_SMS) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            toPage("smsperm", ok ? "1" : "0");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    /** Calls window.onAndroid(kind, text) in the page. */
    private void toPage(String kind, String text) {
        final String js = "window.onAndroid&&window.onAndroid(" + JSONObject.quote(kind) + ","
                + (text == null ? "null" : JSONObject.quote(text)) + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    private void writeTo(Uri uri, String data) throws Exception {
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        OutputStream os;
        try { os = getContentResolver().openOutputStream(uri, "wt"); }
        catch (Exception e) { os = getContentResolver().openOutputStream(uri, "w"); }
        if (os == null) throw new Exception("no stream");
        try { os.write(bytes); os.flush(); } finally { os.close(); }
    }

    private String readFrom(Uri uri) throws Exception {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) throw new Exception("no stream");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String nameOf(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "masarif-backup.json";
    }

    private String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
    }

    /** Makes the chosen Drive file the auto-backup target. */
    private void adopt(Uri uri) {
        int f = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        getContentResolver().takePersistableUriPermission(uri, f);
        prefs.edit().putString("target", uri.toString()).putString("name", nameOf(uri)).remove("err").apply();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        Uri uri = (resultCode == RESULT_OK && data != null) ? data.getData() : null;

        if (requestCode == PICK_FILE) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(uri == null ? null : new Uri[]{uri});
                fileCallback = null;
            }
            return;
        }
        if (requestCode == AUTH) {
            toPage("auth", resultCode == RESULT_OK ? "1" : "0");
            return;
        }
        if (requestCode == VOICE) {
            String text = null;
            if (data != null) {
                ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty()) text = r.get(0);
            }
            if (text != null) toPage("voice", text);
            return;
        }
        if (requestCode == CREATE_BACKUP) {
            String d = pendingBackup;
            pendingBackup = null;
            if (uri == null || d == null) return;
            new Thread(() -> {
                try {
                    writeTo(uri, d);
                    adopt(uri);
                    prefs.edit().putString("last", now()).apply();
                    toPage("saved", null);
                } catch (Exception e) {
                    toPage("err", e.getMessage());
                }
            }).start();
            return;
        }
        if (requestCode == CREATE_ARCH || requestCode == OPEN_ARCH) {
            String d = pendingArch;
            pendingArch = null;
            if (uri == null) return;
            final boolean create = requestCode == CREATE_ARCH;
            new Thread(() -> {
                try {
                    if (create) writeTo(uri, d == null ? "" : d);
                    int f = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    try { getContentResolver().takePersistableUriPermission(uri, f); } catch (Exception ignored) { }
                    prefs.edit().putString("arch", uri.toString()).putString("archName", nameOf(uri)).remove("archErr").apply();
                    if (create) toPage("archlinked", nameOf(uri));
                    else toPage("archread", readFrom(uri));
                } catch (Exception e) {
                    toPage("archerr", e.getMessage());
                }
            }).start();
            return;
        }
        if (requestCode == OPEN_BACKUP) {
            if (uri == null) return;
            lastOpened = uri;
            new Thread(() -> {
                try { toPage("restore", readFrom(uri)); }
                catch (Exception e) { toPage("err", e.getMessage()); }
            }).start();
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    /** Back closes an open sheet, then an open section of More, then returns to Home; from Home it leaves the app. */
    @Override
    public void onBackPressed() {
        web.evaluateJavascript(
            "(function(){try{if(window.mmBack&&window.mmBack())return '1'}catch(e){}var s=document.getElementById('sheet');if(s&&s.classList.contains('open')){s.classList.remove('open');return '1'}return '0'})()",
            value -> { if (!"\"1\"".equals(value)) finish(); });
    }

    class Bridge {
        /** Saves backups and monthly exports to the phone's Downloads folder. */
        @JavascriptInterface
        public void saveFile(String name, String data) {
            try {
                byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
                String mime = name.endsWith(".csv") ? "text/csv" : "application/json";
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) { os.write(bytes); }
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    dir.mkdirs();
                    try (FileOutputStream os = new FileOutputStream(new File(dir, name))) { os.write(bytes); }
                }
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Downloads/" + name, Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Error: " + msg, Toast.LENGTH_LONG).show());
            }
        }

        /** Opens Google's speech recognition; the text comes back through onAndroid('voice', text). */
        @JavascriptInterface
        public void voice(String lang) {
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
                i.putExtra(RecognizerIntent.EXTRA_PROMPT, lang.startsWith("ar") ? "قول المصروف" : "Say the expense");
                try { startActivityForResult(i, VOICE); }
                catch (ActivityNotFoundException e) { toPage("voice", null); }
            });
        }

        /** Lets the user pick where to save the backup (Google Drive); that file then becomes the auto-backup target. */
        @JavascriptInterface
        public void driveBackup(String name, String data) {
            pendingBackup = data;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, name);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(i, CREATE_BACKUP); }
                catch (Exception e) { toPage("err", e.getMessage()); }
            });
        }

        /** Year archive: pick where to save the archive file (Google Drive); it is then kept up to date. */
        @JavascriptInterface
        public void archLink(String name, String data) {
            pendingArch = data;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, name);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(i, CREATE_ARCH); }
                catch (Exception e) { toPage("archerr", e.getMessage()); }
            });
        }

        /** Year archive: pick an existing archive file (from Google Drive); it becomes the linked file. */
        @JavascriptInterface
        public void archOpen() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(i, OPEN_ARCH); }
                catch (Exception e) { toPage("archerr", e.getMessage()); }
            });
        }

        @JavascriptInterface
        public void archWrite(String data) {
            String t = prefs.getString("arch", null);
            if (t == null) return;
            new Thread(() -> {
                try { writeTo(Uri.parse(t), data); prefs.edit().remove("archErr").apply(); }
                catch (Exception e) { prefs.edit().putString("archErr", String.valueOf(e.getMessage())).apply(); toPage("archerr", e.getMessage()); }
            }).start();
        }

        /** Reads a gold price page from goldbullioneg.com only; the text comes back as onAndroid("goldpage"). */
        @JavascriptInterface
        public void fetchGold(String url) {
            new Thread(() -> {
                java.net.HttpURLConnection c = null;
                try {
                    java.net.URL u = new java.net.URL(url);
                    if (!"https".equals(u.getProtocol()) || !"goldbullioneg.com".equals(u.getHost())) { toPage("goldpageerr", "host"); return; }
                    c = (java.net.HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Masarif");
                    if (c.getResponseCode() != 200) { toPage("goldpageerr", "http " + c.getResponseCode()); return; }
                    InputStream in = c.getInputStream();
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n; int tot = 0;
                    while ((n = in.read(buf)) > 0 && tot < 3_000_000) { bo.write(buf, 0, n); tot += n; }
                    in.close();
                    toPage("goldpage", new String(bo.toByteArray(), StandardCharsets.UTF_8));
                } catch (Exception e) { toPage("goldpageerr", String.valueOf(e.getMessage())); }
                finally { if (c != null) c.disconnect(); }
            }).start();
        }

        @JavascriptInterface
        public void archRead() {
            String t = prefs.getString("arch", null);
            if (t == null) { toPage("archerr", "none"); return; }
            new Thread(() -> {
                try { toPage("archread", readFrom(Uri.parse(t))); }
                catch (Exception e) { toPage("archerr", e.getMessage()); }
            }).start();
        }

        @JavascriptInterface
        public String archInfo() {
            try {
                JSONObject o = new JSONObject();
                if (prefs.getString("arch", null) != null) o.put("name", prefs.getString("archName", ""));
                o.put("err", prefs.getString("archErr", ""));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        /** Lets the user pick a backup file (from Google Drive) to restore. */
        @JavascriptInterface
        public void driveRestore() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(i, OPEN_BACKUP); }
                catch (Exception e) { toPage("err", e.getMessage()); }
            });
        }

        /** Called by the page after a restore was accepted: keep backing up to the same file. */
        @JavascriptInterface
        public void adoptOpened() {
            Uri u = lastOpened;
            lastOpened = null;
            if (u == null) return;
            try { adopt(u); prefs.edit().putString("last", now()).apply(); }
            catch (Exception e) { prefs.edit().putString("err", "read-only").apply(); }
        }

        /** Silent backup after each change, to the chosen file. */
        @JavascriptInterface
        public void autoBackup(String data) {
            String t = prefs.getString("target", null);
            if (t == null) return;
            new Thread(() -> {
                try {
                    writeTo(Uri.parse(t), data);
                    prefs.edit().putString("last", now()).remove("err").apply();
                } catch (Exception e) {
                    prefs.edit().putString("err", String.valueOf(e.getMessage())).apply();
                }
            }).start();
        }

        /** True in the separate test app built from a branch. */
        @JavascriptInterface
        public boolean isTest() { return Updater.isTest(MainActivity.this); }

        @JavascriptInterface
        public String appVersion() { return Updater.installedVersion(MainActivity.this); }

        /** Asks GitHub for the latest release; answer goes to onAndroid('upd', json). */
        @JavascriptInterface
        public void updCheck() {
            new Thread(() -> {
                JSONObject r = Updater.check(MainActivity.this, !smsSupported());
                if (r.optBoolean("ok")) prefs.edit().putLong("updChecked", System.currentTimeMillis()).apply();
                toPage("upd", r.toString());
            }).start();
        }

        @JavascriptInterface
        public boolean updCanInstall() {
            return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
        }

        /** Opens the one-time "Install unknown apps" switch for this app. */
        @JavascriptInterface
        public void updPermit() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                } catch (Exception e) { openSettings(); }
            });
        }

        @JavascriptInterface
        public void updInstall(String url) {
            if (url == null || !url.startsWith("https://github.com/eslamelfayoumy94-design/masarif/releases/")) { toPage("upderr", "url"); return; }
            Updater.install(MainActivity.this, url, MainActivity.this::toPage);
        }

        @JavascriptInterface
        public void setUpdNotify(boolean on) { prefs.edit().putBoolean("updNotify", on).apply(); }

        /** False in the lite build, which declares no SMS permission. */
        @JavascriptInterface
        public boolean smsSupported() {
            try {
                String[] req = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
                if (req != null) for (String r : req) if (Manifest.permission.READ_SMS.equals(r)) return true;
            } catch (Exception ignored) { }
            return false;
        }

        @JavascriptInterface
        public boolean smsGranted() {
            return checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void smsAsk() {
            runOnUiThread(() -> {
                if (smsGranted()) toPage("smsperm", "1");
                else {
                    java.util.List<String> ask = new java.util.ArrayList<>();
                    ask.add(Manifest.permission.READ_SMS);
                    ask.add(Manifest.permission.RECEIVE_SMS);
                    if (Build.VERSION.SDK_INT >= 33) ask.add("android.permission.POST_NOTIFICATIONS");
                    requestPermissions(ask.toArray(new String[0]), REQ_SMS);
                }
            });
        }

        /** Opens this app's page in system settings (for "Allow restricted settings" and the SMS permission). */
        @JavascriptInterface
        public void openSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) { }
            });
        }

        /** Reads inbox messages newer than sinceMs (newest first, at most max); result goes to onAndroid('sms', json). Messages never leave the phone. */
        @JavascriptInterface
        public void readSms(String sinceMs, int max) {
            if (!smsGranted()) { toPage("smsperm", "0"); return; }
            new Thread(() -> {
                JSONArray arr = new JSONArray();
                long since = 0;
                try { since = Long.parseLong(sinceMs); } catch (Exception ignored) { }
                try (Cursor c = getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI,
                        new String[]{Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE},
                        Telephony.Sms.DATE + " > ?", new String[]{String.valueOf(since)},
                        Telephony.Sms.DATE + " DESC")) {
                    int n = 0;
                    while (c != null && c.moveToNext() && n < Math.max(1, max)) {
                        JSONObject o = new JSONObject();
                        o.put("from", c.getString(0));
                        o.put("body", c.getString(1));
                        o.put("date", c.getLong(2));
                        arr.put(o);
                        n++;
                    }
                } catch (Exception e) {
                    toPage("err", e.getMessage());
                    return;
                }
                toPage("sms", arr.toString());
            }).start();
        }

        /** Rules, top categories and labels the SMS receiver uses for its notifications. */
        @JavascriptInterface
        public void setRules(String json) {
            prefs.edit().putString("rules", json).apply();
        }

        /** The daily "did you log today?" reminder from the page: {on, h, m, title, text, logged}. */
        @JavascriptInterface
        public void setDaily(String json) {
            prefs.edit().putString("daily", json).apply();
            Remind.scheduleDaily(MainActivity.this);
        }

        /** The weekly summary notification from the page: {on, dow, h, m, title, text}. */
        @JavascriptInterface
        public void setWeekly(String json) {
            prefs.edit().putString("weekly", json).apply();
            Remind.sched(MainActivity.this, "weekly", 7003, Remind.WEEKLY);
        }

        /** Upcoming due-date reminders from the page: [{id, at:'yyyy-MM-dd', title, text}]. */
        @JavascriptInterface
        public void setReminders(String json) {
            prefs.edit().putString("reminders", json).apply();
            if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("notifAsked", false)
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                prefs.edit().putBoolean("notifAsked", true).apply();
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 11));
            }
            Remind.schedule(MainActivity.this);
            Remind.check(MainActivity.this);
        }

        /** Monthly report: renders the HTML off-screen and opens Android's print screen, where "Save as PDF" keeps it as a file. */
        @JavascriptInterface
        public void printHtml(String html, String name) {
            runOnUiThread(() -> {
                WebView pv = new WebView(MainActivity.this);
                printView = pv;
                pv.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        android.print.PrintManager pm = (android.print.PrintManager) getSystemService(PRINT_SERVICE);
                        if (pm != null) pm.print(name, view.createPrintDocumentAdapter(name),
                                new android.print.PrintAttributes.Builder().setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build());
                    }
                });
                pv.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null);
            });
        }

        /** An immediate notification (budget alerts). */
        @JavascriptInterface
        public void notifyNow(String id, String title, String text) {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(Remind.CH) == null)
                nm.createNotificationChannel(new android.app.NotificationChannel(Remind.CH, "Reminders · التنبيهات", android.app.NotificationManager.IMPORTANCE_HIGH));
            int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(MainActivity.this, id.hashCode(),
                    new Intent(MainActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), flags);
            android.app.Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(MainActivity.this, Remind.CH) : new android.app.Notification.Builder(MainActivity.this);
            nb.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true);
            nm.notify(id.hashCode(), nb.build());
        }

        /** Numbers shown by the home screen widget. */
        @JavascriptInterface
        public void setWidget(String json) {
            prefs.edit().putString("widget", json).apply();
            Widget.refresh(MainActivity.this);
        }

        /** The phone's own lock screen (fingerprint / PIN / pattern) to unlock the app. */
        @JavascriptInterface
        public void deviceAuth(String title) {
            runOnUiThread(() -> {
                android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                Intent i = (km != null && km.isDeviceSecure()) ? km.createConfirmDeviceCredentialIntent(title, "") : null;
                if (i == null) { toPage("auth", "0"); return; }
                try { startActivityForResult(i, AUTH); } catch (Exception e) { toPage("auth", "0"); }
            });
        }

        /** Reads the Google Drive backup file chosen for auto backup (to spot a newer copy from another phone). */
        @JavascriptInterface
        public void readBackup() {
            String t = prefs.getString("target", null);
            if (t == null) return;
            new Thread(() -> {
                try { toPage("drive", readFrom(Uri.parse(t))); } catch (Exception ignored) { }
            }).start();
        }

        /** Choices made on notification buttons since the last call; cleared once read. */
        @JavascriptInterface
        public String takeDecisions() {
            String q = prefs.getString("decisions", "[]");
            prefs.edit().putString("decisions", "[]").apply();
            return q;
        }

        @JavascriptInterface
        public void stopAuto() {
            prefs.edit().remove("target").remove("name").remove("last").remove("err").apply();
        }

        @JavascriptInterface
        public String backupInfo() {
            try {
                JSONObject o = new JSONObject();
                if (prefs.getString("target", null) != null) o.put("name", prefs.getString("name", ""));
                o.put("last", prefs.getString("last", ""));
                o.put("err", prefs.getString("err", ""));
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }
    }
}
