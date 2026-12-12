package com.playrang.rangbaat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Buttons on the phone-call notification (answer / reject / hang up). */
public class CallActionReceiver extends BroadcastReceiver {
  static final String ANSWER = "com.playrang.rangbaat.ANSWER";
  static final String REJECT = "com.playrang.rangbaat.REJECT";
  static final String HANGUP = "com.playrang.rangbaat.HANGUP";

  @Override public void onReceive(Context c, Intent i) {
    String a = i.getAction();
    if (ANSWER.equals(a)) PhoneCallService.answer();
    else if (REJECT.equals(a)) PhoneCallService.reject();
    else if (HANGUP.equals(a)) PhoneCallService.hangup();
  }
}
