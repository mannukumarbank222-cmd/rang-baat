package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * v1.4 "🛡️ सुरक्षा" screen (Material 3 look, built in code):
 * top app bar + number check, hero status card with the single master switch, rules with smart-score badges,
 * "मेरी लिस्ट" grid (block / allow) and the blocked-calls history.
 */
class ProtectView extends LinearLayout {
  private final Activity a;
  private final ScrollView scroll;
  private final LinearLayout col;
  private final LinearLayout checkOut;
  private final EditText checkIn;
  private View blockedCard;
  private final SimpleDateFormat fmt = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
  private final Handler h = new Handler(Looper.getMainLooper());

  ProtectView(Activity a) {
    super(a);
    this.a = a;
    setOrientation(VERTICAL);
    setBackgroundColor(Ui.BG);

    // ---- top app bar ----
    LinearLayout bar = new LinearLayout(a);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackgroundColor(Color.WHITE);
    bar.setPadding(dp(16), dp(6), dp(4), dp(6));
    bar.setMinimumHeight(dp(56));
    TextView title = Ui.text(a, "Rang Baat", 21, Ui.PURPLE);
    title.setTypeface(null, Typeface.BOLD);
    bar.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    final TextView menu = Ui.text(a, "⋮", 24, Ui.INK);
    menu.setGravity(Gravity.CENTER);
    menu.setPadding(dp(14), dp(6), dp(14), dp(6));
    menu.setOnClickListener(v -> showMenu(menu));
    bar.addView(menu);
    addView(bar);

    // ---- number check (stays while the cards below refresh) ----
    LinearLayout searchWrap = new LinearLayout(a);
    searchWrap.setOrientation(VERTICAL);
    searchWrap.setBackgroundColor(Color.WHITE);
    searchWrap.setPadding(dp(14), 0, dp(14), dp(10));
    checkIn = new EditText(a);
    checkIn.setHint("🔎 किसी भी नंबर की जाँच करें (Check Spam Number)");
    checkIn.setInputType(InputType.TYPE_CLASS_PHONE);
    checkIn.setSingleLine(true);
    checkIn.setTextSize(14);
    checkIn.setTextColor(Ui.INK);
    checkIn.setHintTextColor(Ui.MUTED);
    checkIn.setBackground(Ui.card(a, Ui.BG, Ui.BORDER));
    checkIn.setPadding(dp(14), dp(10), dp(14), dp(10));
    checkIn.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
      @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
      @Override public void afterTextChanged(Editable e) { renderCheck(); }
    });
    searchWrap.addView(checkIn, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
    checkOut = new LinearLayout(a);
    checkOut.setOrientation(VERTICAL);
    searchWrap.addView(checkOut);
    addView(searchWrap);
    View line = new View(a);
    line.setBackgroundColor(Ui.BORDER);
    addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

    scroll = new ScrollView(a);
    col = new LinearLayout(a);
    col.setOrientation(VERTICAL);
    col.setPadding(dp(14), dp(10), dp(14), dp(28));
    scroll.addView(col);
    addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    onShown();
  }

  private int dp(float v) { return Ui.dp(a, v); }

  // ================= building blocks =================
  private LinearLayout card() {
    LinearLayout c = new LinearLayout(a);
    c.setOrientation(VERTICAL);
    c.setBackground(Ui.card(a));
    c.setPadding(dp(16), dp(14), dp(16), dp(14));
    LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, dp(6), 0, dp(6));
    col.addView(c, lp);
    return c;
  }

  private TextView title(String s) {
    TextView t = Ui.text(a, s, 16, Ui.INK);
    t.setTypeface(null, Typeface.BOLD);
    return t;
  }

  private TextView small(String s, int color) {
    TextView t = Ui.text(a, s, 13, color);
    t.setPadding(0, dp(2), 0, dp(2));
    return t;
  }

  private TextView chip(String s, int fg, int bg, View.OnClickListener l) {
    TextView t = Ui.text(a, s, 12, fg);
    t.setBackground(Ui.round(a, bg, 14));
    t.setPadding(dp(10), dp(6), dp(10), dp(6));
    if (l != null) t.setOnClickListener(l);
    return t;
  }

  private TextView pillButton(String s, int fg, int bg, View.OnClickListener l) {
    TextView t = Ui.text(a, s, 13, fg);
    t.setTypeface(null, Typeface.BOLD);
    t.setGravity(Gravity.CENTER);
    t.setBackground(Ui.round(a, bg, 18));
    t.setPadding(dp(14), dp(7), dp(14), dp(7));
    t.setOnClickListener(l);
    return t;
  }

  private View divider() {
    View v = new View(a);
    v.setBackgroundColor(Ui.BORDER);
    v.setLayoutParams(new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    return v;
  }

  // ================= screen =================
  /** Rebuilds the cards (cheap; called on show/resume, so the default-app status is re-checked). */
  void onShown() {
    col.removeAllViews();
    SpamCloud.sync(a, false);
    boolean screener = Phone.isScreener(a), dialer = Phone.isDefaultDialer(a);
    final boolean on = Spam.get(a, Spam.ON);
    int count = Spam.prefs(a).getInt("count", 0);

    // ---- hero status card ----
    LinearLayout hero = card();
    hero.setBackground(Ui.card(a, on ? Ui.SAFE_BG : Color.WHITE, on ? Color.parseColor("#A7F3D0") : Ui.BORDER));
    LinearLayout top = new LinearLayout(a);
    top.setGravity(Gravity.CENTER_VERTICAL);
    TextView shield = Ui.text(a, "🛡️", 26, Color.WHITE);
    shield.setGravity(Gravity.CENTER);
    shield.setBackground(Ui.round(a, on ? Ui.SAFE : Color.parseColor("#CBD5E1"), 26));
    top.addView(shield, new LayoutParams(dp(52), dp(52)));
    LinearLayout tt = new LinearLayout(a);
    tt.setOrientation(VERTICAL);
    tt.setPadding(dp(12), 0, dp(8), 0);
    TextView status = Ui.text(a, on ? "कॉल सुरक्षा चालू है" : "कॉल सुरक्षा बंद है", 18, on ? Color.parseColor("#047857") : Ui.DANGER);
    status.setTypeface(null, Typeface.BOLD);
    tt.addView(status);
    tt.addView(Ui.text(a, "स्पैम, फ्रॉड और अनजान कॉल बिना घंटी बजे अपने-आप कट जाएँगी।", 13, Ui.MUTED));
    top.addView(tt, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    Switch master = new Switch(a);
    Ui.tintSwitch(master);
    master.setChecked(on);
    master.setOnCheckedChangeListener((b, v) -> { Spam.set(a, Spam.ON, v); onShown(); renderCheck(); });
    top.addView(master);
    hero.addView(top);

    LinearLayout chips = new LinearLayout(a);
    chips.setOrientation(VERTICAL);
    chips.setPadding(0, dp(10), 0, 0);
    TextView c1 = screener
        ? chip("Caller ID & Spam App: ✅ सक्रिय (Rang Baat)", Color.parseColor("#047857"), Color.WHITE, null)
        : chip("Caller ID & Spam App: ❌ सेट नहीं — यहाँ दबाएँ", Ui.DANGER, Ui.DANGER_BG, v -> Phone.requestScreener(a));
    LayoutParams clp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    clp.setMargins(0, 0, 0, dp(6));
    chips.addView(c1, clp);
    chips.addView(chip("🛡️ " + count + " कॉल रोकी गईं  ›", Ui.PURPLE, Ui.PURPLE_SOFT, v -> jumpToBlocked()), new LayoutParams(clp));
    hero.addView(chips);

    if (!dialer) {
      LinearLayout banner = new LinearLayout(a);
      banner.setGravity(Gravity.CENTER_VERTICAL);
      banner.setBackground(Ui.card(a, Color.WHITE, Ui.BORDER));
      banner.setPadding(dp(12), dp(8), dp(8), dp(8));
      banner.addView(Ui.text(a, "बेहतर सुरक्षा के लिए Rang Baat को डिफ़ॉल्ट फ़ोन ऐप बनाएँ", 13, Ui.INK),
          new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
      banner.addView(pillButton("सेट करें", Color.WHITE, Ui.PURPLE, v -> Phone.requestDialer(a)));
      LayoutParams blp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      blp.setMargins(0, dp(10), 0, 0);
      hero.addView(banner, blp);
    }
    if (!Spam.canReadContacts(a)) {
      TextView w = Ui.text(a, "⚠️ 'Contacts' अनुमति नहीं है — संपर्क पहचान, दैनिक सीमा और सख़्त मोड काम नहीं करेंगे। यहाँ दबाकर अनुमति दें।", 12, Ui.AMBER);
      w.setBackground(Ui.round(a, Ui.AMBER_BG, 12));
      w.setPadding(dp(10), dp(8), dp(10), dp(8));
      w.setOnClickListener(v -> askContacts());
      LayoutParams wlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      wlp.setMargins(0, dp(10), 0, 0);
      hero.addView(w, wlp);
    }

    // ---- rules card ----
    LinearLayout r = card();
    r.addView(title("⚙️ सुरक्षा नियम और स्मार्ट स्कोर"));
    TextView info = Ui.text(a, "🎯 स्मार्ट स्कोर सिस्टम: " + Spam.LIMIT + "+ अंक होने पर कॉल अपने-आप कटती है।", 12, Ui.PURPLE);
    info.setBackground(Ui.round(a, Ui.PURPLE_SOFT, 12));
    info.setPadding(dp(10), dp(8), dp(10), dp(8));
    LayoutParams ilp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    ilp.setMargins(0, dp(8), 0, dp(4));
    r.addView(info, ilp);
    LinearLayout rules = new LinearLayout(a);
    rules.setOrientation(VERTICAL);
    rules.setAlpha(on ? 1f : 0.5f);
    r.addView(rules);
    rule(rules, Spam.HIDDEN, "छिपे / प्राइवेट नंबर रोकें", "Hidden / Private number", "+60 अंक • तुरंत ब्लॉक", false);
    rule(rules, Spam.TELE, "140 टेलीमार्केटिंग नंबर रोकें", "140xxxxxxx प्रचार कॉल - TRAI सीरीज़", "+60 अंक • तुरंत ब्लॉक", true);
    rule(rules, Spam.INTL, "विदेशी नंबर रोकें", "+91 के अलावा सभी International कॉल • 10 अंक से लंबे नंबर पर कॉल करना भी बंद", "+60 अंक • तुरंत ब्लॉक", true);
    rule(rules, Spam.CLOUD, "Rang Baat यूज़र्स की स्पैम लिस्ट", "3+ यूज़र्स द्वारा रिपोर्ट किए गए नंबर", "+50 अंक", true);
    rule(rules, Spam.ODD, "अजीब लंबाई वाले नंबर पर शक", "10 अंक से कम या ज़्यादा", "+30 अंक", true);
    rule(rules, Spam.REPEAT, "बार-बार कॉल पर शक", "15 मिनट में 3+ बार कॉल", "+35 अंक", true);
    rule(rules, Spam.DAILY, "अनजान नंबर: दिन में सिर्फ़ " + Spam.DAILY_MAX + " कॉल", Spam.DAILY_MAX + " बार के बाद अगले दिन तक अपने-आप रुकेगा", "सीमा • " + Spam.DAILY_MAX + "/दिन", true);
    rule(rules, Spam.UNKNOWN, "सिर्फ़ संपर्क वाले ही कॉल करें (सख़्त मोड)", "जो नंबर सेव नहीं हैं, सब रोकें", "सख़्त", true);
    if (Spam.get(a, Spam.UNKNOWN)) {
      TextView warn = Ui.text(a, "⚠️ सावधान: इसे चालू करने पर डिलीवरी, बैंक या नए ज़रूरी कॉल भी रुक सकते हैं।", 12, Ui.AMBER);
      warn.setBackground(Ui.round(a, Ui.AMBER_BG, 12));
      warn.setPadding(dp(10), dp(8), dp(10), dp(8));
      rules.addView(warn);
    }
    TextView foot = Ui.text(a, "✅ आपके सेव किए गए संपर्क (Contacts) और अनुमति लिस्ट (Allow List) के नंबर कभी नहीं रुकेंगे।\n🏛️ सरकारी और टोल-फ़्री नंबर हमेशा चलेंगे (112, 100, 108, 1930, 139, 1947, 1800/1860…)।", 12, Color.parseColor("#047857"));
    foot.setBackground(Ui.round(a, Ui.SAFE_BG, 12));
    foot.setPadding(dp(10), dp(8), dp(10), dp(8));
    LayoutParams flp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    flp.setMargins(0, dp(10), 0, 0);
    r.addView(foot, flp);

    // ---- my lists ----
    TextView lh = title("📋 मेरी लिस्ट");
    lh.setPadding(dp(4), dp(12), 0, dp(2));
    col.addView(lh);
    LinearLayout grid = new LinearLayout(a);
    grid.addView(listTile("🚫", "ब्लॉक लिस्ट", Spam.list(a, "block").size() + " नंबर", "कभी न आने दें", Ui.DANGER, Ui.DANGER_BG, "block"),
        tileLp(0, dp(6)));
    grid.addView(listTile("✅", "अनुमति लिस्ट", Spam.list(a, "allow").size() + " नंबर", "हमेशा आने दें", Ui.SAFE, Ui.SAFE_BG, "allow"),
        tileLp(dp(6), 0));
    LayoutParams glp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    glp.setMargins(0, dp(6), 0, dp(6));
    col.addView(grid, glp);

    // ---- blocked calls ----
    LinearLayout g = card();
    blockedCard = g;
    final JSONArray items = Spam.logItems(a);
    LinearLayout head = new LinearLayout(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(title("🚫 रोकी गई कॉल"), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    if (items.length() > 0) {
      TextView clr = Ui.text(a, "सब हटाएँ", 13, Ui.PURPLE);
      clr.setTypeface(null, Typeface.BOLD);
      clr.setPadding(dp(10), dp(6), dp(4), dp(6));
      clr.setOnClickListener(v -> new AlertDialog.Builder(a).setMessage("रोकी गई कॉल की पूरी लिस्ट हटाएँ?")
          .setPositiveButton("हटाएँ", (d, w) -> { Spam.clearLog(a); onShown(); }).setNegativeButton("रद्द", null).show());
      head.addView(clr);
    }
    g.addView(head);
    if (items.length() == 0) {
      LinearLayout empty = new LinearLayout(a);
      empty.setOrientation(VERTICAL);
      empty.setGravity(Gravity.CENTER_HORIZONTAL);
      empty.setPadding(0, dp(18), 0, dp(10));
      TextView ic = Ui.text(a, "🛡️", 30, Color.WHITE);
      ic.setGravity(Gravity.CENTER);
      ic.setBackground(Ui.round(a, Ui.SAFE_BG, 32));
      empty.addView(ic, new LayoutParams(dp(64), dp(64)));
      TextView et = Ui.text(a, "अभी तक कोई स्पैम कॉल नहीं रोकी गई है — आप सुरक्षित हैं!", 14, Ui.MUTED);
      et.setGravity(Gravity.CENTER);
      et.setPadding(dp(8), dp(10), dp(8), 0);
      empty.addView(et);
      g.addView(empty);
    }
    Set<String> allowed = Spam.list(a, "allow");
    // one row per number (latest on top) with how many times it was stopped
    java.util.LinkedHashMap<String, JSONObject> latest = new java.util.LinkedHashMap<>();
    java.util.Map<String, Integer> counts = new java.util.HashMap<>();
    for (int i = 0; i < items.length(); i++) {
      JSONObject o = items.optJSONObject(i);
      if (o == null) continue;
      String k = Spam.logKey(o.optString("n"));
      if (!latest.containsKey(k)) latest.put(k, o);
      counts.put(k, (counts.containsKey(k) ? counts.get(k) : 0) + 1);
    }
    int shownRows = 0;
    for (java.util.Map.Entry<String, JSONObject> e : latest.entrySet()) {
      if (++shownRows > 100) break;
      g.addView(divider());
      g.addView(blockedRow(e.getValue(), allowed, counts.get(e.getKey())));
    }
  }

  private LayoutParams tileLp(int left, int right) {
    LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    lp.setMargins(left, 0, right, 0);
    return lp;
  }

  private View listTile(String icon, String name, String count, String sub, int accent, int tint, final String list) {
    LinearLayout t = new LinearLayout(a);
    t.setOrientation(VERTICAL);
    t.setBackground(Ui.card(a));
    t.setPadding(dp(14), dp(12), dp(14), dp(12));
    TextView ic = Ui.text(a, icon, 18, accent);
    ic.setGravity(Gravity.CENTER);
    ic.setBackground(Ui.round(a, tint, 18));
    t.addView(ic, new LayoutParams(dp(36), dp(36)));
    TextView n = Ui.text(a, name, 14, Ui.INK);
    n.setTypeface(null, Typeface.BOLD);
    n.setPadding(0, dp(8), 0, 0);
    t.addView(n);
    TextView c = Ui.text(a, count, 18, accent);
    c.setTypeface(null, Typeface.BOLD);
    t.addView(c);
    t.addView(Ui.text(a, sub, 12, Ui.MUTED));
    t.setOnClickListener(v -> openList(list));
    return t;
  }

  private void rule(LinearLayout parent, final String key, String label, String hint, String points, boolean line) {
    if (line) parent.addView(divider());
    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(10), 0, dp(10));
    LinearLayout txt = new LinearLayout(a);
    txt.setOrientation(VERTICAL);
    TextView l = Ui.text(a, label, 15, Ui.INK);
    txt.addView(l);
    TextView hn = Ui.text(a, hint, 12, Ui.MUTED);
    hn.setMaxLines(2);
    txt.addView(hn);
    boolean strong = points.contains("तुरंत") || points.startsWith("सीमा");
    TextView b = Ui.badge(a, points, strong ? Ui.DANGER : Ui.PURPLE, strong ? Ui.DANGER_BG : Ui.PURPLE_SOFT);
    LayoutParams bl = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    bl.setMargins(0, dp(4), 0, 0);
    txt.addView(b, bl);
    row.addView(txt, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    Switch sw = new Switch(a);
    Ui.tintSwitch(sw);
    sw.setChecked(Spam.get(a, key));
    sw.setOnCheckedChangeListener((x, v) -> {
      Spam.set(a, key, v);
      if (Spam.UNKNOWN.equals(key)) {
        if (v) Toast.makeText(a, "अब सिर्फ़ संपर्क और अनुमति लिस्ट वाले ही कॉल कर पाएँगे", Toast.LENGTH_LONG).show();
        onShown();
      }
      if (Spam.CLOUD.equals(key) && v) SpamCloud.sync(a, true);
      renderCheck();
    });
    row.addView(sw);
    parent.addView(row);
  }

  private View blockedRow(final JSONObject o, Set<String> allowed, final int times) {
    final String n = o.optString("n");
    final boolean hidden = n.isEmpty() || n.startsWith("छिपा");
    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(10), 0, dp(10));
    LinearLayout t = new LinearLayout(a);
    t.setOrientation(VERTICAL);
    TextView num = Ui.text(a, "📵 " + n + (times > 1 ? "  (" + times + ")" : ""), 15, Ui.INK);
    num.setTypeface(null, Typeface.BOLD);
    t.addView(num);
    t.addView(Ui.text(a, (times > 1 ? "आख़िरी: " : "") + fmt.format(new Date(o.optLong("t"))) + (times > 1 ? " • " + times + " बार रोकी गई" : ""), 12, Ui.MUTED));
    String tag = o.optString("tag");
    if (tag.isEmpty()) {           // entries from v1.3 have no tag: use the first reason
      String why = o.optString("why");
      int k = why.indexOf(" · ");
      tag = k > 0 ? why.substring(0, k) : why;
    }
    if (!tag.isEmpty()) {
      LayoutParams bl = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      bl.setMargins(0, dp(4), 0, 0);
      t.addView(Ui.badge(a, tag, Ui.DANGER, Ui.DANGER_BG), bl);
    }
    row.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    if (!hidden) {
      if (allowed.contains(Spam.norm(n))) {
        row.addView(Ui.badge(a, "✅ अनुमति में", Color.parseColor("#047857"), Ui.SAFE_BG));
      } else {
        row.addView(pillButton("अनब्लॉक / अनुमति दें", Color.parseColor("#047857"), Ui.SAFE_BG, v -> {
          Spam.addTo(a, "allow", n);
          Toast.makeText(a, "✅ " + n + " अब कभी नहीं रुकेगा", Toast.LENGTH_SHORT).show();
          onShown();
        }));
      }
    }
    row.setOnClickListener(v -> logMenu(o, times));
    return row;
  }

  private void jumpToBlocked() {
    final View target = blockedCard;
    if (target == null) return;
    scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, target.getTop() - dp(8))));
  }

  // ================= number check =================
  private void renderCheck() {
    checkOut.removeAllViews();
    String raw = checkIn.getText().toString().trim();
    String digits = raw.replaceAll("[^0-9]", "");
    if (digits.length() < 3) return;
    Spam.Verdict v = Spam.check(a, raw, false, false, false);
    String n = Spam.norm(raw);
    boolean out = Spam.outgoingBlocked(a, raw);
    LinearLayout box = new LinearLayout(a);
    box.setOrientation(VERTICAL);
    box.setBackground(Ui.card(a, v.block ? Ui.DANGER_BG : Ui.SAFE_BG, v.block ? Color.parseColor("#FECACA") : Color.parseColor("#A7F3D0")));
    box.setPadding(dp(12), dp(10), dp(12), dp(10));
    LinearLayout top = new LinearLayout(a);
    top.setGravity(Gravity.CENTER_VERTICAL);
    TextView verdict = Ui.text(a, v.block ? "🚫 यह कॉल रोकी जाएगी" : "✅ यह कॉल आने दी जाएगी", 15, v.block ? Ui.DANGER : Color.parseColor("#047857"));
    verdict.setTypeface(null, Typeface.BOLD);
    top.addView(verdict, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    top.addView(Ui.badge(a, "स्कोर " + v.score + "/100", v.block ? Ui.DANGER : Ui.PURPLE, Color.WHITE));
    box.addView(top);
    StringBuilder sb = new StringBuilder();
    sb.append("नंबर: ").append(n.isEmpty() ? raw : n).append("  (").append(Spam.digits(n)).append(" अंक)");
    for (String w : v.why) sb.append("\n• ").append(w);
    boolean unknown = Spam.contactName(a, raw) == null && !Spam.list(a, "allow").contains(n);
    if (unknown && Spam.get(a, Spam.ON)) {
      sb.append("\n• आज इस नंबर से ").append(v.today).append("/").append(Spam.DAILY_MAX).append(" कॉल (दैनिक सीमा")
          .append(Spam.get(a, Spam.DAILY) ? "" : " — नियम बंद").append(")");
    }
    if (out) sb.append("\n• 📵 इस नंबर पर फ़ोन कॉल नहीं लगेगी (विदेशी / 10 अंक से लंबा)");
    TextView d = Ui.text(a, sb.toString(), 13, Ui.INK);
    d.setPadding(0, dp(4), 0, 0);
    box.addView(d);
    LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, dp(8), 0, 0);
    checkOut.addView(box, lp);
  }

  // ================= menu / help =================
  private void showMenu(View anchor) {
    PopupMenu pm = new PopupMenu(a, anchor);
    pm.getMenu().add(0, 1, 0, "⚙️ सेटिंग्स (Settings)");
    pm.getMenu().add(0, 2, 1, "❓ मदद (Help)");
    pm.setOnMenuItemClickListener(it -> {
      if (it.getItemId() == 1) settings(); else help();
      return true;
    });
    pm.show();
  }

  private void settings() {
    String[] items = {
        "📲 डिफ़ॉल्ट फ़ोन ऐप बनाएँ" + (Phone.isDefaultDialer(a) ? " (✅ हो गया)" : ""),
        "🛡️ Caller ID & Spam ऐप बनाएँ" + (Phone.isScreener(a) ? " (✅ हो गया)" : ""),
        "👤 Contacts अनुमति" + (Spam.canReadContacts(a) ? " (✅ मिली हुई)" : ""),
        "🔔 नोटिफ़िकेशन सेटिंग",
        "🔄 स्पैम लिस्ट अभी अपडेट करें",
        "📱 फ़ोन की Default apps सेटिंग"};
    new AlertDialog.Builder(a).setTitle("⚙️ सेटिंग्स").setItems(items, (d, w) -> {
      if (w == 0) Phone.requestDialer(a);
      else if (w == 1) Phone.requestScreener(a);
      else if (w == 2) askContacts();
      else if (w == 3) {
        try {
          Intent i = Build.VERSION.SDK_INT >= 26
              ? new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName())
              : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()));
          a.startActivity(i);
        } catch (Exception ignored) { }
      } else if (w == 4) { SpamCloud.sync(a, true); Toast.makeText(a, "🔄 स्पैम लिस्ट अपडेट हो रही है", Toast.LENGTH_SHORT).show(); }
      else Phone.openDefaultAppsSettings(a);
    }).setNegativeButton("बंद करें", null).show();
  }

  private void help() {
    String msg = "Rang Baat हर अनजान कॉल को नियमों से अंक देता है। कुल " + Spam.LIMIT + "+ अंक होने पर कॉल बिना घंटी बजे अपने-आप कट जाती है — कोई बॉट बात नहीं करता।\n\n"
        + "• छिपा / प्राइवेट नंबर: +60 (तुरंत)\n"
        + "• 140 टेलीमार्केटिंग सीरीज़: +60 (तुरंत)\n"
        + "• विदेशी (+91 के अलावा) या 10 अंक से लंबा नंबर: +60 (तुरंत)। ऐसे नंबर पर फ़ोन कॉल करना भी बंद है — 112, 100, 108 जैसे इमरजेंसी नंबर कभी नहीं रुकते।\n"
        + "• 3+ Rang Baat यूज़र्स ने स्पैम बताया: +50\n"
        + "• अजीब लंबाई (10 से कम/ज़्यादा अंक): +30\n"
        + "• 15 मिनट में 3+ बार कॉल: +35\n"
        + "• दैनिक सीमा: अनजान नंबर दिन में " + Spam.DAILY_MAX + " बार तक कॉल कर सकता है; 7वीं कॉल से रात 12 बजे तक अपने-आप कटेगी।\n"
        + "• सख़्त मोड (बंद रहता है): सेव नहीं किए गए सब नंबर रुकेंगे।\n\n"
        + "🏛️ सरकारी और टोल-फ़्री नंबर हमेशा चलेंगे — आने वाली और जाने वाली दोनों कॉल, किसी भी नियम से नहीं रुकते: 1800/1860 टोल-फ़्री, 100, 101, 102, 104, 108, 112, 1091, 1098, 1930 (साइबर फ्रॉड), 1915, 1912, 1906, 1916, 139 (रेल), 1363, 14567, 155260, 181, 1950, 1947 (आधार) आदि। 1 से शुरू होने वाले 3–6 अंक के सर्विस नंबर पर कॉल करना भी हमेशा चलेगा।\n\n"
        + "✅ आपके संपर्क और अनुमति लिस्ट वाले नंबर कभी नहीं रुकते। ज़रूरी कॉल गलती से रुकी हो तो 'रोकी गई कॉल' में 'अनब्लॉक / अनुमति दें' दबाएँ।\n\n"
        + "सुरक्षा के लिए Rang Baat को 'Caller ID & Spam' ऐप (या डिफ़ॉल्ट फ़ोन ऐप) बनाना ज़रूरी है।";
    new AlertDialog.Builder(a).setTitle("❓ सुरक्षा कैसे काम करती है").setMessage(msg).setPositiveButton("ठीक है", null).show();
  }

  private void askContacts() {
    if (Build.VERSION.SDK_INT >= 23) a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, Phone.RC_PHONE_PERMS);
  }

  // ================= blocked-call menu =================
  private void logMenu(final JSONObject o, final int times) {
    final String n = o.optString("n");
    final boolean hidden = n.isEmpty() || n.startsWith("छिपा");
    List<String> items = new ArrayList<>();
    items.add("✅ अनब्लॉक करें (हमेशा आने दें)");
    items.add("📞 वापस कॉल करें");
    items.add("⚠️ स्पैम रिपोर्ट करें");
    items.add("🗑 लॉग से हटाएँ" + (times > 1 ? " (सभी " + times + ")" : ""));
    String head = n + (times > 1 ? "  (" + times + " बार)" : "") + "\n" + o.optString("why");
    StringBuilder hist = new StringBuilder();
    if (times > 1) {
      JSONArray all = Spam.logItems(a);
      String key = Spam.logKey(n);
      int k = 0;
      for (int i = 0; i < all.length() && k < 10; i++) {
        JSONObject x = all.optJSONObject(i);
        if (x != null && Spam.logKey(x.optString("n")).equals(key)) { hist.append("\n• ").append(fmt.format(new Date(x.optLong("t")))); k++; }
      }
    }
    TextView ct = Ui.text(a, head + hist, 14, Ui.INK);
    ct.setPadding(dp(22), dp(18), dp(22), dp(6));
    new AlertDialog.Builder(a).setCustomTitle(ct).setItems(items.toArray(new String[0]), (d, w) -> {
      if (w == 3) { Spam.removeLogNumber(a, n); onShown(); return; }
      if (hidden) { Toast.makeText(a, "छिपे नंबर पर यह नहीं हो सकता। 'छिपे नंबर रोकें' नियम बंद करें।", Toast.LENGTH_LONG).show(); return; }
      if (w == 0) { Spam.addTo(a, "allow", n); Toast.makeText(a, "✅ " + n + " अब कभी नहीं रुकेगा", Toast.LENGTH_SHORT).show(); onShown(); }
      else if (w == 1) Phone.call(a, n);
      else SpamCloud.report(a, n);
    }).show();
  }

  // ================= list screen (block / allow) =================
  private void openList(final String name) {
    final boolean block = "block".equals(name);
    final Dialog dlg = new Dialog(a, android.R.style.Theme_Material_Light_NoActionBar);
    final LinearLayout root = new LinearLayout(a);
    root.setOrientation(VERTICAL);
    root.setBackgroundColor(Ui.BG);
    root.setFitsSystemWindows(true);

    LinearLayout bar = new LinearLayout(a);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackgroundColor(Color.WHITE);
    bar.setMinimumHeight(dp(56));
    TextView back = Ui.text(a, "←", 22, Ui.INK);
    back.setPadding(dp(16), dp(8), dp(12), dp(8));
    back.setOnClickListener(v -> dlg.dismiss());
    bar.addView(back);
    TextView t = Ui.text(a, block ? "🚫 ब्लॉक लिस्ट" : "✅ अनुमति लिस्ट", 19, Ui.INK);
    t.setTypeface(null, Typeface.BOLD);
    bar.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    root.addView(bar);
    TextView sub = Ui.text(a, block ? "इन नंबरों की कॉल हमेशा बिना घंटी बजे कट जाएगी।" : "इन नंबरों की कॉल कभी नहीं रुकेगी — किसी भी नियम से।", 13, Ui.MUTED);
    sub.setBackgroundColor(Color.WHITE);
    sub.setPadding(dp(16), 0, dp(16), dp(10));
    root.addView(sub);

    LinearLayout adds = new LinearLayout(a);
    adds.setPadding(dp(12), dp(12), dp(12), dp(4));
    final int accent = block ? Ui.DANGER : Ui.SAFE, tint = block ? Ui.DANGER_BG : Ui.SAFE_BG;
    final ScrollView sc = new ScrollView(a);
    final LinearLayout body = new LinearLayout(a);
    body.setOrientation(VERTICAL);
    body.setPadding(dp(12), dp(8), dp(12), dp(24));
    sc.addView(body);
    final Runnable[] refresh = new Runnable[1];
    refresh[0] = () -> fillList(body, name, refresh[0]);
    String[] labels = {"🕘 कॉल लॉग से", "👤 संपर्क से", "⌨️ नंबर लिखें"};
    for (int i = 0; i < 3; i++) {
      final int k = i;
      TextView b = pillButton(labels[i], accent, tint, v -> {
        if (k == 0) pickFromCallLog(name, refresh[0]);
        else if (k == 1) pickFromContacts(name, refresh[0]);
        else addDialog(name, refresh[0]);
      });
      b.setTextSize(12);
      LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
      lp.setMargins(dp(3), 0, dp(3), 0);
      adds.addView(b, lp);
    }
    root.addView(adds);
    root.addView(sc, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    refresh[0].run();
    dlg.setContentView(root);
    dlg.setOnDismissListener(d -> { onShown(); renderCheck(); });
    dlg.show();
  }

  private void fillList(final LinearLayout body, final String name, final Runnable refresh) {
    body.removeAllViews();
    final boolean block = "block".equals(name);
    List<String> nums = new ArrayList<>(Spam.list(a, name));
    Collections.sort(nums);
    LinearLayout c = new LinearLayout(a);
    c.setOrientation(VERTICAL);
    c.setBackground(Ui.card(a));
    c.setPadding(dp(14), dp(6), dp(14), dp(6));
    body.addView(c);
    TextView head = Ui.text(a, nums.size() + " नंबर", 13, Ui.MUTED);
    head.setPadding(0, dp(6), 0, dp(6));
    c.addView(head);
    if (nums.isEmpty()) {
      TextView e = Ui.text(a, block ? "ब्लॉक लिस्ट खाली है। ऊपर से नंबर जोड़ें।" : "अनुमति लिस्ट खाली है। ज़रूरी नंबर (जैसे डिलीवरी, बैंक) ऊपर से जोड़ें।", 14, Ui.MUTED);
      e.setPadding(0, dp(12), 0, dp(14));
      c.addView(e);
    }
    for (final String n : nums) {
      c.addView(divider());
      LinearLayout row = new LinearLayout(a);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(10), 0, dp(10));
      LinearLayout tt = new LinearLayout(a);
      tt.setOrientation(VERTICAL);
      tt.addView(Ui.text(a, (block ? "🚫 " : "✅ ") + n, 15, Ui.INK));
      String who = Spam.contactName(a, n);
      if (who != null) tt.addView(Ui.text(a, who, 12, Ui.MUTED));
      row.addView(tt, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
      row.addView(pillButton("✖ हटाएँ", Ui.MUTED, Ui.BG, v -> {
        Spam.removeFrom(a, name, n);
        Toast.makeText(a, n + " हटाया गया", Toast.LENGTH_SHORT).show();
        refresh.run();
      }));
      c.addView(row);
    }
  }

  private void addNumber(String name, String raw, Runnable refresh) {
    if (raw == null || raw.trim().isEmpty()) return;
    Spam.addTo(a, name, raw);
    Toast.makeText(a, ("block".equals(name) ? "🚫 ब्लॉक लिस्ट में जोड़ा: " : "✅ अनुमति लिस्ट में जोड़ा: ") + Spam.norm(raw), Toast.LENGTH_SHORT).show();
    refresh.run();
  }

  private void addDialog(final String name, final Runnable refresh) {
    final EditText in = new EditText(a);
    in.setHint("जैसे 9876543210 या +44…");
    in.setInputType(InputType.TYPE_CLASS_PHONE);
    LinearLayout w = new LinearLayout(a);
    w.setPadding(dp(20), dp(10), dp(20), 0);
    w.addView(in, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(a).setTitle("block".equals(name) ? "🚫 ब्लॉक करने के लिए नंबर" : "✅ हमेशा आने दें — नंबर").setView(w)
        .setPositiveButton("जोड़ें", (d, x) -> addNumber(name, in.getText().toString().trim(), refresh))
        .setNegativeButton("रद्द", null).show();
  }

  private void pickFromCallLog(final String name, final Runnable refresh) {
    if (!Phone.has(a, Manifest.permission.READ_CALL_LOG)) {
      Toast.makeText(a, "कॉल लॉग देखने के लिए 'Call logs' अनुमति दें", Toast.LENGTH_LONG).show();
      Phone.askPhonePerms(a); return;
    }
    new Thread(() -> {
      List<String[]> rec = PhoneView.readRecents(a);
      final List<String> labels = new ArrayList<>(), nums = new ArrayList<>();
      Set<String> seen = new HashSet<>();
      SimpleDateFormat f = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
      for (String[] r : rec) {
        if (r[0].isEmpty() || !seen.add(Spam.norm(r[0]))) continue;
        String when = "";
        try { when = f.format(new Date(Long.parseLong(r[3]))); } catch (Exception ignored) { }
        labels.add((r[1].isEmpty() ? r[0] : r[1] + " — " + r[0]) + "\n" + when);
        nums.add(r[0]);
        if (nums.size() >= 150) break;
      }
      h.post(() -> picker("🕘 कॉल लॉग से चुनें", labels, nums, name, refresh));
    }).start();
  }

  private void pickFromContacts(final String name, final Runnable refresh) {
    if (!Spam.canReadContacts(a)) {
      Toast.makeText(a, "संपर्क देखने के लिए 'Contacts' अनुमति दें", Toast.LENGTH_LONG).show();
      askContacts(); return;
    }
    new Thread(() -> {
      List<String[]> cs = PhoneView.readContacts(a);
      final List<String> labels = new ArrayList<>(), nums = new ArrayList<>();
      for (String[] r : cs) { labels.add(r[1] + " — " + r[0]); nums.add(r[0]); }
      h.post(() -> picker("👤 संपर्क से चुनें", labels, nums, name, refresh));
    }).start();
  }

  /** Searchable pick list; the label text always contains the number. */
  private void picker(String title, final List<String> labels, final List<String> nums, final String name, final Runnable refresh) {
    if (labels.isEmpty()) { Toast.makeText(a, "कुछ नहीं मिला", Toast.LENGTH_SHORT).show(); return; }
    LinearLayout box = new LinearLayout(a);
    box.setOrientation(VERTICAL);
    box.setPadding(dp(16), dp(6), dp(16), 0);
    EditText q = new EditText(a);
    q.setHint("🔎 खोजें…");
    q.setSingleLine(true);
    box.addView(q);
    ListView lv = new ListView(a);
    final ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, new ArrayList<>(labels));
    lv.setAdapter(ad);
    box.addView(lv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));
    final AlertDialog dlg = new AlertDialog.Builder(a).setTitle(title).setView(box).setNegativeButton("बंद करें", null).create();
    q.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
      @Override public void onTextChanged(CharSequence s, int x, int y, int z) { ad.getFilter().filter(s); }
      @Override public void afterTextChanged(Editable e) { }
    });
    lv.setOnItemClickListener((p, v, pos, id) -> {
      String label = ad.getItem(pos);
      int k = labels.indexOf(label);
      if (k >= 0) addNumber(name, nums.get(k), refresh);
      dlg.dismiss();
    });
    dlg.show();
  }
}
