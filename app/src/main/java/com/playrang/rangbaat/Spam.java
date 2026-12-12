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

  static final String[] KEYS = {ON, HIDDEN, TELE, INTL, ODD, REPEAT, CLOUD, UNKNOWN};

  static boolean defOf(String k) { return !UNKNOWN.equals(k); }

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences(P, Context.MODE_PRIVATE); }

  static boolean get(Context c, String k) { return prefs(c).getBoolean(k, defOf(k)); }

  static void set(Context c, String k, boolean v) { prefs(c).edit().putBoolean(k, v).apply(); }

  /** Normalises to a 10-digit Indian number, or "+<digits>" for foreign numbers, or plain digits for short codes. */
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
    final List<String> why = new ArrayList<>();
    String reasons() {
      StringBuilder b = new StringBuilder();
      for (String w : why) { if (b.length() > 0) b.append(" · "); b.append(w); }
      return b.toString();
    }
  }

  /** @param record true when this is a real incoming call (updates repeat-call memory). */
  static Verdict check(Context c, String raw, boolean hidden, boolean verifyFailed, boolean record) {
    Verdict v = new Verdict();
    if (!get(c, ON)) { v.why.add("सुरक्षा बंद है"); return v; }
    String n = norm(raw);
    if (hidden || n.isEmpty()) {
      if (get(c, HIDDEN)) { v.score = 100; v.block = true; v.why.add("छिपा/प्राइवेट नंबर (Hidden)"); }
      else v.why.add("छिपा नंबर — नियम बंद है");
      return v;
    }
    if (list(c, "allow").contains(n)) { v.why.add("आपकी अनुमति लिस्ट में (Allowed)"); return v; }
    if (list(c, "block").contains(n)) { v.score = 100; v.block = true; v.why.add("आपकी ब्लॉक लिस्ट में"); return v; }
    String contact = contactName(c, raw);
    if (contact != null) { v.why.add("आपके संपर्क में: " + contact); return v; }

    int repeats = record ? remember(c, n) : 0;
    // without contacts permission we can't tell friends from strangers, so never block "unknown" blindly
    if (get(c, UNKNOWN) && canReadContacts(c)) { v.score = 100; v.why.add("संपर्क में नहीं (Unknown)"); }
    if (get(c, TELE) && n.startsWith("140")) { v.score += 100; v.why.add("140 टेलीमार्केटिंग सीरीज़"); }
    if (get(c, INTL) && n.startsWith("+")) { v.score += 60; v.why.add("विदेशी नंबर (International)"); }
    if (get(c, ODD) && !n.startsWith("+") && n.length() != 10) { v.score += 40; v.why.add("अजीब लंबाई का नंबर (" + n.length() + " अंक)"); }
    if (verifyFailed) { v.score += 40; v.why.add("नेटवर्क ने नंबर सत्यापित नहीं किया (spoof?)"); }
    if (get(c, CLOUD) && prefs(c).getStringSet("cloudSet", new HashSet<String>()).contains(n)) { v.score += 60; v.why.add("Rang Baat यूज़र्स ने स्पैम रिपोर्ट किया"); }
    if (get(c, REPEAT) && repeats >= 3) { v.score += 20; v.why.add("15 मिनट में " + repeats + " बार कॉल"); }
    if (v.score > 100) v.score = 100;
    v.block = v.score >= LIMIT;
    if (v.why.isEmpty()) v.why.add("कोई खतरा नहीं मिला");
    return v;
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

  static void clearLog(Context c) { prefs(c).edit().putString("log", "[]").apply(); }

  private Spam() {}
}
