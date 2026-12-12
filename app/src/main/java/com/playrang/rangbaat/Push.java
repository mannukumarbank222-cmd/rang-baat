package com.playrang.rangbaat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/** v1.5: FCM token registration (callee) and "wake the callee" push request (caller). */
final class Push {
  private Push() {}

  /** Stores this phone's FCM token on users/{uid}.fcm so a push server can wake it for calls. */
  static void register() {
    try {
      FirebaseMessaging.getInstance().getToken().addOnSuccessListener(Push::saveToken);
    } catch (Exception ignored) { }
  }

  static void saveToken(String token) {
    FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
    if (u == null || token == null) return;
    Map<String, Object> m = new HashMap<>();
    m.put("fcm", token);
    m.put("fcmAt", System.currentTimeMillis());
    try { FirebaseFirestore.getInstance().collection("users").document(u.getUid()).set(m, SetOptions.merge()); } catch (Exception ignored) { }
  }

  /** Asks the push server (if configured) to send a high-priority FCM data message to the callee. */
  static void ringCallee(String callId) {
    if (Config.PUSH_URL == null || Config.PUSH_URL.isEmpty() || callId == null) return;
    FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
    if (u == null) return;
    u.getIdToken(false).addOnSuccessListener(r -> new Thread(() -> {
      HttpURLConnection c = null;
      try {
        c = (HttpURLConnection) new URL(Config.PUSH_URL).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(8000); c.setReadTimeout(8000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + r.getToken());
        try (OutputStream o = c.getOutputStream()) { o.write(("{\"callId\":\"" + callId + "\"}").getBytes("UTF-8")); }
        c.getResponseCode();
      } catch (Exception ignored) {
      } finally { if (c != null) c.disconnect(); }
    }).start());
  }
}
