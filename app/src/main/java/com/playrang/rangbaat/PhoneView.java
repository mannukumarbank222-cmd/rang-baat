package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** "📞 फ़ोन" section: keypad, recent calls, contacts. Normal SIM calls. */
class PhoneView extends LinearLayout {
  private final Activity a;
  private final Handler h = new Handler(Looper.getMainLooper());
  private int sub = 0;
  private TextView[] subTabs;
  private View keypad, listPane;
  private TextView display, banner, empty, clearAll;
  private LinearLayout suggest;
  private EditText search;
  private ListView list;
  private final Adapter adapter = new Adapter();
  private String q = "";

  /** row = {number, name, type, date, duration, spamNote} */
  private final List<String[]> recents = new ArrayList<>();      // grouped: one row per number
  private final List<String[]> recentsAll = new ArrayList<>();   // every call (for the per-number history)
  /** row = {number, name} */
  private final List<String[]> contacts = new ArrayList<>();
  private final List<String[]> shown = new ArrayList<>();
  private boolean loaded;

  PhoneView(Activity a) {
    super(a);
    this.a = a;
    setOrientation(VERTICAL);
    build();
  }

  private int dp(float v) { return Ui.dp(a, v); }

  private void build() {
    banner = Ui.text(a, "📲 Rang Baat को अपना डिफ़ॉल्ट फ़ोन ऐप बनाएँ — तब कॉल इसी ऐप में आएँगी/लगेंगी (उठाएँ, काटें, स्पीकर, म्यूट)।  यहाँ दबाएँ ›", 13, Color.WHITE);
    banner.setBackgroundColor(Color.parseColor("#AD1457"));
    banner.setPadding(dp(14), dp(10), dp(14), dp(10));
    banner.setOnClickListener(v -> Phone.requestDialer(a));
    addView(banner);

    LinearLayout bar = new LinearLayout(a);
    bar.setBackgroundColor(Color.parseColor("#EDE7F6"));
    String[] names = {"⌨️ कीपैड", "🕘 हाल की कॉल", "👤 संपर्क"};
    subTabs = new TextView[3];
    for (int i = 0; i < 3; i++) {
      final int k = i;
      TextView t = Ui.text(a, names[i], 14, Ui.PURPLE);
      t.setGravity(Gravity.CENTER);
      t.setMinHeight(dp(44));
      t.setOnClickListener(v -> select(k));
      subTabs[i] = t;
      bar.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }
    addView(bar);

    FrameLayout body = new FrameLayout(a);
    keypad = buildKeypad();
    body.addView(keypad);
    listPane = buildList();
    body.addView(listPane);
    addView(body, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    select(0);
  }

  // ---------- keypad ----------
  private View buildKeypad() {
    LinearLayout col = new LinearLayout(a);
    col.setOrientation(VERTICAL);
    col.setGravity(Gravity.CENTER_HORIZONTAL);
    col.setPadding(dp(12), dp(8), dp(12), dp(12));

    suggest = new LinearLayout(a);
    suggest.setOrientation(VERTICAL);
    col.addView(suggest, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    col.addView(new View(a), new LayoutParams(1, 0, 1));

    display = Ui.text(a, "", 32, Color.BLACK);
    display.setGravity(Gravity.CENTER);
    display.setSingleLine(true);
    display.setHint("नंबर लिखें");
    display.setMinHeight(dp(56));
    display.setTextIsSelectable(true);
    display.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
      @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
      @Override public void afterTextChanged(Editable e) { showSuggestions(); }
    });
    col.addView(display, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    GridLayout g = new GridLayout(a);
    g.setColumnCount(3);
    String[][] keys = {{"1", " "}, {"2", "ABC"}, {"3", "DEF"}, {"4", "GHI"}, {"5", "JKL"}, {"6", "MNO"},
        {"7", "PQRS"}, {"8", "TUV"}, {"9", "WXYZ"}, {"*", ""}, {"0", "+"}, {"#", ""}};
    int w = dp(84), hh = dp(60);
    for (String[] k : keys) {
      final String d = k[0];
      LinearLayout key = new LinearLayout(a);
      key.setOrientation(VERTICAL);
      key.setGravity(Gravity.CENTER);
      key.setBackground(Ui.round(a, Color.WHITE, 30));
      TextView big = Ui.text(a, d, 26, Color.BLACK);
      big.setGravity(Gravity.CENTER);
      TextView small = Ui.text(a, k[1], 10, Color.GRAY);
      small.setGravity(Gravity.CENTER);
      key.addView(big); key.addView(small);
      key.setOnClickListener(v -> display.append(d));
      if (d.equals("0")) key.setOnLongClickListener(v -> { display.append("+"); return true; });
      GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
      lp.width = w; lp.height = hh;
      lp.setMargins(dp(8), dp(5), dp(8), dp(5));
      g.addView(key, lp);
    }
    LayoutParams glp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    glp.gravity = Gravity.CENTER_HORIZONTAL;
    col.addView(g, glp);

    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER);
    TextView sms = Ui.text(a, "✉️", 22, Color.WHITE);
    sms.setGravity(Gravity.CENTER);
    sms.setBackground(Ui.round(a, Color.parseColor("#7E57C2"), 28));
    sms.setOnClickListener(v -> { String n = display.getText().toString(); if (!n.isEmpty()) Phone.sms(a, n); });
    TextView call = Ui.text(a, "📞", 30, Color.WHITE);
    call.setGravity(Gravity.CENTER);
    call.setBackground(Ui.round(a, Ui.GREEN, 36));
    call.setOnClickListener(v -> Phone.call(a, display.getText().toString()));
    TextView del = Ui.text(a, "⌫", 26, Color.DKGRAY);
    del.setGravity(Gravity.CENTER);
    del.setOnClickListener(v -> { CharSequence s = display.getText(); if (s.length() > 0) display.setText(s.subSequence(0, s.length() - 1)); });
    del.setOnLongClickListener(v -> { display.setText(""); return true; });
    LayoutParams small = new LayoutParams(dp(56), dp(56));
    small.setMargins(dp(22), 0, dp(22), 0);
    row.addView(sms, small);
    row.addView(call, new LayoutParams(dp(72), dp(72)));
    row.addView(del, new LayoutParams(small));
    LayoutParams rlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.setMargins(0, dp(10), 0, 0);
    col.addView(row, rlp);
    return col;
  }

