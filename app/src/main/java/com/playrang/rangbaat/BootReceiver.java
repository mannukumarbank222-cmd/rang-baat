package com.playrang.rangbaat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** v1.5: starts the call listener after reboot and after the app is updated, so calls ring without opening the app. */
public class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    String a = i.getAction();
    if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
        || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(a)
        || "android.intent.action.QUICKBOOT_POWERON".equals(a) || "com.htc.intent.action.QUICKBOOT_POWERON".equals(a)) {
      try { CallWatchService.start(c); } catch (Exception ignored) { }
    }
  }
}
