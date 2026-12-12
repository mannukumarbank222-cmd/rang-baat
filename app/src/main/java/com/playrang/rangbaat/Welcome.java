package com.playrang.rangbaat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseUser;

import java.util.Locale;

/** v1.5: spoken Hindi welcome + feature tour after a Google sign-in (Android TextToSpeech, hi-IN). */
final class Welcome {
  static final String TOUR = "Rang Baat में आप दोस्तों से चैट, ऑडियो और वीडियो कॉल कर सकते हैं। "
      + "फ़ोन टैब से कोई भी नंबर डालकर कॉल लगाइए। "
      + "सुरक्षा टैब अनजान और स्पैम कॉल को बिना घंटी बजे अपने-आप रोकता है — अनजान नंबर दिन में सिर्फ़ छह बार कॉल कर सकता है, और सरकारी व टोल-फ़्री नंबर हमेशा चलते हैं। "
      + "चैट और कॉल हिस्ट्री आप कभी भी मिटा सकते हैं।";

  private final Activity a;
  private TextToSpeech tts;
  private boolean ready, hindi;
  private String pending;
  private AlertDialog dlg;
  Runnable afterClose;   // e.g. the ring-setup checklist, shown once the welcome card is closed

  boolean isShowing() { return dlg != null && dlg.isShowing(); }

  Welcome(Activity a) { this.a = a; }

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("welcome", Context.MODE_PRIVATE); }
  static boolean voiceOn(Context c) { return prefs(c).getBoolean("voice_on", true); }
  static void setVoiceOn(Context c, boolean on) { prefs(c).edit().putBoolean("voice_on", on).apply(); }

  static String nameOf(FirebaseUser u) {
    if (u == null) return "दोस्त";
    String n = u.getDisplayName();
    if (n != null && !n.trim().isEmpty()) return n.trim();
    String e = u.getEmail();
    if (e != null && e.contains("@")) return e.substring(0, e.indexOf('@'));
    return "दोस्त";
  }

  static String message(FirebaseUser u) {
    return "नमस्ते " + nameOf(u) + "! Rang Baat में आपका स्वागत है।\n\n" + TOUR;
  }

  /** Shows the welcome card and speaks it (if {@code speak}). */
  void show(FirebaseUser u, boolean speak) {
    final String msg = message(u);
    if (dlg != null && dlg.isShowing()) dlg.dismiss();
    TextView tv = Ui.text(a, msg, 16, Ui.INK);
    int p = Ui.dp(a, 22);
    tv.setPadding(p, Ui.dp(a, 8), p, Ui.dp(a, 8));
    tv.setLineSpacing(0, 1.15f);
    ScrollView sv = new ScrollView(a);
    sv.addView(tv);
    dlg = new AlertDialog.Builder(a).setTitle("🙏 स्वागत है").setView(sv)
        .setPositiveButton("🔊 फिर सुनें", null)
        .setNegativeButton("बंद करें", null)
        .create();
    dlg.setOnShowListener(x -> {
      Button again = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
      again.setTextColor(Ui.PURPLE);
      again.setOnClickListener(v -> speak(msg)); // keep the card open
      dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.DKGRAY);
    });
    dlg.setOnDismissListener(x -> {
      stop();
      if (afterClose != null) { Runnable r = afterClose; afterClose = null; try { r.run(); } catch (Exception ignored) { } }
    });
    try { dlg.show(); } catch (Exception ignored) { }
    if (speak) speak(msg);
  }

  void speak(String text) {
    if (tts == null) {
      pending = text;
      try {
        tts = new TextToSpeech(a.getApplicationContext(), status -> a.runOnUiThread(() -> onInit(status)));
      } catch (Exception e) {
        tts = null;
        toast("आवाज़ (Text-to-Speech) शुरू नहीं हो पाई");
      }
      return;
    }
    if (!ready) { pending = text; return; }
    say(text);
  }

  private void onInit(int status) {
    if (status != TextToSpeech.SUCCESS || tts == null) {
      toast("आवाज़ (Text-to-Speech) उपलब्ध नहीं है — Google Text-to-Speech ऐप इंस्टॉल/चालू करें");
      return;
    }
    ready = true;
    int r = TextToSpeech.LANG_NOT_SUPPORTED;
    try { r = tts.setLanguage(new Locale("hi", "IN")); } catch (Exception ignored) { }
    hindi = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
    if (pending != null) { String t = pending; pending = null; say(t); }
  }

  private void say(String text) {
    if (!hindi) {
      toast("हिंदी आवाज़ नहीं मिली। Settings → Google Text-to-Speech में हिंदी (भारत) आवाज़ इंस्टॉल करें।");
      return;
    }
    tts.stop();
    // speak sentence by sentence (short utterances are more reliable on some engines)
    String[] parts = text.replace("\n", " ").split("(?<=[।!?])\\s*");
    boolean first = true;
    for (String s : parts) {
      if (s.trim().isEmpty()) continue;
      tts.speak(s.trim(), first ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "w" + s.hashCode());
      first = false;
    }
  }

  void stop() { if (tts != null) try { tts.stop(); } catch (Exception ignored) { } }

  void shutdown() {
    if (dlg != null && dlg.isShowing()) try { dlg.dismiss(); } catch (Exception ignored) { }
    if (tts != null) try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
    tts = null; ready = false;
  }

  private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }
}