  private void showSuggestions() {
    suggest.removeAllViews();
    String typed = display.getText().toString().replaceAll("[^0-9]", "");
    if (typed.length() < 3) return;
    int n = 0;
    for (String[] c : contacts) {
      if (c[0].replaceAll("[^0-9]", "").contains(typed)) {
        final String num = c[0];
        TextView t = Ui.text(a, "👤 " + c[1] + "   " + c[0], 15, Ui.PURPLE);
        t.setPadding(dp(10), dp(8), dp(10), dp(8));
        t.setBackground(Ui.round(a, Color.WHITE, 12));
        t.setOnClickListener(v -> display.setText(num));
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        suggest.addView(t, lp);
        if (++n >= 3) break;
      }
    }
    if (n == 0) {
      Spam.Verdict v = Spam.check(a, display.getText().toString(), false, false, false);
      if (v.block) {
        TextView t = Ui.text(a, "⚠️ यह नंबर संदिग्ध लगता है: " + v.reasons(), 13, Ui.RED);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        suggest.addView(t);
      }
    }
  }

  // ---------- lists ----------
  private View buildList() {
    LinearLayout col = new LinearLayout(a);
    col.setOrientation(VERTICAL);
    search = new EditText(a);
    search.setHint("🔍 नाम या नंबर से खोजें…");
    search.setSingleLine(true);
    search.setTextSize(15);
    search.setBackground(Ui.round(a, Color.WHITE, 22));
    search.setPadding(dp(14), dp(8), dp(14), dp(8));
    search.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
      @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
      @Override public void afterTextChanged(Editable e) { q = e.toString().trim().toLowerCase(Locale.ROOT); filter(); }
    });
    LayoutParams slp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
    slp.setMargins(dp(12), dp(8), dp(12), dp(6));
    col.addView(search, slp);
    clearAll = Ui.text(a, "🗑 पूरी हिस्ट्री हटाएँ", 13, Ui.DANGER);
    clearAll.setGravity(Gravity.END);
    clearAll.setPadding(dp(14), dp(2), dp(16), dp(6));
    clearAll.setOnClickListener(v -> confirmClearAll());
    col.addView(clearAll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    FrameLayout wrap = new FrameLayout(a);
    list = new ListView(a);
    list.setDividerHeight(1);
    list.setAdapter(adapter);
    wrap.addView(list);
    empty = Ui.text(a, "", 15, Color.GRAY);
    empty.setGravity(Gravity.CENTER);
    empty.setPadding(dp(24), dp(24), dp(24), dp(24));
    empty.setOnClickListener(v -> Phone.askPhonePerms(a));
    wrap.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    col.addView(wrap, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    return col;
  }

  void select(int k) {
    sub = k;
    for (int i = 0; i < subTabs.length; i++) {
      subTabs[i].setAlpha(i == k ? 1f : 0.55f);
      subTabs[i].setBackgroundColor(i == k ? Color.parseColor("#D1C4E9") : Color.TRANSPARENT);
    }
    keypad.setVisibility(k == 0 ? VISIBLE : GONE);
    if (clearAll != null) clearAll.setVisibility(k == 1 ? VISIBLE : GONE);
    listPane.setVisibility(k == 0 ? GONE : VISIBLE);
    filter();
  }

  void setNumber(String n) { select(0); display.setText(n == null ? "" : n); }

  /** Called when the section is shown, on resume and after permissions. */
  void onShown() {
    banner.setVisibility(Phone.isDefaultDialer(a) ? GONE : VISIBLE);
    if (!loaded) Phone.askPhonePerms(a);
    load();
  }

  void load() {
    loaded = true;
    final Context ctx = a.getApplicationContext();
    new Thread(() -> {
      final List<String[]> all = readRecents(ctx), r = group(ctx, all), c = readContacts(ctx);
      h.post(() -> {
        recentsAll.clear(); recentsAll.addAll(all);
        recents.clear(); recents.addAll(r);
        contacts.clear(); contacts.addAll(c);
        filter();
        showSuggestions();
      });
    }).start();
  }

  /** Call log, newest first: {number, cachedName, type, date, duration, note, _id}. Entries hidden in the app are skipped. */
  static List<String[]> readRecents(Context c) {
    List<String[]> out = new ArrayList<>();
    if (!Phone.has(c, Manifest.permission.READ_CALL_LOG)) return out;
    Cursor q = null;
    android.content.SharedPreferences hp = hist(c);
    long hideAll = hp.getLong("all", 0);
    try {
      q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
          new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls._ID},
          null, null, CallLog.Calls.DATE + " DESC");
      while (q != null && q.moveToNext() && out.size() < 5000) {
        String num = q.getString(0) == null ? "" : q.getString(0);
        String name = q.getString(1);
        long date = q.getLong(3);
        if (date <= hideAll || date <= hp.getLong("n_" + key(num), 0)) continue;
        out.add(new String[]{num, name == null ? "" : name, String.valueOf(q.getInt(2)), String.valueOf(date), String.valueOf(q.getLong(4)), "", String.valueOf(q.getLong(5))});
      }
    } catch (Exception ignored) {
    } finally { if (q != null) q.close(); }
    return out;
  }

  static String key(String num) { String k = Spam.norm(num); return k.isEmpty() ? "hidden" : k; }

  static android.content.SharedPreferences hist(Context c) { return c.getSharedPreferences("callhist", Context.MODE_PRIVATE); }

  /** One row per number (latest call first): the latest entry + {count} at index 7. */
  static List<String[]> group(Context c, List<String[]> raw) {
    java.util.LinkedHashMap<String, String[]> m = new java.util.LinkedHashMap<>();
    java.util.Map<String, Integer> n = new java.util.HashMap<>();
    for (String[] r : raw) {
      String k = key(r[0]);
      if (!m.containsKey(k)) m.put(k, r);
      n.put(k, (n.containsKey(k) ? n.get(k) : 0) + 1);
    }
    List<String[]> out = new ArrayList<>();
    for (java.util.Map.Entry<String, String[]> e : m.entrySet()) {
      String[] r = e.getValue();
      String note = "";
      if (r[1].isEmpty() && !r[0].isEmpty() && out.size() < 400) {
        Spam.Verdict v = Spam.check(c, r[0], false, false, false);
        if (v.block) note = "⚠️ संदिग्ध";
      }
      out.add(new String[]{r[0], r[1], r[2], r[3], r[4], note, r[6], String.valueOf(n.get(e.getKey()))});
    }
    return out;
  }

  static List<String[]> readContacts(Context c) {
    List<String[]> out = new ArrayList<>();
    if (!Phone.has(c, Manifest.permission.READ_CONTACTS)) return out;
    Cursor q = null;
    Set<String> seen = new HashSet<>();
    try {
      q = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
          new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
          null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
      while (q != null && q.moveToNext()) {
        String name = q.getString(0) == null ? "" : q.getString(0);
        String num = q.getString(1) == null ? "" : q.getString(1);
        if (num.isEmpty() || !seen.add(name + "|" + Spam.norm(num))) continue;
        out.add(new String[]{num, name});
      }
    } catch (Exception ignored) {
    } finally { if (q != null) q.close(); }
    return out;
  }

  private void filter() {
    if (sub == 0) return;
    shown.clear();
    List<String[]> src = sub == 1 ? recents : contacts;
    String qd = q.replaceAll("[^0-9]", "");
    for (String[] r : src) {
      if (q.isEmpty() || r[1].toLowerCase(Locale.ROOT).contains(q) || (!qd.isEmpty() && r[0].replaceAll("[^0-9]", "").contains(qd)))
        shown.add(r);
    }
    adapter.notifyDataSetChanged();
    boolean perm = Phone.has(a, sub == 1 ? Manifest.permission.READ_CALL_LOG : Manifest.permission.READ_CONTACTS);
    if (!perm) empty.setText(sub == 1 ? "हाल की कॉल देखने के लिए 'कॉल लॉग' अनुमति दें।\n\nयहाँ दबाएँ" : "संपर्क देखने के लिए 'Contacts' अनुमति दें।\n\nयहाँ दबाएँ");
    else if (shown.isEmpty()) empty.setText(q.isEmpty() ? (sub == 1 ? "अभी कोई कॉल नहीं" : "कोई संपर्क नहीं") : "कुछ नहीं मिला");
    empty.setVisibility(!perm || shown.isEmpty() ? VISIBLE : GONE);
  }

  // ---------- call history: per-number view + delete ----------
  private static String typeLabel(int type) {
    return type == CallLog.Calls.INCOMING_TYPE ? "↙ आई" : type == CallLog.Calls.OUTGOING_TYPE ? "↗ की गई"
        : type == CallLog.Calls.MISSED_TYPE ? "❗ मिस्ड" : type == CallLog.Calls.REJECTED_TYPE ? "✖ काटी गई"
        : type == CallLog.Calls.BLOCKED_TYPE ? "🛡 रोकी गई" : "कॉल";
  }

  /** Every call with this number (newest first), plus actions. */
  private void historyDialog(final String num, final String name) {
    final String k = key(num);
    SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault());
    StringBuilder b = new StringBuilder();
    int n = 0;
    for (String[] r : recentsAll) {
      if (!key(r[0]).equals(k)) continue;
      n++;
      if (n > 200) continue;
      long dur = Long.parseLong(r[4]);
      b.append(typeLabel(Integer.parseInt(r[2]))).append(" · ").append(f.format(new Date(Long.parseLong(r[3]))))
          .append(dur > 0 ? " · " + (dur / 60) + "m " + (dur % 60) + "s" : "").append("\n");
    }
    if (n > 200) b.append("… और ").append(n - 200).append(" कॉल\n");
    final int total = n;
    AlertDialog.Builder d = new AlertDialog.Builder(a).setTitle(name + (num.isEmpty() || name.equals(num) ? "" : "\n" + num) + "  (" + n + " कॉल)")
        .setMessage(b.toString().trim())
        .setNeutralButton("🗑 हटाएँ", (x, w) -> confirmDeleteNumber(num, name, total));
    if (!num.isEmpty()) {
      d.setPositiveButton("📞 कॉल करें", (x, w) -> Phone.call(a, num));
      d.setNegativeButton("और…", (x, w) -> numberMenu(num, name));
    } else d.setNegativeButton("बंद करें", null);
    d.show();
  }

  private void confirmDeleteNumber(final String num, String name, int times) {
    new AlertDialog.Builder(a).setTitle("🗑 " + name)
        .setMessage("इस नंबर की सारी कॉल हिस्ट्री (" + times + " कॉल) हटाएँ?")
        .setPositiveButton("हटाएँ", (x, w) -> deleteHistory(num, false))
        .setNegativeButton("रद्द", null).show();
  }

  private void confirmClearAll() {
    new AlertDialog.Builder(a).setTitle("🗑 पूरी हिस्ट्री हटाएँ")
        .setMessage("हाल की सभी कॉल की हिस्ट्री हटा दें? यह वापस नहीं आएगी।")
        .setPositiveButton("सब हटाएँ", (x, w) -> deleteHistory(null, true))
        .setNegativeButton("रद्द", null).show();
  }

  /**
   * Deletes from the phone's call log when WRITE_CALL_LOG is granted; always also hides the entries in Rang Baat
   * (so it works even without that permission). Newer calls from the same number show up again.
   */
  private void deleteHistory(final String num, final boolean all) {
    final long now = System.currentTimeMillis();
    final String k = all ? null : key(num);
    final List<String> ids = new ArrayList<>();
    for (String[] r : recentsAll) if (all || key(r[0]).equals(k)) ids.add(r[6]);
    if (all) hist(a).edit().putLong("all", now).apply(); else hist(a).edit().putLong("n_" + k, now).apply();
    final boolean canWrite = Phone.has(a, Manifest.permission.WRITE_CALL_LOG);
    if (!canWrite && android.os.Build.VERSION.SDK_INT >= 23) {
      a.requestPermissions(new String[]{Manifest.permission.WRITE_CALL_LOG}, Phone.RC_PHONE_PERMS);
      Toast.makeText(a, "Rang Baat से हटा दिया। फ़ोन के कॉल लॉग से भी हटाने के लिए 'Call logs' (लिखने की) अनुमति दें और फिर से हटाएँ।", Toast.LENGTH_LONG).show();
    }
    final Context ctx = a.getApplicationContext();
    new Thread(() -> {
      int del = 0;
      if (canWrite) {
        try {
          for (int i = 0; i < ids.size(); i += 200) {
            List<String> part = ids.subList(i, Math.min(ids.size(), i + 200));
            StringBuilder in = new StringBuilder();
            for (String id : part) { if (in.length() > 0) in.append(','); in.append(Long.parseLong(id)); }
            del += ctx.getContentResolver().delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + " IN (" + in + ")", null);
          }
        } catch (Exception ignored) { }
      }
      final int d = del;
      h.post(() -> {
        if (canWrite) Toast.makeText(a, "🗑 " + d + " कॉल हिस्ट्री से हटाई गईं", Toast.LENGTH_SHORT).show();
        load();
      });
    }).start();
  }

  // ---------- row actions ----------
  void numberMenu(final String num, String title) {
    String[] items = {"📞 कॉल करें", "✉️ SMS भेजें", "📋 नंबर कॉपी करें", "🚫 ब्लॉक करें (कभी न आए)", "✅ हमेशा आने दें (Allow)", "⚠️ स्पैम रिपोर्ट करें"};
    new AlertDialog.Builder(a).setTitle(title).setItems(items, (d, w) -> {
      if (w == 0) Phone.call(a, num);
      else if (w == 1) Phone.sms(a, num);
      else if (w == 2) {
        ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("number", num));
        Toast.makeText(a, "कॉपी हो गया", Toast.LENGTH_SHORT).show();
      } else if (w == 3) { Spam.addTo(a, "block", num); Toast.makeText(a, "🚫 " + num + " ब्लॉक लिस्ट में", Toast.LENGTH_SHORT).show(); load(); }
      else if (w == 4) { Spam.addTo(a, "allow", num); Toast.makeText(a, "✅ " + num + " को हमेशा आने दिया जाएगा", Toast.LENGTH_SHORT).show(); load(); }
      else SpamCloud.report(a, num);
    }).show();
  }

  private class Adapter extends BaseAdapter {
    private final SimpleDateFormat fmt = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
    @Override public int getCount() { return sub == 0 ? 0 : shown.size(); }
    @Override public Object getItem(int i) { return shown.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override public View getView(int i, View cv, ViewGroup parent) {
      final String[] r = shown.get(i);
      final String num = r[0];
      final String name = r[1].isEmpty() ? (num.isEmpty() ? "छिपा नंबर" : num) : r[1];
      String line;
      if (sub == 1) {
        int type = Integer.parseInt(r[2]);
        String t = type == CallLog.Calls.INCOMING_TYPE ? "↙ आई" : type == CallLog.Calls.OUTGOING_TYPE ? "↗ की गई"
            : type == CallLog.Calls.MISSED_TYPE ? "❗ मिस्ड" : type == CallLog.Calls.REJECTED_TYPE ? "✖ काटी गई"
            : type == CallLog.Calls.BLOCKED_TYPE ? "🛡 रोकी गई" : "कॉल";
        long dur = Long.parseLong(r[4]);
        line = t + " · " + fmt.format(new Date(Long.parseLong(r[3]))) + (dur > 0 ? " · " + (dur / 60) + "m " + (dur % 60) + "s" : "")
            + (r[1].isEmpty() ? "" : " · " + num) + (r[5].isEmpty() ? "" : "  " + r[5]);
      } else line = num;

      LinearLayout row = new LinearLayout(a);
      row.setGravity(Gravity.CENTER_VERTICAL);
      int p = dp(12);
      row.setPadding(p, dp(10), p, dp(10));
      final boolean rec = sub == 1;
      final int times = rec && r.length > 7 ? Integer.parseInt(r[7]) : 1;
      if (rec) {
        row.setOnClickListener(v -> historyDialog(num, name));
        row.setOnLongClickListener(v -> { confirmDeleteNumber(num, name, times); return true; });
      } else row.setOnClickListener(v -> numberMenu(num, name));
      TextView av = Ui.text(a, name.substring(0, 1).toUpperCase(), 18, Color.WHITE);
      av.setGravity(Gravity.CENTER);
      av.setBackground(Ui.round(a, r.length > 5 && !r[5].isEmpty() ? Ui.RED : Ui.PURPLE, 22));
      row.addView(av, new LayoutParams(dp(44), dp(44)));
      LinearLayout t = new LinearLayout(a);
      t.setOrientation(VERTICAL);
      t.setPadding(p, 0, p / 2, 0);
      TextView n = Ui.text(a, name + (times > 1 ? "  (" + times + ")" : ""), 16, Color.BLACK);
      n.setSingleLine(true);
      TextView l = Ui.text(a, line, 12, Color.GRAY);
      l.setSingleLine(true);
      t.addView(n); t.addView(l);
      row.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
      if (!num.isEmpty()) {
        TextView c = Ui.text(a, "📞", 19, Color.WHITE);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.round(a, Ui.GREEN, 22));
        c.setOnClickListener(v -> Phone.call(a, num));
        row.addView(c, new LayoutParams(dp(44), dp(44)));
      }
      return row;
    }
  }

}
