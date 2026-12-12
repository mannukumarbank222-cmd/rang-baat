package com.playrang.rangbaat;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.HashMap;
import java.util.Map;

/**
 * Always-on foreground service: keeps a Firestore listener for incoming Rang Baat calls and new messages.
 * v1.5: the service itself rings (looping default ringtone on the ring stream + vibration) and posts a
 * full-screen call notification with Answer / Decline, so a call rings even when no activity can be opened
 * (app in background / swiped away / phone locked). Restarted on boot, app update and when the task is swiped away.
 */
public class CallWatchService extends Service {
  static volatile String openChat;      // chat currently on screen (no message notification for it)
  static volatile boolean inCall;
  static volatile String ringingId;     // call currently ringing on this phone
  private static CallWatchService self;
  private static final int ID_FG = 1, ID_CALL = 2;
  static final String ACT_RING = "com.playrang.rangbaat.RING";        // from FCM push: {callId}
  static final String ACT_STOP_RING = "com.playrang.rangbaat.STOP_RING";
  private static final long RING_MS = 45_000;
  private static final long MAX_AGE_MS = 3 * 60_000; // ignore stale "ringing" docs (clock skew tolerant)

  private ListenerRegistration callsReg, chatsReg, ringDocReg;
  private final Map<String, Long> seen = new HashMap<>();
  private final java.util.Set<String> rung = new java.util.HashSet<>();
  private boolean firstChats = true;
  private final Handler h = new Handler(Looper.getMainLooper());
  private Ringtone tone;
  private Vibrator vib;
  private PowerManager.WakeLock wl;

  @Override public IBinder onBind(Intent i) { return null; }

  /** Starts the service from anywhere (activity, boot receiver, FCM). Safe to call repeatedly. */
  static void start(Context c) {
    if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
    Intent s = new Intent(c, CallWatchService.class);
    try {
      if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
    } catch (Exception ignored) { }
  }

