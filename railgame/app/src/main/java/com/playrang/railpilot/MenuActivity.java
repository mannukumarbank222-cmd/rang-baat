package com.playrang.railpilot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MenuActivity extends Activity {
  @Override protected void onResume() { super.onResume(); build(); }

  private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

  private Button btn(String t, int color) {
    Button b = new Button(this);
    b.setText(t); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setTextSize(17);
    GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(14)); b.setBackground(g);
    b.setPadding(dp(16), dp(10), dp(16), dp(10));
    return b;
  }

  private void build() {
    SharedPreferences sp = getSharedPreferences("rail", MODE_PRIVATE);
    int saved = Math.min(sp.getInt("station", 0), Route.S.length - 2);
    int score = sp.getInt("score", 0);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.HORIZONTAL);
    GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0D1B3D, 0xFF3A1C5C});
    root.setBackground(bg);
    int p = dp(18);
    root.setPadding(p, p, p, p);

    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    left.setGravity(Gravity.CENTER_VERTICAL);
    TextView t = new TextView(this);
    t.setText("🚆 रेल पायलट");
    t.setTextColor(0xFFFFC107); t.setTextSize(34); t.setTypeface(Typeface.DEFAULT_BOLD);
    left.addView(t);
    TextView sub = new TextView(this);
    sub.setText("15909 अवध असम एक्सप्रेस\nबरौनी जंक्शन → बठिंडा जंक्शन • 1449 km • 45 स्टेशन\nआप हैं लोको पायलट!");
    sub.setTextColor(Color.WHITE); sub.setTextSize(16);
    sub.setPadding(0, dp(6), 0, dp(14));
    left.addView(sub);

    Button go = btn(saved == 0 ? "▶  ड्यूटी शुरू करें (बरौनी से)" : "▶  जारी रखें: " + Route.S[saved].hi + "  (⭐ " + score + ")", 0xFF2E7D32);
    final int from = saved;
    go.setOnClickListener(v -> play(from));
    left.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

    Button how = btn("❓  कैसे चलाएँ", 0xFF455A64);
    how.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("लोको पायलट की ट्रेनिंग")
        .setMessage("• बाएँ लीवर = पावर (0 से 8 नॉच)। ऊपर खींचें = तेज़।\n"
            + "• दाएँ लीवर = ब्रेक। नीचे खींचें = ज़्यादा ब्रेक, सबसे नीचे लाल हिस्सा = आपात ब्रेक।\n"
            + "• गार्ड की हरी झंडी के बाद ही चलें।\n"
            + "• सिग्नल: हरा = चलो, डबल पीला = सावधान, पीला = अगला सिग्नल लाल हो सकता है, लाल = रुको। लाल पार किया तो ड्यूटी खत्म!\n"
            + "• गोल लाल बोर्ड = गति सीमा। पुल और कॉशन ऑर्डर पर धीमे चलें, वरना कवच ब्रेक लगा देगा।\n"
            + "• पीली लाइन वाले प्लेटफॉर्म पर, इंजन को स्टेशन के बोर्ड के आगे सही जगह रोकें। जितना सही रोकेंगे, उतने ज़्यादा अंक।\n"
            + "• VCD: चलते समय बीच-बीच में बजर बजेगा, VCD बटन दबाइए वरना इमरजेंसी ब्रेक लगेगा।\n"
            + "• 📯 हॉर्न दबाए रखें। ⏩ से समय तेज़ (x2, x4, x8)।\n"
            + "• 📷 कैमरा बटन से 10 कैमरे: कैब, इंजन के ऊपर, ड्रोन, बायाँ, दायाँ, पहिया, यात्री खिड़की, जनरल गेट, गार्ड और प्लेटफॉर्म। स्क्रीन पर उंगली घुमाकर चारों तरफ देखें।\n"
            + "• समय सारणी असली है — समय पर पहुँचने पर बोनस।\n\n"
            + "आवाज़ (हिंदी/पंजाबी announcement) के लिए फोन में Google Text-to-Speech की हिंदी आवाज़ होनी चाहिए।")
        .setPositiveButton("समझ गया", null).show());
    LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
    hp.topMargin = dp(10);
    left.addView(how, hp);

    Button reset = btn("↺  नई ड्यूटी (स्कोर 0 से)", 0xFF6D4C41);
    reset.setOnClickListener(v -> { sp.edit().putInt("station", 0).putInt("score", 0).apply(); build(); });
    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
    rp.topMargin = dp(10);
    left.addView(reset, rp);

    root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f));

    // station list: start from any station
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    TextView h = new TextView(this);
    h.setText("किसी भी स्टेशन से शुरू करें:");
    h.setTextColor(0xFFFFE082); h.setTextSize(15); h.setPadding(0, 0, 0, dp(6));
    list.addView(h);
    for (int i = 0; i < Route.S.length - 1; i++) {
      final int k = i;
      Route.St st = Route.S[i];
      TextView row = new TextView(this);
      row.setText(Route.hhmm(st.dep) + "   " + st.hi + "  (" + st.code + ")   " + (int) st.km + " km");
      row.setTextColor(i == saved ? 0xFFFFC107 : Color.WHITE); row.setTextSize(15);
      row.setPadding(dp(10), dp(10), dp(10), dp(10));
      GradientDrawable g = new GradientDrawable(); g.setColor(0x33FFFFFF); g.setCornerRadius(dp(10)); row.setBackground(g);
      row.setOnClickListener(v -> play(k));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.bottomMargin = dp(6);
      list.addView(row, lp);
    }
    ScrollView sv = new ScrollView(this);
    sv.addView(list);
    LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    sl.leftMargin = dp(18);
    root.addView(sv, sl);
    setContentView(root);
  }

  private void play(int from) {
    SharedPreferences sp = getSharedPreferences("rail", MODE_PRIVATE);
    if (from != sp.getInt("station", 0)) sp.edit().putInt("station", from).putInt("score", 0).apply();
    Intent i = new Intent(this, GameActivity.class);
    i.putExtra("start", from);
    startActivity(i);
  }
}
