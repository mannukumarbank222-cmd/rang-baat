package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import java.util.List;
import java.util.Locale;

/** "🛡 सुरक्षा" section: spam/unknown-call blocking settings, lists and the blocked-calls log. */
class ProtectView extends ScrollView {
  private final Activity a;
  private final LinearLayout col;
  private final SimpleDateFormat fmt = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());

  ProtectView(Activity a) {
    super(a);
    this.a = a;
    col = new LinearLayout(a);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(dp(14), dp(12), dp(14), dp(24));
    addView(col);
    onShown();
  }

  private int dp(float v) { return Ui.dp(a, v); }

  private LinearLayout card() {
    LinearLayout c = new LinearLayout(a);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setBackground(Ui.round(a, Color.WHITE, 16));
    c.setPadding(dp(14), dp(12), dp(14), dp(12));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, dp(6), 0, dp(6));
    col.addView(c, lp);
    return c;
  }

  private TextView small(String s, int color) {
    TextView t = Ui.text(a, s, 13, color);
    t.setPadding(0, dp(2), 0, dp(2));
    return t;
  }

  private void addButton(LinearLayout parent, String s, int color, View.OnClickListener l) {
    android.widget.Button b = Ui.button(a, s, color);
    b.setTextSize(14);
    b.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
    lp.setMargins(0, dp(6), 0, 0);
    parent.addView(b, lp);
  }

  /** Rebuilds everything (cheap; called on show/resume). */
  void onShown() {
    col.removeAllViews();
    SpamCloud.sync(a, false);
    boolean screener = Phone.isScreener(a), dialer = Phone.isDefaultDialer(a);
    boolean on = Spam.get(a, Spam.ON);

    LinearLayout s = card();
    TextView t = Ui.text(a, "🛡 कॉल सुरक्षा (Call Protection)", 19, Ui.PURPLE);
    s.addView(t);
    s.addView(small("स्पैम, फ्रॉड और अनजान कॉल बिना उठाए अपने-आप कट जाती हैं — कोई बॉट बात नहीं करता, फ़ोन बजता भी नहीं।", Color.DKGRAY));
    boolean working = screener && on;
    TextView st = Ui.text(a, working ? "✅ सुरक्षा चालू है" : (!screener ? "❌ सुरक्षा अभी काम नहीं कर रही" : "⏸ सुरक्षा बंद है (नीचे स्विच)"), 16,
        working ? Ui.GREEN : Ui.RED);
    st.setPadding(0, dp(8), 0, dp(2));
    s.addView(st);
    s.addView(small("Caller ID और स्पैम ऐप: " + (screener ? "✅ Rang Baat" : "❌ नहीं"), Color.DKGRAY));
    s.addView(small("डिफ़ॉल्ट फ़ोन ऐप: " + (dialer ? "✅ Rang Baat" : "❌ नहीं (ज़रूरी नहीं, पर बेहतर)"), Color.DKGRAY));
    s.addView(small("अब तक रोकी गई कॉल: " + Spam.prefs(a).getInt("count", 0), Color.DKGRAY));
    if (!screener) addButton(s, android.os.Build.VERSION.SDK_INT >= 29 ? "🛡 सुरक्षा चालू करें (Caller ID & spam ऐप बनाएँ)" : "🛡 सुरक्षा चालू करें (डिफ़ॉल्ट फ़ोन ऐप बनाएँ)", Ui.PINK, v -> Phone.requestScreener(a));
    if (!dialer) addButton(s, "📲 डिफ़ॉल्ट फ़ोन ऐप बनाएँ", Ui.PURPLE, v -> Phone.requestDialer(a));
    if (!Spam.canReadContacts(a)) {
      s.addView(small("⚠️ 'Contacts' अनुमति नहीं है — इसलिए 'संपर्क में नहीं' वाला नियम काम नहीं करेगा।", Ui.RED));
      addButton(s, "👤 Contacts अनुमति दें", Color.parseColor("#1565C0"), v -> {
        if (android.os.Build.VERSION.SDK_INT >= 23) a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, Phone.RC_PHONE_PERMS);
      });
    }

    LinearLayout r = card();
    r.addView(Ui.text(a, "⚙️ क्या रोकना है (Rules)", 17, Ui.PURPLE));
    toggle(r, Spam.ON, "सुरक्षा चालू (Protection on)", "सब नियम इसी से चालू/बंद");
    toggle(r, Spam.HIDDEN, "छिपे/प्राइवेट नंबर रोकें", "Hidden / Private number");
    toggle(r, Spam.TELE, "140 टेलीमार्केटिंग नंबर रोकें", "140xxxxxxx प्रचार कॉल (TRAI सीरीज़)");
    toggle(r, Spam.INTL, "विदेशी नंबर रोकें", "+91 के अलावा सब (International)");
    toggle(r, Spam.ODD, "अजीब लंबाई वाले नंबर पर शक", "10 अंक से कम/ज़्यादा (अकेले नहीं रोकता)");
    toggle(r, Spam.REPEAT, "बार-बार कॉल पर शक", "15 मिनट में 3+ बार (अकेले नहीं रोकता)");
    toggle(r, Spam.CLOUD, "Rang Baat यूज़र्स की स्पैम लिस्ट", "3+ यूज़र्स ने रिपोर्ट किया हो");
    toggle(r, Spam.UNKNOWN, "सिर्फ़ संपर्क वाले ही कॉल करें", "जो संपर्क में नहीं, सब रोकें (सख़्त)");
    r.addView(small("स्मार्ट स्कोर: हर नियम कुछ अंक जोड़ता है, " + Spam.LIMIT + "+ अंक पर कॉल कटती है। आपके संपर्क और ✅ अनुमति लिस्ट वाले कभी नहीं रुकते। यह Truecaller जैसा बड़ा डेटाबेस नहीं है — सिर्फ़ ये नियम और Rang Baat यूज़र्स की रिपोर्ट।", Color.GRAY));

    LinearLayout l = card();
    l.addView(Ui.text(a, "📋 लिस्ट", 17, Ui.PURPLE));
    addButton(l, "🚫 ब्लॉक लिस्ट (" + Spam.list(a, "block").size() + ")", Ui.RED, v -> listDialog("block"));
    addButton(l, "✅ अनुमति लिस्ट — हमेशा आने दें (" + Spam.list(a, "allow").size() + ")", Ui.GREEN, v -> listDialog("allow"));
    addButton(l, "🔎 कोई नंबर जाँचें", Color.parseColor("#1565C0"), v -> testDialog());

    LinearLayout g = card();
    LinearLayout head = new LinearLayout(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(Ui.text(a, "🚫 रोकी गई कॉल", 17, Ui.PURPLE), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    TextView clr = Ui.text(a, "सब हटाएँ", 13, Ui.PINK);
    clr.setPadding(dp(8), dp(6), dp(8), dp(6));
    clr.setOnClickListener(v -> new AlertDialog.Builder(a).setMessage("रोकी गई कॉल की पूरी लिस्ट हटाएँ?")
        .setPositiveButton("हटाएँ", (d, w) -> { Spam.clearLog(a); onShown(); }).setNegativeButton("रद्द", null).show());
    head.addView(clr);
    g.addView(head);
    JSONArray items = Spam.logItems(a);
    if (items.length() == 0) g.addView(small("अभी तक कोई कॉल नहीं रोकी गई।", Color.GRAY));
    for (int i = 0; i < items.length() && i < 100; i++) {
      final JSONObject o = items.optJSONObject(i);
      if (o == null) continue;
      LinearLayout row = new LinearLayout(a);
      row.setOrientation(LinearLayout.VERTICAL);
      row.setPadding(0, dp(8), 0, dp(8));
      row.addView(Ui.text(a, "📵 " + o.optString("n") + "   · स्कोर " + o.optInt("s"), 15, Color.BLACK));
      row.addView(small(fmt.format(new Date(o.optLong("t"))) + " — " + o.optString("why"), Color.GRAY));
      row.setOnClickListener(v -> logMenu(o));
      g.addView(row);
    }
    if (items.length() > 0) g.addView(small("किसी पर दबाएँ: अनब्लॉक, वापस कॉल या रिपोर्ट।", Color.GRAY));
  }

  private void toggle(LinearLayout parent, final String key, String label, String hint) {
    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(6), 0, dp(6));
    LinearLayout txt = new LinearLayout(a);
    txt.setOrientation(LinearLayout.VERTICAL);
    txt.addView(Ui.text(a, label, 15, Color.BLACK));
    txt.addView(Ui.text(a, hint, 12, Color.GRAY));
    row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    Switch sw = new Switch(a);
    sw.setChecked(Spam.get(a, key));
    sw.setOnCheckedChangeListener((b, v) -> {
      Spam.set(a, key, v);
      if (Spam.UNKNOWN.equals(key) && v) Toast.makeText(a, "अब सिर्फ़ संपर्क और अनुमति लिस्ट वाले ही कॉल कर पाएँगे", Toast.LENGTH_LONG).show();
      if (Spam.CLOUD.equals(key) && v) SpamCloud.sync(a, true);
      if (Spam.ON.equals(key)) onShown();
    });
    row.addView(sw);
    parent.addView(row);
  }

  private void logMenu(final JSONObject o) {
    final String n = o.optString("n");
    final boolean hidden = n.isEmpty() || n.startsWith("छिपा");
    List<String> items = new ArrayList<>();
    items.add("✅ अनब्लॉक करें (हमेशा आने दें)");
    items.add("📞 वापस कॉल करें");
    items.add("⚠️ स्पैम रिपोर्ट करें");
    items.add("🗑 लॉग से हटाएँ");
    new AlertDialog.Builder(a).setTitle(n).setItems(items.toArray(new String[0]), (d, w) -> {
      if (w == 3) { Spam.removeLog(a, o.optLong("t")); onShown(); return; }
      if (hidden) { Toast.makeText(a, "छिपे नंबर पर यह नहीं हो सकता। 'छिपे नंबर रोकें' नियम बंद करें।", Toast.LENGTH_LONG).show(); return; }
      if (w == 0) { Spam.addTo(a, "allow", n); Toast.makeText(a, "✅ " + n + " अब कभी नहीं रुकेगा", Toast.LENGTH_SHORT).show(); onShown(); }
      else if (w == 1) Phone.call(a, n);
      else SpamCloud.report(a, n);
    }).show();
  }

  private void listDialog(final String name) {
    final List<String> nums = new ArrayList<>(Spam.list(a, name));
    Collections.sort(nums);
    String[] arr = nums.isEmpty() ? new String[]{"(खाली)"} : new String[nums.size()];
    for (int i = 0; i < nums.size(); i++) arr[i] = (name.equals("block") ? "🚫 " : "✅ ") + nums.get(i) + "   ✖";
    new AlertDialog.Builder(a).setTitle(name.equals("block") ? "🚫 ब्लॉक लिस्ट (दबाकर हटाएँ)" : "✅ अनुमति लिस्ट (दबाकर हटाएँ)")
        .setItems(arr, (d, w) -> {
          if (nums.isEmpty()) return;
          Spam.removeFrom(a, name, nums.get(w));
          Toast.makeText(a, nums.get(w) + " हटाया गया", Toast.LENGTH_SHORT).show();
          onShown();
        })
        .setPositiveButton("➕ नंबर जोड़ें", (d, w) -> addDialog(name))
        .setNegativeButton("बंद करें", null).show();
  }

  private EditText numberInput() {
    EditText in = new EditText(a);
    in.setHint("जैसे 9876543210 या +44…");
    in.setInputType(InputType.TYPE_CLASS_PHONE);
    return in;
  }

  private View wrap(View v) {
    LinearLayout w = new LinearLayout(a);
    w.setPadding(dp(20), dp(10), dp(20), 0);
    w.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    return w;
  }

  private void addDialog(final String name) {
    final EditText in = numberInput();
    new AlertDialog.Builder(a).setTitle(name.equals("block") ? "🚫 ब्लॉक करने के लिए नंबर" : "✅ हमेशा आने दें — नंबर").setView(wrap(in))
        .setPositiveButton("जोड़ें", (d, w) -> {
          String n = in.getText().toString().trim();
          if (n.isEmpty()) return;
          Spam.addTo(a, name, n);
          onShown();
        }).setNegativeButton("रद्द", null).show();
  }

  private void testDialog() {
    final EditText in = numberInput();
    new AlertDialog.Builder(a).setTitle("🔎 नंबर जाँचें").setView(wrap(in))
        .setPositiveButton("जाँचें", (d, w) -> {
          String n = in.getText().toString().trim();
          if (n.isEmpty()) return;
          Spam.Verdict v = Spam.check(a, n, false, false, false);
          new AlertDialog.Builder(a).setTitle(v.block ? "🚫 यह कॉल रोकी जाएगी" : "✅ यह कॉल आने दी जाएगी")
              .setMessage("नंबर: " + n + "\nस्कोर: " + v.score + " / 100 (" + Spam.LIMIT + "+ पर रोक)\n\nकारण: " + v.reasons())
              .setPositiveButton("ठीक है", null).show();
        }).setNegativeButton("रद्द", null).show();
  }
}