  @Override public int onStartCommand(Intent intent, int flags, int startId) {
    self = this;
    Notification n = builder(App.CH_WATCH)
        .setContentTitle("Rang Baat")
        .setContentText("कॉल और मैसेज के लिए तैयार")
        .setSmallIcon(android.R.drawable.sym_action_chat)
        .setContentIntent(open(new Intent(this, MainActivity.class), 0))
        .setOngoing(true).build();
    try {
      if (Build.VERSION.SDK_INT >= 34) startForeground(ID_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
      else if (Build.VERSION.SDK_INT >= 29) startForeground(ID_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
      else startForeground(ID_FG, n);
    } catch (Exception e) {
      try { // fallback type
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else { stopSelf(); return START_NOT_STICKY; }
      } catch (Exception e2) { stopSelf(); return START_NOT_STICKY; }
    }
    if (FirebaseAuth.getInstance().getCurrentUser() == null) { stopSelf(); return START_NOT_STICKY; }
    String act = intent != null ? intent.getAction() : null;
    if (ACT_STOP_RING.equals(act)) stopRinging();
    else if (ACT_RING.equals(act) && intent.getStringExtra("callId") != null) fetchAndRing(intent.getStringExtra("callId"));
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
              DocumentSnapshot d = dc.getDocument();
              if (dc.getType() == DocumentChange.Type.REMOVED) {
                // caller cancelled / call answered elsewhere / missed: stop ringing for that call
                if (d.getId().equals(ringingId)) stopRinging();
                continue;
              }
              if (dc.getType() != DocumentChange.Type.ADDED) continue;
              maybeRing(d);
            }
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

  private void fetchAndRing(String callId) {
    FirebaseFirestore.getInstance().collection("calls").document(callId).get()
        .addOnSuccessListener(d -> { if (d != null && d.exists() && "ringing".equals(d.getString("status"))) maybeRing(d); });
  }

  private void maybeRing(DocumentSnapshot d) {
    if (rung.contains(d.getId())) return;
    Long created = d.getLong("created");
    // v1.4 skipped calls older than 60s by the *local* clock, so a caller phone whose clock was a minute
    // ahead/behind never rang. Allow a few minutes; the caller marks the call "missed" after 45s anyway.
    if (created != null && Math.abs(System.currentTimeMillis() - created) > MAX_AGE_MS) return;
    if (inCall || ringingId != null) return; // busy
    rung.add(d.getId());
    ring(d);
  }

  private void ring(DocumentSnapshot d) {
    final String callId = d.getId();
    ringingId = callId;
    boolean audio = "audio".equals(d.getString("type"));
    String name = d.getString("callerName") != null ? d.getString("callerName") : "दोस्त";

    Intent full = new Intent(this, IncomingCallActivity.class);
    full.putExtra("callId", callId);
    full.putExtra("otherName", name);
    full.putExtra("other", d.getString("caller"));
    full.putExtra("audio", audio);
    full.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    PendingIntent fullPi = PendingIntent.getActivity(this, 7, full, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

    Intent ans = new Intent(full).putExtra("answer", true);
    PendingIntent ansPi = PendingIntent.getActivity(this, 8, ans, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    Intent dec = new Intent(this, CallActionReceiver.class).setAction(CallActionReceiver.DECLINE_APP).putExtra("callId", callId);
    PendingIntent decPi = PendingIntent.getBroadcast(this, 9, dec, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

    Notification.Builder b = builder(App.CH_RING).setSmallIcon(android.R.drawable.sym_call_incoming)
        .setContentTitle((audio ? "📞 " : "📹 ") + name)
        .setContentText(audio ? "Rang Baat ऑडियो कॉल आ रही है…" : "Rang Baat वीडियो कॉल आ रही है…")
        .setCategory(Notification.CATEGORY_CALL)
        .setPriority(Notification.PRIORITY_MAX)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setFullScreenIntent(fullPi, true)
        .setContentIntent(fullPi)
        .setOngoing(true).setAutoCancel(false)
        .addAction(new Notification.Action.Builder(null, "✖ काटें", decPi).build())
        .addAction(new Notification.Action.Builder(null, "✔ उठाएँ", ansPi).build());
    if (Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(RING_MS);
    Notification n = b.build();
    n.flags |= Notification.FLAG_INSISTENT | Notification.FLAG_NO_CLEAR;
    try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID_CALL, n); } catch (Exception ignored) { }

    wake();
    startSound();
    // Opens the call screen directly when Android allows it (app in front, "display over other apps",
    // or MIUI "pop-up windows in background"); otherwise the full-screen notification opens it.
    try { startActivity(full); } catch (Exception ignored) { }

    // watch this call doc too, so the ring stops the moment the caller cancels / it is answered
    if (ringDocReg != null) ringDocReg.remove();
    ringDocReg = FirebaseFirestore.getInstance().collection("calls").document(callId).addSnapshotListener((x, e) -> {
      if (x == null) return;
      if (!x.exists() || !"ringing".equals(x.getString("status"))) { if (callId.equals(ringingId)) stopRinging(); }
    });
    h.postDelayed(() -> { if (callId.equals(ringingId)) { missedNote(name, audio); stopRinging(); } }, RING_MS);
  }

  private void missedNote(String name, boolean audio) {
    Notification n = builder(App.CH_MSG).setSmallIcon(android.R.drawable.sym_call_missed)
        .setContentTitle("मिस्ड कॉल — " + name)
        .setContentText(audio ? "📞 ऑडियो कॉल" : "📹 वीडियो कॉल")
        .setAutoCancel(true).setContentIntent(open(new Intent(this, MainActivity.class), 3)).build();
    try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(("m" + name).hashCode(), n); } catch (Exception ignored) { }
  }

  @SuppressWarnings("deprecation")
  private void wake() {
    try {
      PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
      if (wl != null && wl.isHeld()) wl.release();
      wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "rangbaat:ring");
      wl.acquire(RING_MS + 2000);
    } catch (Exception ignored) { }
  }

  @SuppressWarnings("deprecation")
  private void startSound() {
    stopSound();
    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
    int mode = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
    if (mode == AudioManager.RINGER_MODE_NORMAL) {
      try {
        Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        tone = RingtoneManager.getRingtone(this, u);
        if (tone == null) tone = RingtoneManager.getRingtone(this, Uri.parse("content://settings/system/ringtone"));
        if (tone != null) {
          if (Build.VERSION.SDK_INT >= 21)
            tone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
          else tone.setStreamType(AudioManager.STREAM_RING);
          if (Build.VERSION.SDK_INT >= 28) tone.setLooping(true);
          tone.play();
          if (Build.VERSION.SDK_INT < 28) loopOld();
        }
      } catch (Exception ignored) { }
    }
    if (mode != AudioManager.RINGER_MODE_SILENT) {
      try {
        vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        long[] pat = {0, 1000, 1000};
        if (vib != null) {
          if (Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createWaveform(pat, 0),
              new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
          else vib.vibrate(pat, 0);
        }
      } catch (Exception ignored) { }
    }
  }

  private final Runnable loop = new Runnable() {
    @Override public void run() {
      if (tone == null || ringingId == null) return;
      try { if (!tone.isPlaying()) tone.play(); } catch (Exception ignored) { }
      h.postDelayed(this, 1000);
    }
  };
  private void loopOld() { h.postDelayed(loop, 1000); }

  private void stopSound() {
    h.removeCallbacks(loop);
    if (tone != null) try { tone.stop(); } catch (Exception ignored) { }
    tone = null;
    if (vib != null) try { vib.cancel(); } catch (Exception ignored) { }
    vib = null;
  }

  void stopRinging() {
    ringingId = null;
    stopSound();
    if (ringDocReg != null) { ringDocReg.remove(); ringDocReg = null; }
    if (wl != null) try { if (wl.isHeld()) wl.release(); } catch (Exception ignored) { }
    cancelRing(this);
  }

  /** Called by the call screen / notification buttons. */
  static void stopRinging(Context c) {
    CallWatchService s = self;
    if (s != null) s.h.post(s::stopRinging);
    else { ringingId = null; cancelRing(c); }
  }

  static boolean serviceRinging() { return self != null && ringingId != null; }

  static void cancelRing(Context c) {
    ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(ID_CALL);
  }

  /** User swiped the app from recents: come back right away (needs battery-optimization exemption on Android 12+). */
  @Override public void onTaskRemoved(Intent root) {
    super.onTaskRemoved(root);
    scheduleRestart(this, 1500);
  }

  static void scheduleRestart(Context c, long delay) {
    try {
      Intent s = new Intent(c, CallWatchService.class);
      PendingIntent pi = Build.VERSION.SDK_INT >= 26
          ? PendingIntent.getForegroundService(c, 41, s, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
          : PendingIntent.getService(c, 41, s, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
      AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE);
      am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delay, pi);
    } catch (Exception ignored) { }
  }

  @Override public void onDestroy() {
    stopSound();
    if (callsReg != null) callsReg.remove();
    if (chatsReg != null) chatsReg.remove();
    if (ringDocReg != null) ringDocReg.remove();
    callsReg = chatsReg = ringDocReg = null;
    if (self == this) self = null;
    // killed by the system (not by logout): ask to be restarted
    if (FirebaseAuth.getInstance().getCurrentUser() != null) scheduleRestart(this, 5000);
    super.onDestroy();
  }
}
