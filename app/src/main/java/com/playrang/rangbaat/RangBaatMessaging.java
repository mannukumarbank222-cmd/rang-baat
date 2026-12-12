package com.playrang.rangbaat;

import android.content.Intent;
import android.os.Build;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * v1.5: FCM high-priority data push {"type":"call","callId":...}. Wakes the phone even when the app was
 * swiped away / killed and starts the ringing service. Needs a small server that sends the push
 * (see supabase/functions/rangbaat-call-push in the repo) — until Config.PUSH_URL is set, calls ring
 * through the always-on CallWatchService listener only.
 */
public class RangBaatMessaging extends FirebaseMessagingService {
  @Override public void onMessageReceived(RemoteMessage msg) {
    Map<String, String> d = msg.getData();
    if (d == null) return;
    if ("call".equals(d.get("type")) && d.get("callId") != null) {
      Intent s = new Intent(this, CallWatchService.class).setAction(CallWatchService.ACT_RING).putExtra("callId", d.get("callId"));
      try { if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s); } catch (Exception ignored) { }
    } else if ("call_cancel".equals(d.get("type"))) {
      CallWatchService.stopRinging(this);
    }
  }

  @Override public void onNewToken(String token) { Push.saveToken(token); }
}
