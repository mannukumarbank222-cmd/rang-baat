package com.playrang.rangbaat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.HashMap;
import java.util.Map;

/** Keeps a light Firestore listener so incoming video calls and new messages show up. */
public class CallWatchService extends Service {
  static volatile String openChat;      // chat currently on screen (no message notification for it)
  static volatile boolean inCall;
  private static final int ID_FG = 1, ID_CALL = 2;

  private ListenerRegistration callsReg, chatsReg;
  private final Map<String, Long> seen = new HashMap<>();
  private boolean firstChats = true;

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent intent, int flags, int startId) {
    Notification n = builder(App.CH_WATCH)
        .setContentTitle("Rang Baat")
        .setContentText("कॉल और मैसेज के लिए तैयार")
        .setSmallIcon(android.R.drawable.sym_action_chat)
        .setContentIntent(open(new Intent(this, MainActivity.class), 0))
        .setOngoing(true).build();
    try {
      if (Build.VERSION.SDK_INT >= 29) startForeground(ID_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
      else startForeground(ID_FG, n);
    } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
    listen();
    return START_STICKY;
  }

  private Notification.Builder builder(String ch) {
    return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this);
  }

  private PendingIntent open(Intent i, int req) {
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    return PendingIntent.getActivity(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private void listen() {
    FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
    if (u == null) { stopSelf(); return; }
    final String me = u.getUid();
    FirebaseFirestore db = FirebaseFirestore.getInstance();
    if (callsReg == null) {
      callsReg = db.collection("calls").whereEqualTo("callee", me).whereEqualTo("status", "ringing")
          .addSnapshotListener((qs, e) -> {
            if (qs == null) return;
            for (DocumentChange dc : qs.getDocumentChanges()) {
              if (dc.getType() != DocumentChange.Type.ADDED) continue;
              DocumentSnapshot d = dc.getDocument();
              Long created = d.getLong("created");
              if (created == null || System.currentTimeMillis() - created > 60_000) continue;
              if (inCall) continue;
              ring(d);
            }
            if (qs.isEmpty()) cancelRing();
          });
    }
    if (chatsReg == null) {
      chatsReg = db.collection("chats").whereArrayContains("members", me).addSnapshotListener((qs, e) -> {
        if (qs == null) return;
        for (DocumentSnapshot d : qs.getDocuments()) {
          Long up = d.getLong("updated");
          long v = up == null ? 0 : up;
          Long old = seen.put(d.getId(), v);
          if (firstChats || old == null || v <= old) continue;
          if (me.equals(d.getString("lastFrom")) || d.getId().equals(openChat)) continue;
          String from = MainActivity.otherUid(d, me);
          String name = MainActivity.nameOf(d, from);
          Intent i = new Intent(this, ChatActivity.class);
          i.putExtra("other", from);
          i.putExtra("otherName", name);
          Notification n = builder(App.CH_MSG).setSmallIcon(android.R.drawable.sym_action_chat)
              .setContentTitle(name).setContentText(d.getString("last"))
              .setAutoCancel(true).setContentIntent(open(i, d.getId().hashCode())).build();
          ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(d.getId().hashCode(), n);
        }
        firstChats = false;
      });
    }
  }

  private void ring(DocumentSnapshot d) {
    Intent i = new Intent(this, IncomingCallActivity.class);
    i.putExtra("callId", d.getId());
    i.putExtra("otherName", d.getString("callerName"));
    i.putExtra("other", d.getString("caller"));
    boolean audio = "audio".equals(d.getString("type"));
    i.putExtra("audio", audio);
    PendingIntent pi = open(i, 7);
    Notification n = builder(App.CH_CALL).setSmallIcon(android.R.drawable.sym_call_incoming)
        .setContentTitle((audio ? "📞 " : "📹 ") + d.getString("callerName") + (audio ? " ऑडियो कॉल कर रहे हैं" : " वीडियो कॉल कर रहे हैं"))
        .setContentText("उठाने के लिए दबाएँ")
        .setCategory(Notification.CATEGORY_CALL)
        .setPriority(Notification.PRIORITY_MAX)
        .setFullScreenIntent(pi, true)
        .setContentIntent(pi).setAutoCancel(true).setOngoing(true).build();
    n.flags |= Notification.FLAG_INSISTENT;
    ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID_CALL, n);
    try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
  }

  static void cancelRing(android.content.Context c) {
    ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(ID_CALL);
  }

  private void cancelRing() { cancelRing(this); }

  @Override public void onDestroy() {
    if (callsReg != null) callsReg.remove();
    if (chatsReg != null) chatsReg.remove();
    super.onDestroy();
  }
}
