package com.playrang.rangbaat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.VideoProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * When Rang Baat is the default phone app, Android hands every normal (SIM) call to this service.
 * It shows our own call screen ({@link InCallActivity}) and the incoming/ongoing call notification.
 */
public class PhoneCallService extends InCallService {
  static final int ID_NOTE = 7001;
  static volatile PhoneCallService inst;
  static final List<Call> calls = new ArrayList<>();
  static Runnable ui;   // InCallActivity refresh hook (main thread)

  private final Call.Callback cb = new Call.Callback() {
    @Override public void onStateChanged(Call call, int state) { changed(); }
    @Override public void onDetailsChanged(Call call, Call.Details details) { changed(); }
  };

  @Override public void onCreate() { super.onCreate(); inst = this; }

  @Override public void onDestroy() {
    if (inst == this) inst = null;
    cancelNote(this);
    super.onDestroy();
  }

  @Override public void onCallAdded(Call call) {
    super.onCallAdded(call);
    // v1.4: outgoing calls (from our dialer or any other app) to foreign / >10-digit numbers are cut before they connect
    if (blockOutgoing(call)) return;
    synchronized (calls) { calls.add(call); }
    call.registerCallback(cb);
    // outgoing → open the call screen; incoming → full-screen notification (or the screen itself if notifications are off)
    boolean notesOff = false;
    try { notesOff = !nm().areNotificationsEnabled(); } catch (Exception ignored) { }
    if (state(call) != Call.STATE_RINGING || notesOff) openUi(this);
    changed();
  }

  private boolean blockOutgoing(Call call) {
    try {
      int s = state(call);
      boolean outgoing = Build.VERSION.SDK_INT >= 29 && call.getDetails() != null
          ? call.getDetails().getCallDirection() == Call.Details.DIRECTION_OUTGOING
          : (s == Call.STATE_CONNECTING || s == Call.STATE_DIALING || s == Call.STATE_SELECT_PHONE_ACCOUNT
             || (Build.VERSION.SDK_INT >= 26 && s == Call.STATE_PULLING_CALL));
      if (!outgoing) return false;
      Uri h = call.getDetails() != null ? call.getDetails().getHandle() : null;
      String n = h != null ? h.getSchemeSpecificPart() : null;
      if (n == null || !Spam.outgoingBlocked(this, n)) return false;
      call.disconnect();
      android.widget.Toast.makeText(this, Spam.OUT_MSG, android.widget.Toast.LENGTH_LONG).show();
      try {
        Notification.Builder b = builder(App.CH_BLOCKED)
            .setSmallIcon(android.R.drawable.ic_menu_close_clear_cancel)
            .setContentTitle("🚫 कॉल नहीं लगी: " + n)
            .setContentText(Spam.OUT_MSG)
            .setStyle(new Notification.BigTextStyle().bigText(Spam.OUT_MSG))
            .setAutoCancel(true);
        nm().notify(6000 + (int) (System.currentTimeMillis() % 1000), b.build());
      } catch (Exception ignored) { }
      return true;
    } catch (Exception e) { return false; }
  }

  @Override public void onCallRemoved(Call call) {
    super.onCallRemoved(call);
    call.unregisterCallback(cb);
    synchronized (calls) { calls.remove(call); }
    changed();
  }

  @Override public void onCallAudioStateChanged(CallAudioState s) { changed(); }

  private void changed() {
    Call c = current();
    if (c == null) cancelNote(this);
    else if (state(c) == Call.STATE_RINGING) noteIncoming(c);
    else noteOngoing(c);
    Runnable r = ui;
    if (r != null) r.run();
  }

  @SuppressWarnings("deprecation")
  static int state(Call c) { return c.getState(); }

  /** The call the screen should show: a ringing one first, then the live one. */
  static Call current() {
    synchronized (calls) {
      Call best = null;
      for (Call c : calls) {
        int s = state(c);
        if (s == Call.STATE_RINGING) return c;
        if (s == Call.STATE_DISCONNECTED) { if (best == null) best = c; continue; }
        if (best == null || state(best) == Call.STATE_DISCONNECTED || state(best) == Call.STATE_HOLDING) best = c;
      }
      return best;
    }
  }

  static String number(Call c) {
    Uri h = c.getDetails() != null ? c.getDetails().getHandle() : null;
    String n = h != null ? h.getSchemeSpecificPart() : null;
    return n == null || n.isEmpty() ? "छिपा नंबर" : n;
  }

