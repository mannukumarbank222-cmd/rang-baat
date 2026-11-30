package com.playrang.rangbaat;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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
  private static final int RC_IMG = 31;
  private final Map<String, Bitmap> cache = new HashMap<>();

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
    TextView audio = Ui.text(this, "📞", 24, Color.WHITE);
    audio.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
    audio.setContentDescription("ऑडियो कॉल");
    audio.setOnClickListener(v -> {
      Intent i = new Intent(this, CallActivity.class);
      i.putExtra("audio", true);
      i.putExtra("caller", true);
      i.putExtra("other", other);
      i.putExtra("otherName", otherName);
      startActivity(i);
    });
    bar.addView(audio);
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
    TextView photo = Ui.text(this, "🖼", 26, Color.DKGRAY);
    photo.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 10), 0);
    photo.setContentDescription("फोटो भेजें");
    photo.setOnClickListener(v -> {
      Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
      pick.setType("image/*");
      try { startActivityForResult(Intent.createChooser(pick, "फोटो चुनें"), RC_IMG); }
      catch (Exception e) { Toast.makeText(this, "फोटो नहीं खुल सकी", Toast.LENGTH_LONG).show(); }
    });
    bottom.addView(photo);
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
    Map<String, Object> m = new HashMap<>();
    m.put("text", t);
    post(m, t);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req != RC_IMG || res != RESULT_OK || data == null || data.getData() == null) return;
    final Uri uri = data.getData();
    Toast.makeText(this, "फोटो भेजी जा रही है…", Toast.LENGTH_SHORT).show();
    new Thread(() -> {
      String b64 = encode(uri);
      runOnUiThread(() -> {
        if (b64 == null) { Toast.makeText(this, "यह फोटो नहीं भेजी जा सकी", Toast.LENGTH_LONG).show(); return; }
        Map<String, Object> m = new HashMap<>();
        m.put("img", b64);
        post(m, "📷 फोटो");
      });
    }).start();
  }

  /** Shrinks the photo to fit Firestore's free tier (well under 1 MB per message). */
  private String encode(Uri uri) {
    try {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
      int sample = 1;
      while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 1024) sample *= 2;
      BitmapFactory.Options o2 = new BitmapFactory.Options();
      o2.inSampleSize = sample;
      Bitmap bm;
      try (InputStream in = getContentResolver().openInputStream(uri)) { bm = BitmapFactory.decodeStream(in, null, o2); }
      if (bm == null) return null;
      int max = Math.max(bm.getWidth(), bm.getHeight());
      if (max > 1024) {
        float f = 1024f / max;
        bm = Bitmap.createScaledBitmap(bm, Math.round(bm.getWidth() * f), Math.round(bm.getHeight() * f), true);
      }
      int q = 75;
      byte[] bytes;
      do {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.JPEG, q, out);
        bytes = out.toByteArray();
        q -= 15;
      } while (bytes.length > 350_000 && q > 20);
      if (bytes.length > 600_000) return null;
      return Base64.encodeToString(bytes, Base64.NO_WRAP);
    } catch (Exception e) {
      return null;
    }
  }

  private Bitmap bitmapOf(DocumentSnapshot d) {
    Bitmap b = cache.get(d.getId());
    if (b != null) return b;
    try {
      byte[] bytes = Base64.decode(d.getString("img"), Base64.DEFAULT);
      b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
      if (b != null) cache.put(d.getId(), b);
    } catch (Exception ignored) { }
    return b;
  }

  private void showFull(Bitmap b) {
    Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
    ImageView iv = new ImageView(this);
    iv.setImageBitmap(b);
    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
    iv.setBackgroundColor(Color.BLACK);
    iv.setOnClickListener(v -> dlg.dismiss());
    dlg.setContentView(iv);
    dlg.show();
  }

  private void post(Map<String, Object> m, String t) {
    long now = System.currentTimeMillis();
    m.put("from", me);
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
      View t;
      if (d.getString("img") != null) {
        ImageView iv = new ImageView(ChatActivity.this);
        final Bitmap bm = bitmapOf(d);
        iv.setImageBitmap(bm);
        iv.setAdjustViewBounds(true);
        iv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.62f));
        iv.setMaxHeight(Ui.dp(ChatActivity.this, 320));
        if (bm != null) iv.setOnClickListener(x -> showFull(bm));
        t = iv;
      } else {
        TextView tv = Ui.text(ChatActivity.this, d.getString("text"), 16, Color.BLACK);
        tv.setTextIsSelectable(true);
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.72f));
        t = tv;
      }
      Long ts = d.getLong("t");
      TextView time = Ui.text(ChatActivity.this, ts != null ? fmt.format(new Date(ts)) : "", 10, Color.GRAY);
      time.setGravity(Gravity.END);
      bubble.addView(t); bubble.addView(time);
      LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      row.addView(bubble, bp);
      return row;
    }
  }
}
