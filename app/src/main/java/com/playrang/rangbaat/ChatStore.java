package com.playrang.rangbaat;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.5: removing people / chats / app-call entries from the signed-in user's own lists.
 * Everything is kept per signed-in uid, so a different Gmail on the same phone has its own lists.
 */
final class ChatStore {
  private ChatStore() {}

  private static SharedPreferences hide(Context c) { return c.getSharedPreferences("listhide", Context.MODE_PRIVATE); }
  private static SharedPreferences clear(Context c) { return c.getSharedPreferences("chatclear", Context.MODE_PRIVATE); }

  // ---------- hidden people / chats ----------
  /** When (ms) this person was removed from my lists, or 0 if not hidden. */
  static long hiddenAt(Context c, String me, String other) { return hide(c).getLong("p_" + me + "_" + other, 0); }

  static void hidePerson(Context c, String me, String other, long when) {
    hide(c).edit().putLong("p_" + me + "_" + other, when).apply();
  }

  static void unhidePerson(Context c, String me, String other) {
    hide(c).edit().remove("p_" + me + "_" + other).apply();
  }

  /**
   * Clears the chat history with {@code other} from my view (same cleared-at mark ChatActivity uses, locally
   * and on the chat doc), deletes my own messages from Firestore, and hides the person/chat from my lists.
   */
  static void removeChat(Context c, String me, String other) {
    long now = System.currentTimeMillis();
    String chatId = Ui.chatId(me, other);
    clear(c).edit().putLong("clear_" + chatId, now).remove("hide_" + chatId).apply();
    hidePerson(c, me, other, now);
    FirebaseFirestore db = FirebaseFirestore.getInstance();
    // update() (not set) so no half-empty chat doc is created for people we never chatted with
    Map<String, Object> m = new HashMap<>();
    m.put("cleared_" + me, now);
    db.collection("chats").document(chatId).update(m);
    db.collection("chats").document(chatId).collection("messages").whereEqualTo("from", me).get()
        .addOnSuccessListener(qs -> {
          List<DocumentSnapshot> docs = qs.getDocuments();
          for (int i = 0; i < docs.size(); i += 400) {
            com.google.firebase.firestore.WriteBatch b = db.batch();
            for (DocumentSnapshot d : docs.subList(i, Math.min(docs.size(), i + 400))) b.delete(d.getReference());
            b.commit();
          }
        });
  }

  // ---------- app call history (top "कॉल" tab) ----------
  static boolean callHidden(Context c, String me, String callId, long created) {
    SharedPreferences p = hide(c);
    if (created > 0 && created <= p.getLong("callsall_" + me, 0)) return true;
    return p.getStringSet("calls_" + me, new HashSet<String>()).contains(callId);
  }

  static void hideCall(Context c, String me, String callId) {
    Set<String> s = new HashSet<>(hide(c).getStringSet("calls_" + me, new HashSet<String>()));
    s.add(callId);
    hide(c).edit().putStringSet("calls_" + me, s).apply();
  }

  static void hideAllCalls(Context c, String me, List<String> ids) {
    Set<String> s = new HashSet<>(hide(c).getStringSet("calls_" + me, new HashSet<String>()));
    s.addAll(ids);
    hide(c).edit().putLong("callsall_" + me, System.currentTimeMillis()).putStringSet("calls_" + me, s).apply();
  }
}
