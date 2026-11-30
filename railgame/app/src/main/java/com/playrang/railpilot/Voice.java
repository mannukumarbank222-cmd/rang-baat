package com.playrang.railpilot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayDeque;
import java.util.Locale;

/** Station announcements and cab radio through the phone's own text-to-speech (free, offline once voices are installed). */
final class Voice {
  private TextToSpeech tts;
  private boolean ready, speaking;
  private final ArrayDeque<String[]> queue = new ArrayDeque<>();
  private final Handler h = new Handler(Looper.getMainLooper());
  boolean hindiOk = true;

  static final Locale HI = new Locale("hi", "IN");
  static final Locale EN = new Locale("en", "IN");
  static final Locale PA = new Locale("pa", "IN");

  Voice(Context c) {
    tts = new TextToSpeech(c.getApplicationContext(), status -> {
      if (status != TextToSpeech.SUCCESS) return;
      int r = tts.setLanguage(HI);
      hindiOk = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
      tts.setSpeechRate(0.92f);
      tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
        @Override public void onStart(String id) { }
        @Override public void onDone(String id) { h.post(() -> { speaking = false; next(); }); }
        @Override public void onError(String id) { h.post(() -> { speaking = false; next(); }); }
      });
      h.post(() -> { ready = true; next(); });
    });
  }

  boolean busy() { return speaking || !queue.isEmpty(); }

  /** lang: "hi", "en" or "pa". */
  void say(String lang, String text) {
    h.post(() -> { queue.add(new String[]{lang, text}); next(); });
  }

  private Runnable chimeHook;
  void setChime(Runnable r) { chimeHook = r; }

  /** queue the railway chime; the next announcement waits until it has rung. */
  void chime() { h.post(() -> { queue.add(new String[]{"chime", ""}); next(); }); }

  void urgent(String text) {
    h.post(() -> {
      queue.clear();
      if (tts != null && ready) tts.stop();
      speaking = false;
      queue.add(new String[]{"hi", text});
      next();
    });
  }

  private void next() {
    if (!ready || speaking || queue.isEmpty() || tts == null) return;
    String[] u = queue.poll();
    if ("chime".equals(u[0])) {
      speaking = true;
      if (chimeHook != null) chimeHook.run();
      h.postDelayed(() -> { speaking = false; next(); }, 2300);
      return;
    }
    Locale l = "en".equals(u[0]) ? EN : "pa".equals(u[0]) ? PA : HI;
    int r = tts.setLanguage(l);
    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { next(); return; }
    speaking = true;
    tts.speak(u[1], TextToSpeech.QUEUE_ADD, null, "u" + System.nanoTime());
  }

  void shutdown() {
    if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
  }
}
