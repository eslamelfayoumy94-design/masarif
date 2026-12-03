package com.masarif.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catches each bank SMS as it arrives and shows a notification with quick choices
 * (a rule's category, the most used categories, or "not a transaction").
 * Choices are queued in SharedPreferences; the page applies them the next time it opens.
 * The full parsing and recording stay in the page.
 */
public class SmsWatch extends BroadcastReceiver {
    static final String CH = "bank_sms";
    static final String ACT = "com.masarif.app.DECIDE";

    private static final Pattern MONEY = Pattern.compile(
            "(?:EGP|LE|جم|جنيه|ج\\.م)\\s*([\\d,]+(?:\\.\\d+)?)|([\\d,]+(?:\\.\\d+)?)\\s*(?:EGP|LE|جم|جنيه|ج\\.م)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BAL = Pattern.compile("المتاح|رصيد|limit|balance|available", Pattern.CASE_INSENSITIVE);
    private static final Pattern BANKKW = Pattern.compile(
            "استلام|وارد|كاش|cash|خصم|charged|debited|purchase|شراء|سحب|withdraw|إضافة|اضافة|إيداع|ايداع|credited|received|deposit|تحويل|transfer|سداد|بطاق|card|حساب|account",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INC = Pattern.compile("إضافة|اضافة|إيداع|ايداع|credited|received|deposit|وارد|استلام", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXP = Pattern.compile("خصم|charged|debited|purchase|شراء|سحب|withdraw|paid|دفع|تم سداد", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRF = Pattern.compile("تحويل|transfer|\\bipn\\b|instapay|انستا ?باي|حوال[ةه]", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATM = Pattern.compile("atm|صراف|سحب نقدي|cash withdrawal", Pattern.CASE_INSENSITIVE);
    private static final String STOP = "(?=\\s*(?:,|\\.\\s|\\.$|\\bon\\b|\\bref|يوم|في |فى |بتاريخ|رقم|الساعة|بمبلغ|$))";
    private static final Pattern[] PARTY = {
            Pattern.compile("\\bat\\s+(.+?)(?:,|\\s+on\\s+\\d|\\.\\s)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("عند\\s*(.+?)\\s*(?:يوم|في |فى |بتاريخ|الساعة)"),
            Pattern.compile("(?:\\bto\\b|إلى|الى|لصالح|للمستفيد)\\s*:?\\s*([A-Za-z\\u0600-\\u06FF][A-Za-z\\u0600-\\u06FF .'&-]{1,40}?)" + STOP, Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:\\bfrom\\b|من)\\s+(?!بطاق|حساب|card|account|your)([A-Za-z\\u0600-\\u06FF][A-Za-z\\u0600-\\u06FF .'&-]{1,40}?)" + STOP, Pattern.CASE_INSENSITIVE)};

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null) return;
        // a long SMS arrives in several parts: join them per sender
        Map<String, StringBuilder> bodies = new LinkedHashMap<>();
        long when = System.currentTimeMillis();
        for (SmsMessage m : parts) {
            if (m == null) continue;
            String from = String.valueOf(m.getDisplayOriginatingAddress());
            bodies.computeIfAbsent(from, k -> new StringBuilder()).append(m.getMessageBody());
            when = m.getTimestampMillis();
        }
        for (Map.Entry<String, StringBuilder> e : bodies.entrySet()) handle(ctx, e.getValue().toString(), when, e.getKey());
        MainActivity.ping();
    }

    static String amount(String s) {
        Matcher m = MONEY.matcher(s);
        while (m.find()) {
            String before = s.substring(Math.max(0, m.start() - 22), m.start());
            if (BAL.matcher(before).find()) continue;
            return m.group(1) != null ? m.group(1) : m.group(2);
        }
        Matcher f = Pattern.compile("(USD|US\\$|EUR|SAR|AED|GBP|\\$|€)\\s*([\\d,]+(?:\\.\\d+)?)|([\\d,]+(?:\\.\\d+)?)\\s*(USD|EUR|SAR|AED|GBP)\\b", Pattern.CASE_INSENSITIVE).matcher(s);
        if (f.find()) return f.group(2) != null ? f.group(1) + " " + f.group(2) : f.group(4) + " " + f.group(3);
        return null;
    }

    static String party(String s) {
        for (Pattern p : PARTY) {
            Matcher m = p.matcher(s);
            if (m.find()) {
                String v = m.group(1).replaceAll("\\s+", " ").trim();
                if (v.matches("(?i)^(your|you|حسابك|بطاقتك|account|card)\\b.*") || v.matches("^\\d+$")) continue;
                return v.length() > 40 ? v.substring(0, 40) : v;
            }
        }
        return "";
    }

    static void handle(Context ctx, String raw, long when, String from) {
        String s = raw.replaceAll("\\s+", " ").trim();
        String amt = amount(s);
        if (amt == null || !BANKKW.matcher(s).find()) return;
        SharedPreferences prefs = ctx.getSharedPreferences("masarif", Context.MODE_PRIVATE);
        JSONObject cfg;
        try { cfg = new JSONObject(prefs.getString("rules", "{}")); } catch (Exception e) { cfg = new JSONObject(); }
        // senders the user chose to ignore
        JSONArray block = cfg.optJSONArray("block");
        for (int i = 0; block != null && from != null && i < block.length(); i++)
            if (from.equalsIgnoreCase(block.optString(i))) return;
        boolean ar = !"en".equals(cfg.optString("lang", "ar"));
        boolean exp = EXP.matcher(s).find(), inc = INC.matcher(s).find();
        boolean in = !exp && inc;
        String kind = ATM.matcher(s).find() && !in ? "atm" : TRF.matcher(s).find() ? "trf" : in ? "dep" : "purchase";
        JSONObject kinds = cfg.optJSONObject("kinds");
        String kindLabel = kinds != null ? kinds.optString(kind, "") : "";
        String who = party(s);
        // accounts mentioned by their number (as set on each account in the app)
        java.util.List<String> accNames = new java.util.ArrayList<>();
        JSONArray accs = cfg.optJSONArray("accs");
        Matcher dm = Pattern.compile("(\\d{3,})").matcher(s);
        while (accs != null && dm.find()) {
            String n = dm.group(1);
            for (int i = 0; i < accs.length(); i++) {
                JSONObject ac = accs.optJSONObject(i);
                JSONArray cs = ac == null ? null : ac.optJSONArray("c");
                for (int j = 0; cs != null && j < cs.length(); j++) {
                    String c = cs.optString(j, "");
                    if (c.length() >= 3 && n.endsWith(c) && !accNames.contains(ac.optString("n"))) accNames.add(ac.optString("n"));
                }
            }
        }
        // card/account numbers the user chose to ignore (no linked account in the message)
        JSONArray ign = cfg.optJSONArray("ign");
        if (accNames.isEmpty() && ign != null && ign.length() > 0) {
            Matcher im = Pattern.compile("(\\d{3,})").matcher(s);
            while (im.find()) {
                String n = im.group(1);
                for (int i = 0; i < ign.length(); i++) { String c = ign.optString(i, ""); if (c.length() >= 3 && n.endsWith(c)) return; }
            }
        }
        String accText = android.text.TextUtils.join(" → ", accNames);

        // a rule whose keyword appears in the message
        String lower = s.toLowerCase(Locale.ROOT);
        JSONObject hit = null;
        JSONArray rules = cfg.optJSONArray("rules");
        if (rules != null) {
            outer:
            for (int i = 0; i < rules.length(); i++) {
                JSONObject r = rules.optJSONObject(i);
                JSONArray kw = r == null ? null : r.optJSONArray("kw");
                if (kw == null) continue;
                for (int j = 0; j < kw.length(); j++) {
                    String k = kw.optString(j, "").toLowerCase(Locale.ROOT);
                    if (!k.isEmpty() && lower.contains(k)) { hit = r; break outer; }
                }
            }
        }

        String title = (in ? "⬇ " : "⬆ ") + amt + (amt.matches("^[\\d,.]+$") ? " EGP" : "") + (kindLabel.isEmpty() ? "" : " · " + kindLabel);
        String text = who.isEmpty() ? (s.length() > 90 ? s.substring(0, 90) + "…" : s) : who;
        if (hit != null) text = cfg.optString("auto", ar ? "اتصنّفت" : "Sorted") + ": " + hit.optString("label") + (who.isEmpty() ? "" : " · " + who);
        if (!accText.isEmpty()) text = text + " · " + accText;

        int nid = s.hashCode();
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, ar ? "رسائل البنك" : "Bank messages", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Intent open = new Intent(ctx, MainActivity.class).putExtra("review", hit == null).putExtra("smsb", s).putExtra("smsdt", when).putExtra("smsf", from == null ? "" : from).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, nid, open, flags);

        android.app.Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new android.app.Notification.Builder(ctx, CH) : new android.app.Notification.Builder(ctx);
        nb.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text + "\n" + s))
                .setContentIntent(openPi).setAutoCancel(true).setWhen(when).setShowWhen(true);

        int rc = 1;
        if (hit == null && !"atm".equals(kind)) {
            JSONArray top = cfg.optJSONArray("top");
            for (int i = 0; top != null && i < top.length() && i < 2; i++) {
                JSONObject o = top.optJSONObject(i);
                if (o == null) continue;
                String a = in ? o.optString("a").replace("cat:", "inc:") : o.optString("a");
                if (in) continue; // income has its own categories: sort it inside the app
                nb.addAction(0, o.optString("label"), decide(ctx, s, when, a, nid, nid * 10 + rc++));
            }
        }
        nb.addAction(0, cfg.optString("skip", ar ? "مش معاملة" : "Not a transaction"), decide(ctx, s, when, "skip", nid, nid * 10 + rc++));
        if (hit != null || in || "atm".equals(kind)) nb.addAction(0, cfg.optString("open", ar ? "افتح" : "Open"), openPi);
        nm.notify(nid, nb.build());
    }

    static PendingIntent decide(Context ctx, String body, long when, String act, int nid, int rc) {
        Intent i = new Intent(ctx, SmsWatch.Decide.class).setAction(ACT)
                .putExtra("b", body).putExtra("dt", when).putExtra("a", act).putExtra("nid", nid);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(ctx, rc, i, flags);
    }

    /** A button tapped on a notification: queue the choice for the page and dismiss the notification. */
    public static class Decide extends BroadcastReceiver {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            SharedPreferences prefs = ctx.getSharedPreferences("masarif", Context.MODE_PRIVATE);
            try {
                JSONArray q = new JSONArray(prefs.getString("decisions", "[]"));
                JSONObject o = new JSONObject();
                o.put("b", intent.getStringExtra("b"));
                o.put("dt", intent.getLongExtra("dt", 0));
                o.put("a", intent.getStringExtra("a"));
                q.put(o);
                prefs.edit().putString("decisions", q.toString()).apply();
            } catch (Exception ignored) { }
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(intent.getIntExtra("nid", 0));
            MainActivity.ping();
        }
    }
}
