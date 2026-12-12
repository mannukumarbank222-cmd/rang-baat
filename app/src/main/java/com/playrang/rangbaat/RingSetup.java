package com.playrang.rangbaat;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v1.5: "कॉल की घंटी सेटअप" — a checklist of the phone settings an internet-call app needs so an incoming
 * Rang Baat call can ring and open full screen while the app is closed / the phone is locked.
 */
final class RingSetup {
  static boolean reopen;   // MainActivity re-shows the list when the user comes back from a settings page

  private RingSetup() {}

  private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ringsetup", Context.MODE_PRIVATE); }

  static boolean isXiaomi() {
    String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
    return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
  }

  static boolean notifOk(Context c) {
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    return nm == null || nm.areNotificationsEnabled();
  }

  static boolean fullScreenOk(Context c) {
    if (Build.VERSION.SDK_INT < 34) return true;
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    try { return nm == null || nm.canUseFullScreenIntent(); } catch (Exception e) { return true; }
  }

  static boolean batteryOk(Context c) {
    PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
    try { return pm == null || pm.isIgnoringBatteryOptimizations(c.getPackageName()); } catch (Exception e) { return true; }
  }

  static boolean overlayOk(Context c) {
    try { return Settings.canDrawOverlays(c); } catch (Exception e) { return true; }
  }

  /** Shown automatically: the first time after v1.5 login, then at most weekly while something important is missing. */
  static void maybeShow(Activity a) {
    SharedPreferences p = prefs(a);
    long last = p.getLong("shown", 0);
    boolean missing = !notifOk(a) || !fullScreenOk(a) || !batteryOk(a);
    if (last == 0 || (missing && System.currentTimeMillis() - last > 7L * 24 * 3600_000)) {
      p.edit().putLong("shown", System.currentTimeMillis()).apply();
      a.getWindow().getDecorView().postDelayed(() -> { if (!a.isFinishing()) show(a); }, 1200);
    }
  }

  static void show(final Activity a) {
    final List<String> labels = new ArrayList<>();
    final List<Runnable> acts = new ArrayList<>();
    labels.add((notifOk(a) ? "✅ " : "⚠️ ") + "नोटिफ़िकेशन चालू करें");
    acts.add(() -> openNotif(a));
    if (Build.VERSION.SDK_INT >= 34) {
      labels.add((fullScreenOk(a) ? "✅ " : "⚠️ ") + "पूरी स्क्रीन पर कॉल दिखाएँ (Full screen)");
      acts.add(() -> go(a, new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + a.getPackageName()))));
    }
    labels.add((batteryOk(a) ? "✅ " : "⚠️ ") + "बैटरी पाबंदी हटाएँ (No restrictions)");
    acts.add(() -> askBattery(a));
    labels.add((overlayOk(a) ? "✅ " : "⚠️ ") + "दूसरे ऐप के ऊपर दिखाएँ (Display over other apps)");
    acts.add(() -> go(a, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.getPackageName()))));
    if (isXiaomi()) {
      labels.add("🔁 Xiaomi/Redmi: Autostart चालू करें");
      acts.add(() -> miuiAutostart(a));
      labels.add("🔒 Xiaomi/Redmi: लॉक स्क्रीन पर दिखाएँ + बैकग्राउंड में पॉप-अप विंडो");
      acts.add(() -> miuiOtherPerms(a));
    }
    labels.add("📱 ऐप की पूरी सेटिंग खोलें");
    acts.add(() -> go(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()))));

    String msg = "ऐप बंद हो या फ़ोन लॉक हो, तब भी दोस्त की Rang Baat कॉल पर WhatsApp की तरह घंटी बजे और पूरी स्क्रीन पर कॉल दिखे — इसके लिए ये सेटिंग चालू करें। ⚠️ वाली लाइन दबाएँ।";
    if (isXiaomi()) msg += "\n\nXiaomi/Redmi फ़ोन: Autostart चालू करें, और 'Other permissions' में 'Show on lock screen' व 'Display pop-up windows while running in the background' को Allow करें। बैटरी सेवर में Rang Baat को 'No restrictions' रखें।";
    android.widget.LinearLayout top = new android.widget.LinearLayout(a);
    top.setOrientation(android.widget.LinearLayout.VERTICAL);
    int p = Ui.dp(a, 22);
    top.setPadding(p, Ui.dp(a, 18), p, Ui.dp(a, 6));
    android.widget.TextView t = Ui.text(a, "🔔 कॉल की घंटी सेटअप", 20, Ui.INK);
    t.setTypeface(null, android.graphics.Typeface.BOLD);
    android.widget.TextView head = Ui.text(a, msg, 14, Ui.MUTED);
    head.setPadding(0, Ui.dp(a, 8), 0, 0);
    top.addView(t); top.addView(head);
    try {
      new AlertDialog.Builder(a).setCustomTitle(top)
          .setItems(labels.toArray(new String[0]), (d, w) -> { reopen = true; acts.get(w).run(); })
          .setNegativeButton("बंद करें", null).show();
    } catch (Exception ignored) { }
  }

  private static void openNotif(Activity a) {
    Intent i = Build.VERSION.SDK_INT >= 26
        ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName())
        : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()));
    go(a, i);
  }

  @android.annotation.SuppressLint("BatteryLife")
  private static void askBattery(Activity a) {
    new AlertDialog.Builder(a).setTitle("🔋 बैटरी पाबंदी हटाएँ")
        .setMessage("फ़ोन बैटरी बचाने के लिए बंद ऐप का इंटरनेट रोक देता है, इसलिए ऐप बंद होने पर दोस्त की कॉल की घंटी नहीं बजती। अगली स्क्रीन पर 'Allow / अनुमति दें' दबाएँ — Rang Baat बहुत कम बैटरी लेता है।")
        .setPositiveButton("आगे बढ़ें", (d, w) -> {
          try {
            a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.getPackageName())));
          } catch (Exception e) {
            go(a, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
          }
        }).setNegativeButton("रद्द", null).show();
  }

  private static void miuiAutostart(Activity a) {
    Intent i = new Intent().setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"));
    if (!tryStart(a, i)) {
      Toast.makeText(a, "Settings → Apps → Manage apps → Rang Baat → Autostart चालू करें", Toast.LENGTH_LONG).show();
      go(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    } else Toast.makeText(a, "लिस्ट में Rang Baat का Autostart चालू करें", Toast.LENGTH_LONG).show();
  }

  private static void miuiOtherPerms(Activity a) {
    Intent i = new Intent("miui.intent.action.APP_PERM_EDITOR")
        .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
        .putExtra("extra_pkgname", a.getPackageName());
    if (!tryStart(a, i)) {
      Intent j = new Intent("miui.intent.action.APP_PERM_EDITOR")
          .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
          .putExtra("extra_pkgname", a.getPackageName());
      if (!tryStart(a, j)) go(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    }
    Toast.makeText(a, "'Show on lock screen' और 'Display pop-up windows while running in the background' को Allow करें", Toast.LENGTH_LONG).show();
  }

  private static boolean tryStart(Activity a, Intent i) {
    try { a.startActivity(i); return true; } catch (Exception e) { return false; }
  }

  private static void go(Activity a, Intent i) {
    if (!tryStart(a, i)) {
      tryStart(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    }
  }
}
