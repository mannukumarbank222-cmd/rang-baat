package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Helpers for normal SIM calls and the phone-app / spam-app roles. */
final class Phone {
  static final int RC_DIALER = 31, RC_SCREEN = 32, RC_PHONE_PERMS = 33;

  static boolean has(Context c, String perm) {
    return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
  }

  static void askPhonePerms(Activity a) {
    if (Build.VERSION.SDK_INT < 23) return;
    List<String> need = new ArrayList<>();
    for (String p : new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE})
      if (!has(a, p)) need.add(p);
    if (!need.isEmpty()) a.requestPermissions(need.toArray(new String[0]), RC_PHONE_PERMS);
  }

  static boolean isDefaultDialer(Context c) {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager rm = c.getSystemService(RoleManager.class);
        return rm != null && rm.isRoleHeld(RoleManager.ROLE_DIALER);
      }
      TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
      return c.getPackageName().equals(tm.getDefaultDialerPackage());
    } catch (Exception e) { return false; }
  }

  static boolean isScreener(Context c) {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager rm = c.getSystemService(RoleManager.class);
        return rm != null && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
      }
      return isDefaultDialer(c);   // Android 7–9: only the default phone app can screen calls
    } catch (Exception e) { return false; }
  }

  static void requestDialer(Activity a) {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager rm = a.getSystemService(RoleManager.class);
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
          a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), RC_DIALER); return;
        }
      }
      Intent i = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
          .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, a.getPackageName());
      a.startActivityForResult(i, RC_DIALER);
    } catch (Exception e) { openDefaultAppsSettings(a); }
  }

  static void requestScreener(Activity a) {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager rm = a.getSystemService(RoleManager.class);
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
          a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), RC_SCREEN); return;
        }
        openDefaultAppsSettings(a); return;
      }
      requestDialer(a);
    } catch (Exception e) { openDefaultAppsSettings(a); }
  }

  static void openDefaultAppsSettings(Activity a) {
    try { a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)); }
    catch (Exception e) {
      Toast.makeText(a, "Settings → Apps → Default apps में Rang Baat चुनें", Toast.LENGTH_LONG).show();
    }
  }

  @SuppressWarnings("MissingPermission")
  static List<PhoneAccountHandle> simAccounts(Context c) {
    try {
      if (!has(c, Manifest.permission.READ_PHONE_STATE)) return new ArrayList<>();
      TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
      return tm.getCallCapablePhoneAccounts();
    } catch (Exception e) { return new ArrayList<>(); }
  }

  /** Places a normal SIM call. Asks which SIM on dual-SIM phones. */
  static void call(final Activity a, String number) {
    final String n = number == null ? "" : number.trim();
    if (n.isEmpty()) { Toast.makeText(a, "पहले नंबर लिखें", Toast.LENGTH_SHORT).show(); return; }
    if (Spam.outgoingBlocked(a, n)) { showOutBlocked(a, n); return; }
    if (!has(a, Manifest.permission.CALL_PHONE)) {
      Toast.makeText(a, "कॉल करने के लिए 'फ़ोन' अनुमति दें", Toast.LENGTH_LONG).show();
      askPhonePerms(a); return;
    }
    final List<PhoneAccountHandle> sims = simAccounts(a);
    if (sims.size() > 1) {
      TelecomManager tm = (TelecomManager) a.getSystemService(Context.TELECOM_SERVICE);
      String[] labels = new String[sims.size()];
      for (int i = 0; i < sims.size(); i++) {
        String l = "SIM " + (i + 1);
        try { PhoneAccount pa = tm.getPhoneAccount(sims.get(i)); if (pa != null && pa.getLabel() != null) l += " · " + pa.getLabel(); } catch (Exception ignored) { }
        labels[i] = l;
      }
      new AlertDialog.Builder(a).setTitle("📞 " + n + "\nकिस SIM से कॉल करें?")
          .setItems(labels, (d, w) -> place(a, n, sims.get(w))).setNegativeButton("रद्द", null).show();
    } else place(a, n, null);
  }

  @SuppressWarnings("MissingPermission")
  private static void place(Activity a, String n, PhoneAccountHandle sim) {
    Uri u = Uri.fromParts("tel", n, null);
    try {
      if (Build.VERSION.SDK_INT >= 23) {
        TelecomManager tm = (TelecomManager) a.getSystemService(Context.TELECOM_SERVICE);
        Bundle ex = new Bundle();
        if (sim != null) ex.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim);
        tm.placeCall(u, ex);
        return;
      }
    } catch (Exception ignored) { }
    try {
      Intent i = new Intent(Intent.ACTION_CALL, u);
      if (sim != null) i.putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim);
      a.startActivity(i);
    } catch (Exception e) {
      Toast.makeText(a, "कॉल नहीं लगी: " + e.getMessage(), Toast.LENGTH_LONG).show();
    }
  }

  /** v1.4: foreign / longer-than-10-digit numbers can't be called. */
  static void showOutBlocked(Activity a, String n) {
    try {
      new AlertDialog.Builder(a).setTitle("🚫 कॉल नहीं लगेगी: " + n).setMessage(Spam.OUT_MSG)
          .setPositiveButton("ठीक है", null).show();
    } catch (Exception e) { Toast.makeText(a, Spam.OUT_MSG, Toast.LENGTH_LONG).show(); }
  }

  static void sms(Activity a, String n) {
    try { a.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))); } catch (Exception ignored) { }
  }

  private Phone() {}
}
