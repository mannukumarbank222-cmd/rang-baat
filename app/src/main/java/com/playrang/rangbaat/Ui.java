package com.playrang.rangbaat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

final class Ui {
  static final int PURPLE = Color.parseColor("#6A1B9A");
  static final int PINK = Color.parseColor("#E91E63");
  static final int GREEN = Color.parseColor("#2E7D32");
  static final int RED = Color.parseColor("#C62828");

  static int dp(Context c, float v) {
    return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
  }

  static GradientDrawable round(Context c, int color, float radiusDp) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(c, radiusDp));
    return g;
  }

  static Button button(Context c, String text, int color) {
    Button b = new Button(c);
    b.setText(text);
    b.setAllCaps(false);
    b.setTextColor(Color.WHITE);
    b.setTextSize(16);
    b.setMinHeight(dp(c, 48));
    b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
    b.setBackground(round(c, color, 24));
    return b;
  }

  static TextView text(Context c, String s, float sp, int color) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(sp);
    t.setTextColor(color);
    return t;
  }

  static TextView header(Context c, String s) {
    TextView t = text(c, s, 20, Color.WHITE);
    t.setBackgroundColor(PURPLE);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
    t.setMinHeight(dp(c, 56));
    return t;
  }

  interface OnPick { void pick(int k); }

  /** Bottom navigation bar (Chat | Phone | Protection), added to the end of {@code parent}. */
  static TextView[] bottomNav(Context c, android.widget.LinearLayout parent, String[] names, OnPick l) {
    android.widget.LinearLayout bar = new android.widget.LinearLayout(c);
    bar.setBackgroundColor(Color.WHITE);
    bar.setElevation(dp(c, 8));
    TextView[] out = new TextView[names.length];
    for (int i = 0; i < names.length; i++) {
      final int k = i;
      TextView t = text(c, names[i], 15, PURPLE);
      t.setGravity(Gravity.CENTER);
      t.setMinHeight(dp(c, 56));
      t.setOnClickListener(v -> l.pick(k));
      out[i] = t;
      bar.addView(t, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }
    parent.addView(bar, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
    return out;
  }

  static void markNav(TextView[] nav, int k) {
    for (int i = 0; i < nav.length; i++) {
      nav[i].setAlpha(i == k ? 1f : 0.55f);
      nav[i].setBackgroundColor(i == k ? Color.parseColor("#EDE7F6") : Color.WHITE);
      nav[i].setTypeface(null, i == k ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }
  }

  /** Same chat id for both people, sorted uids joined by "_". */
  static String chatId(String a, String b) {
    return a.compareTo(b) < 0 ? a + "_" + b : b + "_" + a;
  }

  private Ui() {}
}
