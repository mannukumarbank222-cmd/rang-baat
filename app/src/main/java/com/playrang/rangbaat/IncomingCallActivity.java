package com.playrang.rangbaat;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

public class IncomingCallActivity extends Activity {
  private ListenerRegistration reg;
  private Ringtone tone;
  private String callId;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
    callId = getIntent().getStringExtra("callId");
    final String name = getIntent().getStringExtra("otherName");
    final String other = getIntent().getStringExtra("other");
    final boolean audio = getIntent().getBooleanExtra("audio", false);

    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    l.setBackgroundColor(Color.parseColor("#2A0A3A"));
    int p = Ui.dp(this, 28);
    l.setPadding(p, p, p, p);
    TextView icon = Ui.text(this, audio ? "📞" : "📹", 64, Color.WHITE);
    icon.setGravity(Gravity.CENTER);
    TextView n = Ui.text(this, name != null ? name : "दोस्त", 30, Color.WHITE);
    n.setGravity(Gravity.CENTER);
    TextView s = Ui.text(this, audio ? "ऑडियो कॉल आ रही है…" : "वीडियो कॉल आ रही है…", 18, Color.LTGRAY);
    s.setGravity(Gravity.CENTER);
    s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 48));
    l.addView(icon); l.addView(n); l.addView(s);

    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER);
    Button no = Ui.button(this, "✖ काटें", Ui.RED);
    Button yes = Ui.button(this, "✔ उठाएँ", Ui.GREEN);
    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1);
    bp.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
    row.addView(no, bp);
    row.addView(yes, new LinearLayout.LayoutParams(bp));
    l.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    setContentView(l);

    final Runnable answer = answerRun = () -> {
      Intent i = new Intent(this, CallActivity.class);
      i.putExtra("caller", false);
      i.putExtra("audio", audio);
      i.putExtra("callId", callId);
      i.putExtra("other", other);
      i.putExtra("otherName", name);
      startActivity(i);
      done();
    };
    if (callId == null) { finish(); return; }
    no.setOnClickListener(v -> {
      FirebaseFirestore.getInstance().collection("calls").document(callId).update("status", "rejected");
      done();
    });
    yes.setOnClickListener(v -> answer.run());
    // "✔ उठाएँ" pressed on the notification: answer straight away
    if (getIntent().getBooleanExtra("answer", false)) { answer.run(); return; }

    // v1.5: CallWatchService normally rings (looping, with vibration); only ring here if it is not running
    if (!CallWatchService.serviceRinging()) try {
      tone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
      if (tone != null) tone.play();
    } catch (Exception ignored) { }

    reg = FirebaseFirestore.getInstance().collection("calls").document(callId).addSnapshotListener((d, e) -> {
      if (d == null) return;
      String st = d.getString("status");
      if (!d.exists() || (st != null && !st.equals("ringing") && !st.equals("accepted"))) done();
    });
  }

  private Runnable answerRun;

  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (i != null && i.getBooleanExtra("answer", false) && answerRun != null) answerRun.run();
  }

  private void done() {
    if (tone != null) try { tone.stop(); } catch (Exception ignored) { }
    CallWatchService.stopRinging(this);
    finish();
  }

  @Override protected void onDestroy() {
    if (reg != null) reg.remove();
    if (tone != null) try { tone.stop(); } catch (Exception ignored) { }
    super.onDestroy();
  }
}
