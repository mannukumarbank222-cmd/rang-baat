package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
  private static final int RC_SIGN_IN = 11;
  private static final int RC_PERMS = 12;

  private FirebaseAuth auth;
  private FirebaseFirestore db;
  private GoogleSignInClient gsc;
  private ListenerRegistration chatsReg;
  private final List<DocumentSnapshot> chats = new ArrayList<>();
  private ChatAdapter adapter;
  private TextView empty;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    auth = FirebaseAuth.getInstance();
    db = FirebaseFirestore.getInstance();
    GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(Config.WEB_CLIENT_ID).requestEmail().build();
    gsc = GoogleSignIn.getClient(this, gso);
    if (auth.getCurrentUser() == null) showLogin(); else showHome();
  }

  // ---------- Login ----------
  private void showLogin() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    int p = Ui.dp(this, 32);
    l.setPadding(p, p, p, p);
    TextView logo = Ui.text(this, "💬📹", 56, Color.BLACK);
    logo.setGravity(Gravity.CENTER);
    TextView title = Ui.text(this, "Rang Baat", 32, Ui.PURPLE);
    title.setGravity(Gravity.CENTER);
    TextView sub = Ui.text(this, "अपनों से मैसेज और वीडियो कॉल पर बात करें — बिल्कुल मुफ़्त", 16, Color.DKGRAY);
    sub.setGravity(Gravity.CENTER);
    sub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 32));
    Button g = Ui.button(this, "Google से लॉगिन करें", Ui.PURPLE);
    g.setOnClickListener(v -> startActivityForResult(gsc.getSignInIntent(), RC_SIGN_IN));
    l.addView(logo); l.addView(title); l.addView(sub);
    l.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));
    setContentView(l);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req != RC_SIGN_IN) return;
    try {
      GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class);
      AuthCredential cred = GoogleAuthProvider.getCredential(acc.getIdToken(), null);
      auth.signInWithCredential(cred).addOnCompleteListener(this, t -> {
        if (t.isSuccessful()) { saveProfile(); showHome(); }
        else toast("लॉगिन नहीं हुआ: " + (t.getException() != null ? t.getException().getMessage() : ""));
      });
    } catch (ApiException e) {
      toast("Google लॉगिन रद्द या फेल (कोड " + e.getStatusCode() + ")");
    }
  }

  private void saveProfile() {
    FirebaseUser u = auth.getCurrentUser();
    if (u == null) return;
    Map<String, Object> m = new HashMap<>();
    m.put("uid", u.getUid());
    m.put("name", u.getDisplayName() != null ? u.getDisplayName() : "दोस्त");
    m.put("email", u.getEmail() != null ? u.getEmail().toLowerCase(Locale.ROOT) : "");
    m.put("photo", u.getPhotoUrl() != null ? u.getPhotoUrl().toString() : "");
    db.collection("users").document(u.getUid()).set(m, SetOptions.merge());
  }

  // ---------- Home (chat list) ----------
  private void showHome() {
    FirebaseUser me = auth.getCurrentUser();
    saveProfile();
    FrameLayout root = new FrameLayout(this);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setFitsSystemWindows(true);

    LinearLayout bar = new LinearLayout(this);
    bar.setBackgroundColor(Ui.PURPLE);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    TextView h = Ui.header(this, "Rang Baat");
    bar.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    TextView menu = Ui.text(this, "⋮", 26, Color.WHITE);
    menu.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
    menu.setOnClickListener(v -> showMenu());
    bar.addView(menu);
    col.addView(bar);

    TextView meLine = Ui.text(this, "आप: " + (me.getEmail() != null ? me.getEmail() : ""), 13, Color.DKGRAY);
    meLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
    col.addView(meLine);

    FrameLayout listWrap = new FrameLayout(this);
    ListView list = new ListView(this);
    list.setDividerHeight(1);
    adapter = new ChatAdapter();
    list.setAdapter(adapter);
    list.setOnItemClickListener((p, v, pos, id) -> openChat(chats.get(pos)));
    listWrap.addView(list);
    empty = Ui.text(this, "अभी कोई बातचीत नहीं है।\nनीचे ➕ दबाकर दोस्त का Gmail डालें।\n(दोस्त ने भी Rang Baat में लॉगिन किया हो)", 16, Color.GRAY);
    empty.setGravity(Gravity.CENTER);
    listWrap.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    col.addView(listWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    root.addView(col);

    Button fab = Ui.button(this, "➕  नया चैट", Ui.PINK);
    FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 52), Gravity.BOTTOM | Gravity.END);
    fp.setMargins(0, 0, Ui.dp(this, 20), Ui.dp(this, 28));
    fab.setOnClickListener(v -> newChatDialog());
    root.addView(fab, fp);
    setContentView(root);

    listenChats(me.getUid());
    askPermissions();
  }

  private void listenChats(String uid) {
    if (chatsReg != null) chatsReg.remove();
    chatsReg = db.collection("chats").whereArrayContains("members", uid)
        .addSnapshotListener((QuerySnapshot qs, com.google.firebase.firestore.FirebaseFirestoreException e) -> {
          if (qs == null) return;
          chats.clear();
          chats.addAll(qs.getDocuments());
          Collections.sort(chats, (a, b) -> Long.compare(ts(b), ts(a)));
          adapter.notifyDataSetChanged();
          empty.setVisibility(chats.isEmpty() ? View.VISIBLE : View.GONE);
        });
  }

  private static long ts(DocumentSnapshot d) {
    Long v = d.getLong("updated");
    return v == null ? 0 : v;
  }

  private void openChat(DocumentSnapshot chat) {
    String me = auth.getCurrentUser().getUid();
    String other = otherUid(chat, me);
    Intent i = new Intent(this, ChatActivity.class);
    i.putExtra("other", other);
    i.putExtra("otherName", nameOf(chat, other));
    startActivity(i);
  }

  @SuppressWarnings("unchecked")
  static String nameOf(DocumentSnapshot chat, String uid) {
    Object n = chat.get("names");
    if (n instanceof Map) { Object v = ((Map<String, Object>) n).get(uid); if (v != null) return v.toString(); }
    return "दोस्त";
  }

  @SuppressWarnings("unchecked")
  static String otherUid(DocumentSnapshot chat, String me) {
    List<String> m = (List<String>) chat.get("members");
    if (m != null) for (String s : m) if (!s.equals(me)) return s;
    return me;
  }

  private void newChatDialog() {
    final EditText in = new EditText(this);
    in.setHint("दोस्त का Gmail (जैसे ram@gmail.com)");
    in.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_CLASS_TEXT);
    int p = Ui.dp(this, 20);
    LinearLayout w = new LinearLayout(this);
    w.setPadding(p, p / 2, p, 0);
    w.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(this).setTitle("नया चैट").setView(w)
        .setPositiveButton("खोजें", (d, x) -> findUser(in.getText().toString().trim().toLowerCase(Locale.ROOT)))
        .setNegativeButton("रद्द", null).show();
  }

  private void findUser(String email) {
    if (email.isEmpty()) return;
    db.collection("users").whereEqualTo("email", email).limit(1).get().addOnSuccessListener(qs -> {
      if (qs.isEmpty()) { toast("यह Gmail Rang Baat पर नहीं मिला। दोस्त से पहले ऐप में लॉगिन करवाएँ।"); return; }
      DocumentSnapshot u = qs.getDocuments().get(0);
      FirebaseUser me = auth.getCurrentUser();
      if (u.getId().equals(me.getUid())) { toast("यह आपका ही Gmail है 🙂"); return; }
      String id = Ui.chatId(me.getUid(), u.getId());
      Map<String, Object> names = new HashMap<>();
      names.put(me.getUid(), me.getDisplayName() != null ? me.getDisplayName() : "दोस्त");
      names.put(u.getId(), u.getString("name") != null ? u.getString("name") : email);
      Map<String, Object> c = new HashMap<>();
      List<String> members = new ArrayList<>();
      members.add(me.getUid()); members.add(u.getId());
      c.put("members", members);
      c.put("names", names);
      c.put("updated", System.currentTimeMillis());
      db.collection("chats").document(id).set(c, SetOptions.merge()).addOnCompleteListener(t -> {
        Intent i = new Intent(this, ChatActivity.class);
        i.putExtra("other", u.getId());
        i.putExtra("otherName", (String) names.get(u.getId()));
        startActivity(i);
      });
    }).addOnFailureListener(e -> toast("खोज नहीं हो पाई: " + e.getMessage()));
  }

  private void showMenu() {
    String[] items = {"लॉग आउट"};
    new AlertDialog.Builder(this).setItems(items, (d, w) -> {
      stopService(new Intent(this, CallWatchService.class));
      auth.signOut();
      gsc.signOut();
      if (chatsReg != null) chatsReg.remove();
      showLogin();
    }).show();
  }

  private void askPermissions() {
    List<String> need = new ArrayList<>();
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      need.add(Manifest.permission.POST_NOTIFICATIONS);
    if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
      need.add(Manifest.permission.CAMERA);
    if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
      need.add(Manifest.permission.RECORD_AUDIO);
    if (!need.isEmpty() && Build.VERSION.SDK_INT >= 23) requestPermissions(need.toArray(new String[0]), RC_PERMS);
    else startWatch();
  }

  @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
    super.onRequestPermissionsResult(req, p, r);
    startWatch();
  }

  private void startWatch() {
    Intent s = new Intent(this, CallWatchService.class);
    try {
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
    } catch (Exception ignored) { }
  }

  @Override protected void onDestroy() {
    if (chatsReg != null) chatsReg.remove();
    super.onDestroy();
  }

  private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

  private class ChatAdapter extends BaseAdapter {
    private final SimpleDateFormat fmt = new SimpleDateFormat("d MMM, h:mm a", new Locale("hi", "IN"));
    @Override public int getCount() { return chats.size(); }
    @Override public Object getItem(int i) { return chats.get(i); }
    @Override public long getItemId(int i) { return i; }
    @Override public View getView(int i, View cv, ViewGroup parent) {
      LinearLayout row = new LinearLayout(MainActivity.this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      int p = Ui.dp(MainActivity.this, 14);
      row.setPadding(p, p, p, p);
      row.setMinimumHeight(Ui.dp(MainActivity.this, 72));
      DocumentSnapshot c = chats.get(i);
      String me = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "";
      String name = nameOf(c, otherUid(c, me));
      TextView av = Ui.text(MainActivity.this, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), 20, Color.WHITE);
      av.setGravity(Gravity.CENTER);
      av.setBackground(Ui.round(MainActivity.this, Ui.PURPLE, 24));
      int s = Ui.dp(MainActivity.this, 48);
      row.addView(av, new LinearLayout.LayoutParams(s, s));
      LinearLayout t = new LinearLayout(MainActivity.this);
      t.setOrientation(LinearLayout.VERTICAL);
      t.setPadding(p, 0, 0, 0);
      TextView n = Ui.text(MainActivity.this, name, 17, Color.BLACK);
      String last = c.getString("last");
      TextView l = Ui.text(MainActivity.this, last != null ? last : "बात शुरू करें 👋", 14, Color.GRAY);
      l.setSingleLine(true);
      t.addView(n); t.addView(l);
      row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
      long u = ts(c);
      if (u > 0) row.addView(Ui.text(MainActivity.this, fmt.format(new Date(u)), 11, Color.GRAY));
      return row;
    }
  }
}
