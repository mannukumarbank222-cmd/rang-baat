package com.playrang.rangbaat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telecom.Connection;
import android.telecom.TelecomManager;

/**
 * Silently rejects unknown / spam calls before the phone even rings.
 * Works when Rang Baat is the "Caller ID & spam" app (Android 10+) or the default phone app (Android 7-9).
 * Nothing is answered — the caller just gets a busy/rejected call.
 */
public class ScreeningService extends CallScreeningService {

  @Override public void onScreenCall(Call.Details d) {
    CallResponse allow = new CallResponse.Builder().build();
    try {
      if (Build.VERSION.SDK_INT >= 29 && d.getCallDirection() != Call.Details.DIRECTION_INCOMING) {
        respondToCall(d, allow); return;
      }
      Uri h = d.getHandle();
      String number = h != null ? h.getSchemeSpecificPart() : "";
      boolean hidden = number == null || number.trim().isEmpty()
          || d.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED;
      boolean spoof = Build.VERSION.SDK_INT >= 30
          && d.getCallerNumberVerificationStatus() == Connection.VERIFICATION_STATUS_FAILED;
      Spam.Verdict v = Spam.check(this, number, hidden, spoof, true);
      if (!v.block) { respondToCall(d, allow); return; }
      CallResponse.Builder b = new CallResponse.Builder()
          .setDisallowCall(true).setRejectCall(true).setSkipNotification(true).setSkipCallLog(false);
      respondToCall(d, b.build());
      Spam.log(this, hidden ? "" : number, v);
      notifyBlocked(hidden ? "छिपा नंबर" : number, v);
    } catch (Exception e) {
      try { respondToCall(d, allow); } catch (Exception ignored) { }
    }
  }

  private void notifyBlocked(String number, Spam.Verdict v) {
    try {
      NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
      Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, App.CH_BLOCKED) : new Notification.Builder(this);
      Intent i = new Intent(this, DialerActivity.class).putExtra("section", 1)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      PendingIntent pi = PendingIntent.getActivity(this, 40, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
      b.setSmallIcon(android.R.drawable.ic_menu_close_clear_cancel)
          .setContentTitle("🛡 कॉल रोकी गई: " + number)
          .setContentText(v.reasons())
          .setStyle(new Notification.BigTextStyle().bigText(v.reasons() + "\nगलती से रुकी? यहाँ दबाकर अनब्लॉक करें।"))
          .setContentIntent(pi).setAutoCancel(true);
      nm.notify(5000 + (int) (System.currentTimeMillis() % 1000), b.build());
    } catch (Exception ignored) { }
  }
}
