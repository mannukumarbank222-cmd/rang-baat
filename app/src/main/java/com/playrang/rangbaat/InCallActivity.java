package com.playrang.rangbaat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Our own screen for normal SIM calls (used when Rang Baat is the default phone app). */
public class InCallActivity extends Activity {
  private final Handler h = new Handler(Looper.getMainLooper());
  private TextView name, num, status, dtmf;
  private LinearLayout ringRow, liveRow;
  private GridLayout pad;
  private TextView bMute, bSpeaker, bPad, bHold;
  private PowerManager.WakeLock prox;
  private boolean askedSim, closing;

  private final Runnable tick = new Runnable() {
    @Override public void run() { update(); h.postDelayed(this, 1000); }
  };

  @SuppressWarnings("deprecation")
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    build();
    PhoneCallService.ui = () -> h.post(this::update);
    handleAnswer(getIntent());
    try {
      PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
      if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
        prox = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "rangbaat:incall");
    } catch (Exception ignored) { }
  }

  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleAnswer(i); }

  private void handleAnswer(Intent i) {
    if (i != null && i.getBooleanExtra("answer", false)) { i.removeExtra("answer"); PhoneCallService.answer(); }
  }

  @Override protected void onResume() { super.onResume(); PhoneCallService.ui = () -> h.post(this::update); h.post(tick); }

  @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }

  @Override protected void onDestroy() {
    PhoneCallService.ui = null;
    h.removeCallbacksAndMessages(null);
    proximity(false);
    super.onDestroy();
  }

  private TextView round(String s, int color, View.OnClickListener l) {
    TextView t = Ui.text(this, s, 16, Color.WHITE);
    t.setGravity(Gravity.CENTER);
    t.setBackground(Ui.round(this, color, 36));
    t.setOnClickListener(l);
    return t;
  }

  private void build() {
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setGravity(Gravity.CENTER_HORIZONTAL);
    col.setBackgroundColor(Color.parseColor("#1A0B2E"));
    int p = Ui.dp(this, 20);
    col.setPadding(p, Ui.dp(this, 48), p, Ui.dp(this, 36));

    TextView brand = Ui.text(this, "Rang Baat · फ़ोन", 13, Color.parseColor("#B39DDB"));
    name = Ui.text(this, "", 30, Color.WHITE);
    num = Ui.text(this, "", 16, Color.parseColor("#D1C4E9"));
    status = Ui.text(this, "", 16, Color.parseColor("#80CBC4"));
    for (TextView t : new TextView[]{brand, name, num, status}) { t.setGravity(Gravity.CENTER); col.addView(t); }
    name.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
    status.setPadding(0, Ui.dp(this, 8), 0, 0);

    dtmf = Ui.text(this, "", 24, Color.WHITE);
    dtmf.setGravity(Gravity.CENTER);
    col.addView(dtmf);
    pad = new GridLayout(this);
    pad.setColumnCount(3);
    String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"};
    int ks = Ui.dp(this, 64);
    for (String k : keys) {
      final char ch = k.charAt(0);
      TextView t = round(k, Color.parseColor("#3A2A55"), v -> {
        Call c = PhoneCallService.current();
        if (c != null) { c.playDtmfTone(ch); h.postDelayed(c::stopDtmfTone, 200); }
        dtmf.append(String.valueOf(ch));
      });
      t.setTextSize(26);
      GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
      lp.width = ks; lp.height = ks;
      lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
      pad.addView(t, lp);
    }
    pad.setVisibility(View.GONE);
    LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    padLp.gravity = Gravity.CENTER_HORIZONTAL;
    col.addView(pad, padLp);

    View space = new View(this);
    col.addView(space, new LinearLayout.LayoutParams(1, 0, 1));

    // live-call controls
    liveRow = new LinearLayout(this);
    liveRow.setOrientation(LinearLayout.VERTICAL);
    LinearLayout ctr = new LinearLayout(this);
    ctr.setGravity(Gravity.CENTER);
    int cs = Ui.dp(this, 70);
    bMute = round("🔇\nम्यूट", Color.parseColor("#3A2A55"), v -> {
      CallAudioState a = PhoneCallService.audio();
      PhoneCallService.mute(a == null || !a.isMuted());
    });
    bSpeaker = round("🔊\nस्पीकर", Color.parseColor("#3A2A55"), v -> {
      CallAudioState a = PhoneCallService.audio();
      PhoneCallService.speaker(a == null || a.getRoute() != CallAudioState.ROUTE_SPEAKER);
    });
    bPad = round("⌨️\nकीपैड", Color.parseColor("#3A2A55"), v -> pad.setVisibility(pad.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
    bHold = round("⏸\nहोल्ड", Color.parseColor("#3A2A55"), v -> {
      Call c = PhoneCallService.current();
      if (c == null) return;
      if (PhoneCallService.state(c) == Call.STATE_HOLDING) c.unhold(); else c.hold();
    });
    for (TextView t : new TextView[]{bMute, bSpeaker, bPad, bHold}) {
      t.setTextSize(13);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cs, cs);
      lp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
      ctr.addView(t, lp);
    }
    liveRow.addView(ctr);
    TextView end = round("📵  कॉल काटें", Ui.RED, v -> PhoneCallService.hangup());
    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 60));
    elp.setMargins(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), 0);
    liveRow.addView(end, elp);
    col.addView(liveRow);

    // ringing controls
    ringRow = new LinearLayout(this);
    ringRow.setGravity(Gravity.CENTER);
    TextView rej = round("❌\nकाटें", Ui.RED, v -> PhoneCallService.reject());
    TextView ans = round("✅\nउठाएँ", Ui.GREEN, v -> PhoneCallService.answer());
    int rs = Ui.dp(this, 84);
    LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(rs, rs);
    r1.setMargins(Ui.dp(this, 28), 0, Ui.dp(this, 28), 0);
    ringRow.addView(rej, r1);
    ringRow.addView(ans, new LinearLayout.LayoutParams(r1));
    col.addView(ringRow);

    setContentView(col);
    update();
  }

  private void update() {
    Call c = PhoneCallService.current();
    if (c == null) { finishSoon("कॉल खत्म"); return; }
    int s = PhoneCallService.state(c);
    String n = PhoneCallService.number(c);
    String t = PhoneCallService.title(this, c);
    name.setText(t);
    num.setText(t.equals(n) ? "" : n);
    ringRow.setVisibility(s == Call.STATE_RINGING ? View.VISIBLE : View.GONE);
    liveRow.setVisibility(s == Call.STATE_RINGING ? View.GONE : View.VISIBLE);
    String st;
    switch (s) {
      case Call.STATE_RINGING: st = "📞 कॉल आ रही है…"; break;
      case Call.STATE_DIALING: case Call.STATE_CONNECTING: st = "कॉल लग रही है…"; break;
      case Call.STATE_ACTIVE: st = "🟢 " + timer(c); break;
      case Call.STATE_HOLDING: st = "⏸ होल्ड पर"; break;
      case Call.STATE_SELECT_PHONE_ACCOUNT: st = "SIM चुनें"; chooseSim(c); break;
      case Call.STATE_DISCONNECTING: st = "कट रही है…"; break;
      case Call.STATE_DISCONNECTED: finishSoon("कॉल खत्म"); return;
      default: st = "…";
    }
    status.setText(st);
    CallAudioState a = PhoneCallService.audio();
    boolean muted = a != null && a.isMuted();
    boolean spk = a != null && a.getRoute() == CallAudioState.ROUTE_SPEAKER;
    bMute.setBackground(Ui.round(this, muted ? Ui.PINK : Color.parseColor("#3A2A55"), 36));
    bSpeaker.setBackground(Ui.round(this, spk ? Ui.PINK : Color.parseColor("#3A2A55"), 36));
    bHold.setBackground(Ui.round(this, s == Call.STATE_HOLDING ? Ui.PINK : Color.parseColor("#3A2A55"), 36));
    proximity(s == Call.STATE_ACTIVE && !spk);
  }

  private String timer(Call c) {
    long st = c.getDetails() != null ? c.getDetails().getConnectTimeMillis() : 0;
    if (st <= 0) return "बात चल रही है";
    long sec = Math.max(0, (System.currentTimeMillis() - st) / 1000);
    return String.format(java.util.Locale.ROOT, "%02d:%02d", sec / 60, sec % 60);
  }

  private void proximity(boolean on) {
    try {
      if (prox == null) return;
      if (on && !prox.isHeld()) prox.acquire(60 * 60 * 1000L);
      else if (!on && prox.isHeld()) prox.release();
    } catch (Exception ignored) { }
  }

  private void finishSoon(String msg) {
    if (closing) return;
    closing = true;
    status.setText(msg);
    ringRow.setVisibility(View.GONE);
    liveRow.setVisibility(View.GONE);
    proximity(false);
    h.postDelayed(this::finish, 1200);
  }

  /** Dual-SIM phones: Android asks the phone app which SIM to use. */
  private void chooseSim(final Call c) {
    if (askedSim) return;
    askedSim = true;
    List<PhoneAccountHandle> hs = null;
    try {
      Bundle ex = c.getDetails().getIntentExtras();
      if (ex != null) hs = ex.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
    } catch (Exception ignored) { }
    if (hs == null || hs.isEmpty()) hs = Phone.simAccounts(this);
    if (hs == null || hs.isEmpty()) { c.disconnect(); return; }
    final List<PhoneAccountHandle> list = new ArrayList<>(hs);
    String[] labels = new String[list.size()];
    TelecomManager tm = (TelecomManager) getSystemService(TELECOM_SERVICE);
    for (int i = 0; i < list.size(); i++) {
      String l = "SIM " + (i + 1);
      try { PhoneAccount pa = tm.getPhoneAccount(list.get(i)); if (pa != null && pa.getLabel() != null) l += " · " + pa.getLabel(); } catch (Exception ignored) { }
      labels[i] = l;
    }
    new AlertDialog.Builder(this).setTitle("किस SIM से कॉल करें?")
        .setItems(labels, (d, w) -> c.phoneAccountSelected(list.get(w), false))
        .setOnCancelListener(d -> c.disconnect())
        .show();
  }
}
