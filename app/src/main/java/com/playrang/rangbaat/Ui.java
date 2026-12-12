package com.playrang.rangbaat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

final class Ui {
  // v1.4 palette (Material 3 style)
  static final int PURPLE = Color.parseColor("#5E239D");      // primary: Deep Royal Purple
  static final int PURPLE_SOFT = Color.parseColor("#EFE7F9"); // pill / tint
  static final int SAFE = Color.parseColor("#10B981");        // Emerald
  static final int SAFE_BG = Color.parseColor("#ECFDF5");
  static final int DANGER = Color.parseColor("#EF4444");      // Soft Crimson
  static final int DANGER_BG = Color.parseColor("#FEF2F2");
  static final int AMBER = Color.parseColor("#B45309");
  static final int AMBER_BG = Color.parseColor("#FFFBEB");
  static final int BG = Color.parseColor("#F8FAFC");
  static final int BORDER = Color.parseColor("#E2E8F0");
  static final int INK = Color.parseColor("#0F172A");
  static final int MUTED = Color.parseColor("#64748B");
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

  /** White card, 1dp subtle border, 16dp corners. */
  static GradientDrawable card(Context c) { return card(c, Color.WHITE, BORDER); }

  static GradientDrawable card(Context c, int fill, int stroke) {
    GradientDrawable g = round(c, fill, 16);
    g.setStroke(Math.max(1, dp(c, 1)), stroke);
    return g;
  }

  /** Small rounded badge (e.g. "+60 अंक"). */
  static TextView badge(Context c, String s, int fg, int bg) {
    TextView t = text(c, s, 11, fg);
    t.setBackground(round(c, bg, 10));
    t.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
    t.setTypeface(null, android.graphics.Typeface.BOLD);
    return t;
  }

  /** Purple/green switch colours used everywhere on the protection screen. */
  static void tintSwitch(android.widget.Switch sw) {
    if (android.os.Build.VERSION.SDK_INT < 23) return;
    int[][] st = {{android.R.attr.state_checked}, {}};
    sw.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{PURPLE, Color.parseColor("#F1F5F9")}));
    sw.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{SAFE, Color.parseColor("#CBD5E1")}));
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

  /** Bottom navigation bar (Chat | Phone | Protection), added to the end of {@code parent}. Active tab gets a soft-purple pill. */
  static TextView[] bottomNav(Context c, android.widget.LinearLayout parent, String[] names, OnPick l) {
    android.widget.LinearLayout bar = new android.widget.LinearLayout(c);
    bar.setBackgroundColor(Color.WHITE);
    bar.setElevation(dp(c, 8));
    bar.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
    TextView[] out = new TextView[names.length];
    for (int i = 0; i < names.length; i++) {
      final int k = i;
      android.widget.FrameLayout cell = new android.widget.FrameLayout(c);
      cell.setMinimumHeight(dp(c, 52));
      cell.setOnClickListener(v -> l.pick(k));
      TextView t = text(c, names[i], 14, MUTED);
      t.setGravity(Gravity.CENTER);
      t.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
      t.setOnClickListener(v -> l.pick(k));
      cell.addView(t, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
          android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
      out[i] = t;
      bar.addView(cell, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }
    android.view.View line = new android.view.View(c);
    line.setBackgroundColor(BORDER);
    parent.addView(line, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
    parent.addView(bar, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
    return out;
  }

  static void markNav(TextView[] nav, int k) {
    for (int i = 0; i < nav.length; i++) {
      boolean on = i == k;
      nav[i].setTextColor(on ? PURPLE : MUTED);
      nav[i].setBackground(on ? round(nav[i].getContext(), PURPLE_SOFT, 20) : null);
      nav[i].setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }
  }

  /** Same chat id for both people, sorted uids joined by "_". */
  static String chatId(String a, String b) {
    return a.compareTo(b) < 0 ? a + "_" + b : b + "_" + a;
  }

  private Ui() {}
}
