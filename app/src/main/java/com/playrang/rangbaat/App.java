package com.playrang.rangbaat;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;

public class App extends Application {
  static final String CH_CALL = "calls";
  /** v1.5: fresh channel for ringing Rang Baat calls (old channel settings are frozen on phones that had v1.0–1.4). */
  static final String CH_RING = "incoming_call_v15";
  static final String CH_WATCH = "watch";
  static final String CH_MSG = "messages";
  static final String CH_PHONE = "phone_in";
  static final String CH_ONGOING = "phone_ongoing";
  static final String CH_BLOCKED = "blocked";

  @Override public void onCreate() {
    super.onCreate();
    if (FirebaseApp.getApps(this).isEmpty()) {
      FirebaseOptions o = new FirebaseOptions.Builder()
          .setProjectId(Config.PROJECT_ID)
          .setApplicationId(Config.APP_ID)
          .setApiKey(Config.API_KEY)
          .setGcmSenderId(Config.SENDER_ID)
          .build();
      FirebaseApp.initializeApp(this, o);
    }
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationManager nm = getSystemService(NotificationManager.class);
      NotificationChannel c = new NotificationChannel(CH_CALL, "वीडियो कॉल", NotificationManager.IMPORTANCE_HIGH);
      c.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
          new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
      c.enableVibration(true);
      nm.createNotificationChannel(c);
      NotificationChannel r = new NotificationChannel(CH_RING, "आने वाली Rang Baat कॉल (घंटी)", NotificationManager.IMPORTANCE_HIGH);
      r.setDescription("दोस्त की ऑडियो/वीडियो कॉल पर पूरी स्क्रीन और घंटी");
      // The ringtone + vibration are played (looping) by CallWatchService on the ring stream and stop the
      // moment the call is answered / declined / cancelled, so the channel itself does not add a second sound.
      r.setSound(null, null);
      r.enableVibration(false);
      r.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
      r.setBypassDnd(true);
      nm.createNotificationChannel(r);
      NotificationChannel m = new NotificationChannel(CH_MSG, "नए मैसेज", NotificationManager.IMPORTANCE_HIGH);
      nm.createNotificationChannel(m);
      NotificationChannel w = new NotificationChannel(CH_WATCH, "कॉल के लिए तैयार", NotificationManager.IMPORTANCE_MIN);
      w.setShowBadge(false);
      nm.createNotificationChannel(w);
      // Phone-call ringing is played by Android itself, so this channel stays silent.
      NotificationChannel pin = new NotificationChannel(CH_PHONE, "फ़ोन कॉल (आने वाली)", NotificationManager.IMPORTANCE_HIGH);
      pin.setSound(null, null);
      pin.enableVibration(false);
      nm.createNotificationChannel(pin);
      NotificationChannel on = new NotificationChannel(CH_ONGOING, "चल रही फ़ोन कॉल", NotificationManager.IMPORTANCE_LOW);
      nm.createNotificationChannel(on);
      NotificationChannel bl = new NotificationChannel(CH_BLOCKED, "रोकी गई कॉल (स्पैम)", NotificationManager.IMPORTANCE_LOW);
      nm.createNotificationChannel(bl);
    }
  }
}
