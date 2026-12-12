package com.playrang.rangbaat;

/** Firebase project values (Rang Baat, free Spark plan). */
final class Config {
  static final String PROJECT_ID = "rang-baat";
  static final String APP_ID = "1:764330004371:android:a57ccc68303fd76692a266";
  static final String API_KEY = "__API_KEY__";
  static final String SENDER_ID = "764330004371";
  static final String WEB_CLIENT_ID = "764330004371-r2ktbitr6ksphkoq1120i2e4ae8rq15v.apps.googleusercontent.com";
  /** v1.5: HTTPS endpoint that sends the FCM "incoming call" push (empty = not set up yet; calls still ring via CallWatchService). */
  static final String PUSH_URL = "https://vqmcdwttexnzcammzhpe.supabase.co/functions/v1/rangbaat-call-push";
  private Config() {}
}