  static String title(Context ctx, Call c) {
    String n = number(c);
    String name = Spam.contactName(ctx, n);
    return name != null ? name : n;
  }

  // ---------- actions (from screen or notification) ----------
  static void answer() { Call c = current(); if (c != null) c.answer(VideoProfile.STATE_AUDIO_ONLY); }

  static void reject() { Call c = current(); if (c != null) c.reject(false, null); }

  static void hangup() {
    Call c = current();
    if (c == null) return;
    if (state(c) == Call.STATE_RINGING) c.reject(false, null); else c.disconnect();
  }

  @SuppressWarnings("deprecation")
  static CallAudioState audio() { PhoneCallService s = inst; return s != null ? s.getCallAudioState() : null; }

  static void mute(boolean on) { PhoneCallService s = inst; if (s != null) s.setMuted(on); }

  static void speaker(boolean on) {
    PhoneCallService s = inst;
    if (s != null) s.setAudioRoute(on ? CallAudioState.ROUTE_SPEAKER : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
  }

  static void openUi(Context ctx) {
    try {
      Intent i = new Intent(ctx, InCallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
      ctx.startActivity(i);
    } catch (Exception ignored) { }
  }

  // ---------- notifications ----------
  private PendingIntent action(String a, int req) {
    Intent i = new Intent(this, CallActionReceiver.class).setAction(a);
    return PendingIntent.getBroadcast(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private PendingIntent screen(int req) {
    Intent i = new Intent(this, InCallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    return PendingIntent.getActivity(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  /** Answer opens our call screen directly (Android 12+ blocks opening screens from a receiver). */
  private PendingIntent answerIntent(int req) {
    Intent i = new Intent(this, InCallActivity.class).putExtra("answer", true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    return PendingIntent.getActivity(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private Notification.Builder builder(String ch) {
    return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this);
  }

  private void noteIncoming(Call c) {
    try {
      String who = title(this, c);
      Notification.Builder b = builder(App.CH_PHONE)
          .setSmallIcon(android.R.drawable.sym_call_incoming)
          .setContentTitle("📞 कॉल आ रही है")
          .setContentText(who)
          .setCategory(Notification.CATEGORY_CALL)
          .setOngoing(true)
          .setPriority(Notification.PRIORITY_MAX)
          .setContentIntent(screen(71))
          .setFullScreenIntent(screen(72), true);
      if (Build.VERSION.SDK_INT >= 31) {
        Person p = new Person.Builder().setName(who).setImportant(true).build();
        b.setStyle(Notification.CallStyle.forIncomingCall(p, action(CallActionReceiver.REJECT, 73), answerIntent(74)));
      } else {
        b.addAction(new Notification.Action.Builder(null, "❌ काटें", action(CallActionReceiver.REJECT, 73)).build());
        b.addAction(new Notification.Action.Builder(null, "✅ उठाएँ", answerIntent(74)).build());
      }
      nm().notify(ID_NOTE, b.build());
    } catch (Exception e) {
      openUi(this);
    }
  }

  private void noteOngoing(Call c) {
    try {
      String who = title(this, c);
      int s = state(c);
      Notification.Builder b = builder(App.CH_ONGOING)
          .setSmallIcon(android.R.drawable.sym_action_call)
          .setContentTitle(who)
          .setContentText(s == Call.STATE_ACTIVE ? "कॉल चल रही है" : s == Call.STATE_HOLDING ? "होल्ड पर" : "कॉल लग रही है…")
          .setCategory(Notification.CATEGORY_CALL)
          .setOngoing(true)
          .setContentIntent(screen(75));
      if (s == Call.STATE_ACTIVE && c.getDetails() != null && c.getDetails().getConnectTimeMillis() > 0) {
        b.setUsesChronometer(true).setWhen(c.getDetails().getConnectTimeMillis()).setShowWhen(true);
      }
      // plain style on purpose: CallStyle would need a foreground service on Android 12+
      b.addAction(new Notification.Action.Builder(null, "📵 कॉल काटें", action(CallActionReceiver.HANGUP, 76)).build());
      nm().notify(ID_NOTE, b.build());
    } catch (Exception ignored) { }
  }

  private NotificationManager nm() { return (NotificationManager) getSystemService(NOTIFICATION_SERVICE); }

  static void cancelNote(Context ctx) {
    try { ((NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE)).cancel(ID_NOTE); } catch (Exception ignored) { }
  }
}
