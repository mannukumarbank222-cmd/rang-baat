package com.playrang.rangbaat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared spam list inside Rang Baat's own Firestore ("spam" collection).
 * One document per number; "by" holds the uids of Rang Baat users who reported it.
 * A number counts as spam for everyone only after 3 different users reported it.
 */
final class SpamCloud {
  static final int MIN_REPORTS = 3;

  static void report(final Activity a, String raw) {
    final String n = Spam.norm(raw);
    if (n.length() < 3) { Toast.makeText(a, "यह नंबर रिपोर्ट नहीं हो सकता", Toast.LENGTH_SHORT).show(); return; }
    new AlertDialog.Builder(a).setTitle("⚠️ स्पैम रिपोर्ट: " + raw)
        .setMessage("यह नंबर आपके फ़ोन पर ब्लॉक हो जाएगा। 3 या ज़्यादा Rang Baat यूज़र्स रिपोर्ट करें तो बाकी यूज़र्स के लिए भी यह स्पैम माना जाएगा।\n\nसिर्फ़ असली स्पैम/फ्रॉड नंबर ही रिपोर्ट करें।")
        .setPositiveButton("रिपोर्ट करें", (d, w) -> send(a, n))
        .setNegativeButton("रद्द", null).show();
  }

  @SuppressWarnings("unchecked")
  private static void send(final Activity a, final String n) {
    Spam.addTo(a, "block", n);
    FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
    if (u == null) {
      Toast.makeText(a, "🚫 ब्लॉक हो गया। सबके साथ शेयर करने के लिए Rang Baat में Google से लॉगिन करें।", Toast.LENGTH_LONG).show();
      return;
    }
    final String uid = u.getUid();
    final FirebaseFirestore db = FirebaseFirestore.getInstance();
    final DocumentReference ref = db.collection("spam").document(n);
    db.runTransaction(tx -> {
      DocumentSnapshot d = tx.get(ref);
      List<String> by = null;
      Object o = d.exists() ? d.get("by") : null;
      if (o instanceof List) by = new ArrayList<>((List<String>) o);
      if (by == null) by = new ArrayList<>();
      if (!by.contains(uid)) by.add(uid);
      while (by.size() > 100) by.remove(0);
      Map<String, Object> m = new HashMap<>();
      m.put("num", n);
      m.put("by", by);
      m.put("n", by.size());
      m.put("updated", System.currentTimeMillis());
      tx.set(ref, m);
      return null;
    }).addOnSuccessListener(x -> Toast.makeText(a, "✔ रिपोर्ट हो गया और ब्लॉक कर दिया", Toast.LENGTH_SHORT).show())
      .addOnFailureListener(e -> Toast.makeText(a, "🚫 आपके फ़ोन पर ब्लॉक हो गया (ऑनलाइन रिपोर्ट नहीं हो पाई)", Toast.LENGTH_LONG).show());
  }

  /** Downloads numbers reported by 3+ users into the local cache (used by the call blocker offline). */
  static void sync(Context ctx, boolean force) {
    final Context c = ctx.getApplicationContext();
    if (!Spam.get(c, Spam.CLOUD)) return;
    if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
    long last = Spam.prefs(c).getLong("cloudAt", 0);
    if (!force && System.currentTimeMillis() - last < 6 * 3600 * 1000L) return;
    try {
      FirebaseFirestore.getInstance().collection("spam").whereGreaterThanOrEqualTo("n", MIN_REPORTS).limit(3000).get()
          .addOnSuccessListener(qs -> {
            Set<String> s = new HashSet<>();
            for (DocumentSnapshot d : qs.getDocuments()) {
              Object by = d.get("by");
              if (by instanceof List && ((List<?>) by).size() >= MIN_REPORTS) s.add(d.getId());
            }
            Spam.setCloud(c, s);
          });
    } catch (Exception ignored) { }
  }

  private SpamCloud() {}
}
