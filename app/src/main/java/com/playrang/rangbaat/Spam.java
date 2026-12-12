package com.playrang.rangbaat;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Call protection rules (no crowd database — only these local rules + optional reports from Rang Baat users).
 * Every rule adds to a score; a call is blocked when the score reaches {@link #LIMIT}.
 */
final class Spam {
  static final int LIMIT = 60;
  private static final String P = "protect";

  // setting keys
  static final String ON = "on";                 // master switch
  static final String UNKNOWN = "unknown";       // block everyone not in contacts
  static final String HIDDEN = "hidden";         // private / hidden numbers
  static final String INTL = "intl";             // international (non +91)
  static final String TELE = "tele";             // 140xxxxxxx telemarketing series
  static final String ODD = "odd";               // abnormal length
  static final String REPEAT = "repeat";         // same unknown number calling again and again
  static final String CLOUD = "cloud";           // reported by 3+ Rang Baat users
  static final String DAILY = "daily";           // v1.4: unknown number may call at most DAILY_MAX times a day

  static final int DAILY_MAX = 6;
  static final String[] KEYS = {ON, HIDDEN, TELE, INTL, CLOUD, ODD, REPEAT, DAILY, UNKNOWN};

  /** Government / emergency / helpline short codes — always allowed, incoming and outgoing (override every rule). */
  static final Set<String> GOV = new HashSet<>(java.util.Arrays.asList(
      "100", "101", "102", "103", "104", "108", "112", "1091", "1090", "1098", "1930", "1915", "1912", "1906", "1916",
      "139", "1363", "14567", "155260", "181", "1950", "1947", "1070", "1078", "1033", "1073", "1077", "1800", "1860",
      "15100", "14404", "1064", "1031", "1913", "1967", "14416", "155300", "1922", "1800"));

  static boolean defOf(String k) { return !UNKNOWN.equals(k); }

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences(P, Context.MODE_PRIVATE); }

  static boolean get(Context c, String k) { return prefs(c).getBoolean(k, defOf(k)); }

  static void set(Context c, String k, boolean v) { prefs(c).edit().putBoolean(k, v).apply(); }

  /**
   * Normalises: strips spaces/dashes etc.; "+91"/"0091" + 10 digits, "91" + 10 digits and "0" + 10 digits become the
   * plain 10-digit Indian number. Other numbers dialled with "+"/"00" stay as "+<digits>" (foreign). Short codes stay as-is.
   */
  static String norm(String raw) {
    if (raw == null) return "";
    String s = raw.trim();
    boolean plus = s.startsWith("+");
    StringBuilder d = new StringBuilder();
    for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= '0' && ch <= '9') d.append(ch); }
    String n = d.toString();
    if (!plus && n.startsWith("00") && n.length() > 5) { plus = true; n = n.substring(2); }
    if (plus) {
      if (n.startsWith("91") && n.length() == 12) return n.substring(2);
      return n.isEmpty() ? "" : "+" + n;
    }
    if (n.length() == 12 && n.startsWith("91")) return n.substring(2);
    if (n.length() == 11 && n.startsWith("0")) return n.substring(1);
    return n;
  }

  /** Digits in a normalised number (without the "+"). */
  static int digits(String normed) { return normed.startsWith("+") ? normed.length() - 1 : normed.length(); }

  /** Indian toll-free / shared-cost (1800/1860 series). */
  static boolean tollFree(String n) {
    return !n.startsWith("+") && (n.startsWith("1800") || n.startsWith("1860")) && n.length() >= 8;
  }

  /**
   * Government / toll-free number? Always allowed in both directions.
   * Recognises 1800/1860 toll-free, the {@link #GOV} helplines (also written with +91 / 0 in front) and, for outgoing
   * calls, any 3–6 digit service code starting with 1.
   */
  static boolean gov(String raw, boolean outgoing) {
    if (raw == null) return false;
    String s = raw.trim();
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= '0' && ch <= '9') b.append(ch); }
    String d = b.toString();
    if (d.isEmpty()) return false;
    List<String> v = new ArrayList<>();
    v.add(d);
    if (d.startsWith("0091")) v.add(d.substring(4));
    if (d.startsWith("91") && (s.startsWith("+") || d.length() > 10 || d.length() <= 8)) v.add(d.substring(2));
    if (d.startsWith("0")) v.add(d.substring(1));
    for (String x : v) {
      if (x.isEmpty()) continue;
      if ((x.startsWith("1800") || x.startsWith("1860")) && x.length() >= 8) return true;
      if (GOV.contains(x)) return true;
      if (outgoing && x.length() >= 3 && x.length() <= 6 && x.startsWith("1") && x.equals(d)) return true;
    }
    return false;
  }

  static boolean emergency(String raw) { return gov(raw, true); }

  /** Foreign (non +91) or longer than 10 digits after normalising. */
  static boolean foreignOrLong(String normed) {
    if (normed.isEmpty() || tollFree(normed)) return false;
    return normed.startsWith("+") || digits(normed) > 10;
  }

  /**
   * Outgoing rule (v1.4): calls to foreign / longer-than-10-digit numbers are not placed.
   * Follows the "विदेशी नंबर रोकें" switch; emergency and short numbers are never blocked.
   */
  static boolean outgoingBlocked(Context c, String raw) {
    if (raw == null || raw.trim().isEmpty() || gov(raw, true)) return false;
    if (!get(c, INTL)) return false;
    return foreignOrLong(norm(raw));
  }

  static final String OUT_MSG = "विदेशी / 10 अंक से लंबे नंबर पर फ़ोन कॉल की अनुमति नहीं है। वीडियो कॉल के लिए चैट टैब इस्तेमाल करें।";

  // ---------- lists ----------
  static Set<String> list(Context c, String name) { return new HashSet<>(prefs(c).getStringSet(name, new HashSet<String>())); }

  static void addTo(Context c, String name, String number) {
    String n = norm(number);
    if (n.isEmpty()) return;
    Set<String> s = list(c, name); s.add(n);
    // a number can't be both blocked and allowed
    Set<String> other = list(c, "block".equals(name) ? "allow" : "block"); other.remove(n);
    prefs(c).edit().putStringSet(name, s).putStringSet("block".equals(name) ? "allow" : "block", other).apply();
  }

  static void removeFrom(Context c, String name, String number) {
    Set<String> s = list(c, name); s.remove(norm(number)); s.remove(number);
    prefs(c).edit().putStringSet(name, s).apply();
  }

  static void setCloud(Context c, Set<String> numbers) { prefs(c).edit().putStringSet("cloudSet", numbers).putLong("cloudAt", System.currentTimeMillis()).apply(); }

  // ---------- contacts ----------
  static boolean canReadContacts(Context c) {
    return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
  }

  /** Contact name for a number, or null. */
  static String contactName(Context c, String raw) {
    if (raw == null || raw.trim().isEmpty() || !canReadContacts(c)) return null;
    String[] tries = {raw, norm(raw)};
    for (String t : tries) {
      if (t == null || t.isEmpty()) continue;
      Cursor q = null;
      try {
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(t));
        q = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
        if (q != null && q.moveToFirst()) return q.getString(0);
      } catch (Exception ignored) {
      } finally { if (q != null) q.close(); }
    }
    return null;
  }

  // ---------- the check ----------
  static final class Verdict {
    boolean block;
    int score;
    String tag = "";          // short badge for the rule that mattered most
    int tagPts = -1;
    int today;                // calls from this number today (unknown numbers only)
    void add(int pts, String why, String badge) {
      score += pts; this.why.add(why);
      if (pts > tagPts) { tagPts = pts; tag = badge; }
    }
    final List<String> why = new ArrayList<>();
    String reasons() {
      StringBuilder b = new StringBuilder();
      for (String w : why) { if (b.length() > 0) b.append(" · "); b.append(w); }
      return b.toString();
    }
  }

  /** @param record true when this is a real incoming call (updates repeat-call memory and the daily counter). */
  static Verdict check(Context c, String raw, boolean hidden, boolean verifyFailed, boolean record) {
    Verdict v = new Verdict();
    if (!get(c, ON)) { v.why.add("सुरक्षा बंद है"); return v; }
    String n = norm(raw);
    if (hidden || n.isEmpty()) {
      if (get(c, HIDDEN)) { v.add(60, "छिपा/प्राइवेट नंबर (Hidden)", "छिपा नंबर"); v.block = true; }
      else v.why.add("छिपा नंबर — नियम बंद है");
      return v;
    }
    // government / toll-free numbers always ring — they override every rule, even your block list
    if (gov(raw, false)) { v.why.add("सरकारी / टोल-फ़्री नंबर — हमेशा चलेगा"); return v; }
    // contacts and the allow list are never blocked by any rule (only your own block list can stop a contact)
    if (list(c, "allow").contains(n)) { v.why.add("आपकी अनुमति लिस्ट में (Allowed)"); return v; }
    if (list(c, "block").contains(n)) { v.add(100, "आपकी ब्लॉक लिस्ट में", "ब्लॉक लिस्ट"); v.block = true; return v; }
    String contact = contactName(c, raw);
    if (contact != null) { v.why.add("आपके संपर्क में: " + contact); return v; }

    boolean contactsKnown = canReadContacts(c);
    int repeats = record ? remember(c, n) : 0;
    v.today = daily(c, n, record);
    // without contacts permission we can't tell friends from strangers, so never block "unknown" blindly
    if (get(c, UNKNOWN) && contactsKnown) v.add(100, "संपर्क में नहीं (सख़्त मोड)", "सिर्फ़ संपर्क");
    if (get(c, DAILY) && contactsKnown && v.today > DAILY_MAX) v.add(100, "दैनिक सीमा पार (" + DAILY_MAX + "/" + DAILY_MAX + ")", "दैनिक सीमा पार");
    if (get(c, TELE) && n.startsWith("140")) v.add(60, "140 टेलीमार्केटिंग सीरीज़", "140 टेलीमार्केटिंग");
    if (get(c, INTL) && foreignOrLong(n)) v.add(60, n.startsWith("+") ? "विदेशी नंबर (International)" : "10 अंक से लंबा नंबर (" + digits(n) + " अंक)", "विदेशी नंबर");
    if (get(c, CLOUD) && prefs(c).getStringSet("cloudSet", new HashSet<String>()).contains(n)) v.add(50, "Rang Baat यूज़र्स ने स्पैम रिपोर्ट किया (3+)", "स्पैम रिपोर्ट");
    int len = digits(n);
    boolean shortCode = !n.startsWith("+") && len <= 5;
    if (get(c, ODD) && !shortCode && !tollFree(n) && len != 10 && !n.startsWith("+")) v.add(30, "अजीब लंबाई का नंबर (" + len + " अंक)", "अजीब लंबाई");
    if (get(c, REPEAT) && repeats >= 3) v.add(35, "15 मिनट में " + repeats + " बार कॉल", "बार-बार कॉल");
    if (verifyFailed) v.add(40, "नेटवर्क ने नंबर सत्यापित नहीं किया (spoof?)", "नकली नंबर?");
    if (v.score > 100) v.score = 100;
    v.block = v.score >= LIMIT;
    if (v.why.isEmpty()) v.why.add("कोई खतरा नहीं मिला");
    return v;
  }

  /** Today's local date (device time zone, e.g. Asia/Kolkata) — the daily counter resets when this changes. */
  static String day() {
    return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
  }

  /**
   * Daily attempt counter for unknown numbers, kept in prefs as {"d":"yyyy-MM-dd","c":{number:count}}.
   * With {@code record} the current attempt is counted first; returns today's count for this number.
   */
  static synchronized int daily(Context c, String n, boolean record) {
    try {
      JSONObject o = new JSONObject(prefs(c).getString("dailyCount", "{}"));
      String today = day();
      if (!today.equals(o.optString("d"))) { o = new JSONObject(); o.put("d", today); o.put("c", new JSONObject()); }
      JSONObject counts = o.optJSONObject("c");
      if (counts == null) { counts = new JSONObject(); o.put("c", counts); }
      int k = counts.optInt(n, 0);
      if (record) {
        k++;
        counts.put(n, k);
        prefs(c).edit().putString("dailyCount", o.toString()).apply();
      }
      return k;
    } catch (Exception e) { return 0; }
  }

  /** Counts calls from this number in the last 15 minutes (including this one). */
  private static int remember(Context c, String n) {
    try {
      JSONObject o = new JSONObject(prefs(c).getString("recent", "{}"));
      long now = System.currentTimeMillis(), win = 15 * 60 * 1000L;
      JSONArray old = o.optJSONArray(n), keep = new JSONArray();
      if (old != null) for (int i = 0; i < old.length(); i++) if (now - old.getLong(i) < win) keep.put(old.getLong(i));
      keep.put(now);
      o.put(n, keep);
      // forget numbers not seen recently
      JSONArray names = o.names();
      if (names != null) for (int i = 0; i < names.length(); i++) {
        JSONArray a = o.optJSONArray(names.getString(i));
        if (a == null || a.length() == 0 || now - a.getLong(a.length() - 1) > win) o.remove(names.getString(i));
      }
      prefs(c).edit().putString("recent", o.toString()).apply();
      return keep.length();
    } catch (Exception e) { return 1; }
  }

  // ---------- blocked-calls log ----------
  static void log(Context c, String raw, Verdict v) {
    try {
      JSONArray a = new JSONArray(prefs(c).getString("log", "[]"));
      JSONObject e = new JSONObject();
      e.put("t", System.currentTimeMillis());
      e.put("n", raw == null || raw.isEmpty() ? "छिपा नंबर" : raw);
      e.put("why", v.reasons());
      e.put("s", v.score);
      e.put("tag", v.tag == null ? "" : v.tag);
      JSONArray out = new JSONArray();
      out.put(e);
      for (int i = 0; i < a.length() && out.length() < 200; i++) out.put(a.get(i));
      prefs(c).edit().putString("log", out.toString()).putInt("count", prefs(c).getInt("count", 0) + 1).apply();
    } catch (Exception ignored) { }
  }

  static JSONArray logItems(Context c) {
    try { return new JSONArray(prefs(c).getString("log", "[]")); } catch (Exception e) { return new JSONArray(); }
  }

  static void removeLog(Context c, long t) {
    JSONArray a = logItems(c), out = new JSONArray();
    for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && o.optLong("t") != t) out.put(o); }
    prefs(c).edit().putString("log", out.toString()).apply();
  }

  /** Removes every log entry of this number (blocked list is shown one row per number). */
  static void removeLogNumber(Context c, String number) {
    String key = logKey(number);
    JSONArray a = logItems(c), out = new JSONArray();
    for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !logKey(o.optString("n")).equals(key)) out.put(o); }
    prefs(c).edit().putString("log", out.toString()).apply();
  }

  static String logKey(String n) {
    if (n == null || n.isEmpty() || n.startsWith("छिपा")) return "hidden";
    String k = norm(n);
    return k.isEmpty() ? n : k;
  }

  static void clearLog(Context c) { prefs(c).edit().putString("log", "[]").apply(); }

  private Spam() {}
}
