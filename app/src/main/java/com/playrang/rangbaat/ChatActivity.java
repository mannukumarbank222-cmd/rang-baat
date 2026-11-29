package com.playrang.rangbaat;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ChatActivity extends Activity {
  private FirebaseFirestore db;
  private String me, other, otherName, chatId;
  private ListenerRegistration reg;
  private final List<DocumentSnapshot> msgs = new ArrayList<>();
  private MsgAdapter adapter;
  private ListView list;
  private EditText input;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (FirebaseAuth.getInstance().getCurrentUser() == null) { finish(); return; }
    db = FirebaseFirestore.getInstance();
    me = FirebaseAuth.getInstance().getCurrentUser().getUid();
    other = getIntent().getStringExtra("other");
    otherName = getIntent().getStringExtra("otherName");
    if (otherName == null) otherName = "दोस्त";
    chatId = Ui.chatId(me, other);

    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setFitsSystemWindows(true);

    LinearLayout bar = new LinearLayout(this);
    bar.setBackgroundColor(Ui.PURPLE);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    TextView back = Ui.text(this, "←", 24, Color.WHITE);
    back.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
    back.setOnClickListener(v -> finish());
    bar.addView(back);
    TextView h = Ui.header(this, otherName);
    h.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14));
    h.setSingleLine(true);
    bar.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    TextView video = Ui.text(this, "📹", 26, Color.WHITE);
    video.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
    video.setContentDescription("वीडियो कॉल");
    video.setOnClickListener(v -> {
      Intent i = new Intent(this, CallActivity.class);
      i.putExtra("caller", true);
      i.putExtra("other", other);
      i.putExtra("otherName", otherName);
      startActivity(i);
    });
    bar.addView(video);
    col.addView(bar);

    list = new ListView(this);
    list.setDivider(null);
    list.setTranscriptMode(ListView.TRANSCRIPT_MODE_ALWAYS_SCROLL);
    list.setStackFromBottom(true);
    int lp = Ui.dp(this, 8);
    list.setPadding(lp, lp, lp, lp);
    list.setClipToPadding(false);
    adapter = new MsgAdapter();
    list.setAdapter(adapter);
    col.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

    LinearLayout bottom = new LinearLayout(this);
    bottom.setGravity(Gravity.CENTER_VERTICAL);
    bottom.setBackgroundColor(Color.WHITE);
    int p = Ui.dp(this, 8);
    bottom.setPadding(p, p, p, p);
    input = new EditText(this);
    input.setHint("मैसेज लिखें…");
    input.setMaxLines(4);
    input.setMinHeight(Ui.dp(this, 48));
    bottom.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    Button send = Ui.button(this, "भेजें", Ui.PURPLE);
    send.setOnClickListener(v -> send());
    bottom.addView(send, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 48)));
    col.addView(bottom);
    setContentView(col);

    reg = db.collection("chats").document(chatId).collection("messages").orderBy("t", Query.Direction.ASCENDING).limitToLast(300)
        .addSnapshotListener((qs, e) -> {
          if (e != null) { Toast.makeText(this, "मैसेज लोड नहीं हुए: " + e.getMessage(), Toast.LENGTH_LONG).show(); return; }
          if (qs == null) return;
          msgs.clear();
          msgs.addAll(qs.getDocuments());
          adapter.notifyDataSetChanged();
          if (!msgs.isEmpty()) list.setSelection(msgs.size() - 1);
        });
  }

  private void send() {
    String t = input.getText().toString().trim();
    if (t.isEmpty()) return;
    input.setText("");
    long now = System.currentTimeMillis();
    Map<String, Object> m = new HashMap<>();
    m.put("from", me);
    m.put("text", t);
    m.put("t", now);
    // make sure the chat doc exists (both members) before writing the message
    Map<String, Object> c = new HashMap<>();
    List<String> members = new ArrayList<>();
    members.add(me); members.add(other);
    c.put("members", members);
    c.put("last", t.length() > 60 ? t.substring(0, 60) + "…" : t);
    c.put("updated", now);
    c.put("lastFrom", me);
    db.collection("chats").document(chatId).set(c, SetOptions.merge()).addOnCompleteListener(x ->
        db.collection("chats").document(chatId).collection("messages").add(m)
            .addOnFailureListener(e -> Toast.makeText(this, "नहीं भेजा गया: " + e.getMessage(), Toast.LENGTH_LONG).show()));
  }

  @Override protected void onResume() { super.onResume(); CallWatchService.openChat = chatId; }
  @Override protected void onPause() { CallWatchService.openChat = null; super.onPause(); }

  @Override protected void onDestroy() {
    if (reg != null) reg.remove();
    super.onDestroy();
  }

  private class MsgAdapter extends BaseAdapter {
    private final SimpleDateFormat fmt = new SimpleDateFormat("h:mm a", Locale.getDefault());
    @Override public int getCount() { return msgs.size(); }
    @Override public Object getItem(int i) { return msgs.get(i); }
    @Override public long getItemId(int i) { return i; }
    @Override public View getView(int i, View cv, ViewGroup parent) {
      DocumentSnapshot d = msgs.get(i);
      boolean mine = me.equals(d.getString("from"));
      LinearLayout row = new LinearLayout(ChatActivity.this);
      row.setGravity(mine ? Gravity.END : Gravity.START);
      int v = Ui.dp(ChatActivity.this, 3);
      row.setPadding(0, v, 0, v);
      LinearLayout bubble = new LinearLayout(ChatActivity.this);
      bubble.setOrientation(LinearLayout.VERTICAL);
      int p = Ui.dp(ChatActivity.this, 10);
      bubble.setPadding(p + 2, p - 2, p + 2, p - 4);
      bubble.setBackground(Ui.round(ChatActivity.this, mine ? Color.parseColor("#E1BEE7") : Color.WHITE, 14));
      TextView t = Ui.text(ChatActivity.this, d.getString("text"), 16, Color.BLACK);
      t.setTextIsSelectable(true);
      Long ts = d.getLong("t");
      TextView time = Ui.text(ChatActivity.this, ts != null ? fmt.format(new Date(ts)) : "", 10, Color.GRAY);
      time.setGravity(Gravity.END);
      bubble.addView(t); bubble.addView(time);
      LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.72f));
      row.addView(bubble, bp);
      return row;
    }
  }
}
