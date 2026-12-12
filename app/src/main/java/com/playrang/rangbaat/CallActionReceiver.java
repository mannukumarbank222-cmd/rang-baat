package com.playrang.rangbaat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Buttons on the phone-call notification (answer / reject / hang up). */
public class CallActionReceiver extends BroadcastReceiver {
  static final String ANSWER = "com.playrang.rangbaat.ANSWER";
  static final String REJECT = "com.playrang.rangbaat.REJECT";
  static final String HANGUP = "com.playrang.rangbaat.HANGUP";
  static final String DECLINE_APP = "com.playrang.rangbaat.DECLINE_APP"; // v1.5: Rang Baat (internet) call "काटें"

  @Override public void onReceive(Context c, Intent i) {
    String a = i.getAction();
    if (ANSWER.equals(a)) PhoneCallService.answer();
    else if (REJECT.equals(a)) PhoneCallService.reject();
    else if (HANGUP.equals(a)) PhoneCallService.hangup();
    else if (DECLINE_APP.equals(a)) {
      String id = i.getStringExtra("callId");
      CallWatchService.stopRinging(c);
      if (id != null) com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("calls").document(id).update("status", "rejected");
    }
  }
}
