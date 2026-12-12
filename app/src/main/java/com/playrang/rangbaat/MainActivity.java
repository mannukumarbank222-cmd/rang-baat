package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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
import com.google.firebase.firestore.FieldValue;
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
    Button ph = Ui.button(this, "📞 फ़ोन और 🛡 कॉल सुरक्षा (बिना लॉगिन)", Ui.GREEN);
    ph.setTextSize(14);
    ph.setOnClickListener(v -> startActivity(new Intent(this, DialerActivity.class)));
    LinearLayout.LayoutParams phl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52));
    phl.setMargins(0, Ui.dp(this, 14), 0, 0);
    l.addView(ph, phl);
    setContentView(l);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req != RC_SIGN_IN) { refreshSection(); return; }
    try {
      GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class);
      AuthCredential cred = GoogleAuthProvider.getCredential(acc.getIdToken(), null);
      auth.signInWithCredential(cred).addOnCompleteListener(this, t -> {
        if (t.isSuccessful()) {
          saveProfile();
          // v1.5: spoken Hindi welcome on every fresh Google sign-in (also when switching Gmail)
          if (Welcome.voiceOn(this)) welcome().show(auth.getCurrentUser(), true);
          showHome();
        }
        else toast("लॉगिन नहीं हुआ: " + (t.getException() != null ? t.getException().getMessage() : ""));
      });
    } catch (ApiException e) {
      toast("Google लॉगिन रद्द या फेल (कोड " + e.getStatusCode() + ")");
    }
  }

  private Welcome welcome;
  private Welcome welcome() { if (welcome == null) welcome = new Welcome(this); return welcome; }

  private void saveProfile() {
    FirebaseUser u = auth.getCurrentUser();
    if (u == null) return;
    final com.google.firebase.firestore.DocumentReference ref = db.collection("users").document(u.getUid());
    final String photo = u.getPhotoUrl() != null ? u.getPhotoUrl().toString() : "";
    ref.get().addOnCompleteListener(t -> {
      DocumentSnapshot d = t.isSuccessful() ? t.getResult() : null;
      String name = d != null && d.exists() && d.getString("name") != null ? d.getString("name")
          : (u.getDisplayName() != null ? u.getDisplayName() : "दोस्त");
      Map<String, Object> m = new HashMap<>();
      m.put("uid", u.getUid());
      m.put("name", name);
      m.put("photo", photo);
      ref.set(m, SetOptions.merge()); // merge: keep the fcm token field (v1.5)
      myName = name;
      if (meLine != null) meLine.setText("आप: " + name);
    });
    if (u.getEmail() != null) {
      Map<String, Object> e = new HashMap<>();
      e.put("uid", u.getUid());
      db.collection("emails").document(u.getEmail().toLowerCase(Locale.ROOT)).set(e);
    }
  }

  // ---------- Home: tabs Chat / Log / Call ----------
  private int tab = 0;
  private final List<DocumentSnapshot> people = new ArrayList<>();
  private final List<DocumentSnapshot> calls = new ArrayList<>();
  private final Map<String, DocumentSnapshot> callMap = new HashMap<>();
  private ListenerRegistration peopleReg, callsOutReg, callsInReg;
  private TextView[] tabs;
  private ListView list;
  private RowAdapter rows;
  private TextView meLine;
  private String myName;
  private String query = "";
  private final List<DocumentSnapshot> shown = new ArrayList<>();

  private void showHome() {
    FirebaseUser me = auth.getCurrentUser();
    saveProfile();
    LinearLayout outer = new LinearLayout(this);
    outer.setOrientation(LinearLayout.VERTICAL);
    outer.setFitsSystemWindows(true);
    FrameLayout root = new FrameLayout(this);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);

    LinearLayout bar = new LinearLayout(this);
    topBar = bar;
    bar.setBackgroundColor(Ui.PURPLE);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    TextView h = Ui.header(this, "Rang Baat");
    bar.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    TextView menu = Ui.text(this, "⋮", 26, Color.WHITE);
    menu.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
    menu.setOnClickListener(v -> showMenu());
    bar.addView(menu);
    outer.addView(bar);

    LinearLayout tabBar = new LinearLayout(this);
    tabBar.setBackgroundColor(Ui.PURPLE);
    String[] names = {"💬 चैट", "👥 लोग", "📹 कॉल"};
    tabs = new TextView[3];
    for (int i = 0; i < 3; i++) {
      final int k = i;
      TextView t = Ui.text(this, names[i], 16, Color.WHITE);
      t.setGravity(Gravity.CENTER);
      t.setMinHeight(Ui.dp(this, 48));
      t.setOnClickListener(v -> selectTab(k));
      tabs[i] = t;
      tabBar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }
    col.addView(tabBar);

    meLine = Ui.text(this, "आप: " + (myName != null ? myName : (me.getDisplayName() != null ? me.getDisplayName() : "")), 13, Color.DKGRAY);
    meLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 2));
    col.addView(meLine);
    EditText search = new EditText(this);
    search.setHint("🔍 नाम से खोजें…");
    search.setSingleLine(true);
    search.setTextSize(15);
    search.setBackground(Ui.round(this, Color.WHITE, 22));
    int sp = Ui.dp(this, 14);
    search.setPadding(sp, Ui.dp(this, 8), sp, Ui.dp(this, 8));
    search.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
      @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
      @Override public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); refresh(); }
    });
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44));
    slp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 6));
    col.addView(search, slp);
    clearAllLine = Ui.text(this, "", 13, Ui.DANGER);
    clearAllLine.setGravity(Gravity.END);
    clearAllLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 18), Ui.dp(this, 4));
    clearAllLine.setOnClickListener(v -> { if (tab == 2) confirmClearCalls(); else confirmClearAllChats(); });
    col.addView(clearAllLine);

    FrameLayout listWrap = new FrameLayout(this);
    list = new ListView(this);
    list.setDividerHeight(1);
    list.setPadding(0, 0, 0, Ui.dp(this, 90));
    list.setClipToPadding(false);
    rows = new RowAdapter();
    list.setAdapter(rows);
    listWrap.addView(list);
    empty = Ui.text(this, "", 16, Color.GRAY);
    empty.setGravity(Gravity.CENTER);
    int ep = Ui.dp(this, 24);
    empty.setPadding(ep, ep, ep, ep);
    listWrap.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    col.addView(listWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    root.addView(col);

    Button fab = Ui.button(this, "➕  दोस्त जोड़ें", Ui.PURPLE);
    fab.setElevation(Ui.dp(this, 6));
    FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 52), Gravity.BOTTOM | Gravity.END);
    fp.setMargins(0, 0, Ui.dp(this, 20), Ui.dp(this, 28));
    fab.setOnClickListener(v -> newChatDialog());
    root.addView(fab, fp);
    body = new FrameLayout(this);
    chatSection = root;
    body.addView(root);
    phoneView = null;
    protectView = null;
    outer.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    nav = Ui.bottomNav(this, outer, new String[]{"💬 चैट", "📞 फ़ोन", "🛡️ सुरक्षा"}, this::showSection);
    setContentView(outer);
    showSection(0);

    listenAll(me.getUid());
    selectTab(0);
    CallWatchService.start(this); // v1.5: listener for incoming calls runs right after login
    askPermissions();
  }

  // ---------- sections: Chat | Phone | Protection ----------
  private FrameLayout body;
  private View chatSection;
  private PhoneView phoneView;
  private ProtectView protectView;
  private View topBar;     // hidden on the protection section, which has its own app bar (v1.4)
  private TextView[] nav;
  private int section;

  private void showSection(int k) {
    section = k;
    if (k == 1 && phoneView == null) { phoneView = new PhoneView(this); body.addView(phoneView); }
    if (k == 2 && protectView == null) { protectView = new ProtectView(this); body.addView(protectView); }
    chatSection.setVisibility(k == 0 ? View.VISIBLE : View.GONE);
    if (phoneView != null) phoneView.setVisibility(k == 1 ? View.VISIBLE : View.GONE);
    if (protectView != null) protectView.setVisibility(k == 2 ? View.VISIBLE : View.GONE);
    if (topBar != null) topBar.setVisibility(k == 2 ? View.GONE : View.VISIBLE);
    Ui.markNav(nav, k);
    refreshSection();
  }

  private void refreshSection() {
    if (section == 1 && phoneView != null) phoneView.onShown();
    if (section == 2 && protectView != null) protectView.onShown();
  }

  @Override protected void onResume() {
    super.onResume();
    if (nav != null && auth.getCurrentUser() != null) refreshSection();
    if (auth.getCurrentUser() != null) {
      CallWatchService.start(this); // v1.5: make sure the call listener is running
      if (RingSetup.reopen && nav != null) { RingSetup.reopen = false; RingSetup.show(this); }
    }
  }

  private void selectTab(int k) {
    tab = k;
    for (int i = 0; i < tabs.length; i++) {
      tabs[i].setAlpha(i == k ? 1f : 0.6f);
      tabs[i].setBackgroundColor(i == k ? Color.parseColor("#8E24AA") : Ui.PURPLE);
    }
    refresh();
  }

  private TextView clearAllLine;

  private void refresh() {
    if (rows == null) return;
    shown.clear();
    if (clearAllLine != null) {
      clearAllLine.setText(tab == 2 ? "🗑 कॉल हिस्ट्री सब हटाएँ" : tab == 0 ? "🗑 सारी चैट हिस्ट्री हटाएँ" : "");
      clearAllLine.setVisibility(tab == 1 ? View.GONE : View.VISIBLE);
    }
    List<DocumentSnapshot> src = tab == 0 ? chats : tab == 1 ? people : calls;
    String me = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "";
    for (DocumentSnapshot d : src) {
      if (query.isEmpty()) { if (!isHidden(d, me)) shown.add(d); continue; }
      if (tab == 2 && isHidden(d, me)) continue;
      String n = tab == 1 ? d.getString("name") : tab == 0 ? rowName(otherUid(d, me), nameOf(d, otherUid(d, me)))
          : rowName(me.equals(d.getString("caller")) ? d.getString("callee") : d.getString("caller"), String.valueOf(d.getString("callerName")));
      String em = tab == 1 ? d.getString("email") : null;
      if ((n != null && n.toLowerCase(Locale.ROOT).contains(query))
          || (em != null && em.toLowerCase(Locale.ROOT).contains(query))) shown.add(d);
    }
    rows.notifyDataSetChanged();
    int n = rows.getCount();
    if (n == 0 && !query.isEmpty()) { empty.setText("\"" + query + "\" नाम से कोई नहीं मिला"); empty.setVisibility(View.VISIBLE); return; }
    String msg = tab == 0 ? "अभी कोई बातचीत नहीं है।\n👥 लोग टैब में किसी के सामने 💬 दबाएँ।"
        : tab == 1 ? "अभी Rang Baat पर और कोई नहीं है।\nदोस्त को यह ऐप भेजें — वह Google से लॉगिन करते ही यहाँ दिखेगा।"
        : "अभी कोई कॉल नहीं हुई।\nकिसी के सामने 📹 दबाकर वीडियो कॉल करें।";
    empty.setText(msg);
    empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
  }

  private void listenAll(String uid) {
    if (chatsReg != null) chatsReg.remove();
    chatsReg = db.collection("chats").whereArrayContains("members", uid)
        .addSnapshotListener((qs, e) -> {
          if (qs == null) return;
          chats.clear();
          chats.addAll(qs.getDocuments());
          for (DocumentSnapshot c : chats) {
            String o = otherUid(c, uid);
            long h = ChatStore.hiddenAt(this, uid, o);
            if (h > 0 && ts(c) > h && o.equals(c.getString("lastFrom"))) ChatStore.unhidePerson(this, uid, o);
          }
          Collections.sort(chats, (a, b) -> Long.compare(ts(b), ts(a)));
          refresh();
        });
    if (peopleReg != null) peopleReg.remove();
    peopleReg = db.collection("users").limit(500).addSnapshotListener((qs, e) -> {
      if (qs == null) return;
      people.clear();
      for (DocumentSnapshot d : qs.getDocuments()) if (!d.getId().equals(uid)) people.add(d);
      Collections.sort(people, (a, b) -> String.valueOf(a.getString("name")).compareToIgnoreCase(String.valueOf(b.getString("name"))));
      refresh();
    });
    if (callsOutReg != null) callsOutReg.remove();
    if (callsInReg != null) callsInReg.remove();
    callsOutReg = db.collection("calls").whereEqualTo("caller", uid).limit(100).addSnapshotListener((qs, e) -> mergeCalls(qs));
    callsInReg = db.collection("calls").whereEqualTo("callee", uid).limit(100).addSnapshotListener((qs, e) -> mergeCalls(qs));
  }

  private void mergeCalls(QuerySnapshot qs) {
    if (qs == null) return;
    for (DocumentSnapshot d : qs.getDocuments()) callMap.put(d.getId(), d);
    calls.clear();
    calls.addAll(callMap.values());
    Collections.sort(calls, (a, b) -> Long.compare(num(b, "created"), num(a, "created")));
    refresh();
  }

  private static long num(DocumentSnapshot d, String f) {
    Long v = d.getLong(f);
    return v == null ? 0 : v;
  }

  private static long ts(DocumentSnapshot d) { return num(d, "updated"); }

  private String rowName(String uid, String fallback) {
    String n = personName(uid);
    return n != null ? n : fallback;
  }

  private String personName(String uid) {
    for (DocumentSnapshot p : people) if (p.getId().equals(uid)) { String n = p.getString("name"); if (n != null) return n; }
    return null;
  }

  void openChatWith(String uid, String name) {
    FirebaseUser me = auth.getCurrentUser();
    ChatStore.unhidePerson(this, me.getUid(), uid);
    String id = Ui.chatId(me.getUid(), uid);
    Map<String, Object> names = new HashMap<>();
    names.put(me.getUid(), me.getDisplayName() != null ? me.getDisplayName() : "दोस्त");
    names.put(uid, name);
    Map<String, Object> c = new HashMap<>();
    List<String> members = new ArrayList<>();
    members.add(me.getUid()); members.add(uid);
    c.put("members", members);
    c.put("names", names);
    db.collection("chats").document(id).set(c, SetOptions.merge()).addOnCompleteListener(t -> {
      Intent i = new Intent(this, ChatActivity.class);
      i.putExtra("other", uid);
      i.putExtra("otherName", name);
      startActivity(i);
    });
  }

  void videoCall(String uid, String name) { startCall(uid, name, false); }

  void startCall(String uid, String name, boolean audio) {
    Intent i = new Intent(this, CallActivity.class);
    i.putExtra("audio", audio);
    i.putExtra("caller", true);
    i.putExtra("other", uid);
    i.putExtra("otherName", name);
    startActivity(i);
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

  // ---------- v1.5: delete rows from my lists ----------
  private boolean isHidden(DocumentSnapshot d, String me) {
    if (tab == 0) return ChatStore.hiddenAt(this, me, otherUid(d, me)) > 0;
    if (tab == 1) return false; // v1.7: लोग टैब में हर यूज़र हमेशा दिखेगा — हटाने से सिर्फ़ चैट हिस्ट्री मिटती है
    return ChatStore.callHidden(this, me, d.getId(), num(d, "created"));
  }

  private void confirmRemove(String other, String name) {
    new AlertDialog.Builder(this).setTitle("🗑 हटाएँ — " + name)
        .setMessage("क्या आप यह चैट और हिस्ट्री हटाना चाहते हैं?\n\n" + name + " की चैट हिस्ट्री आपकी चैट लिस्ट से हट जाएगी और आपके भेजे मैसेज सर्वर से भी मिट जाएँगे। " + name + " 👥 लोग टैब में और नाम से खोजने पर हमेशा मिलेंगे — वहाँ से फिर चैट, कॉल या वीडियो कॉल कर सकते हैं।")
        .setPositiveButton("हटाएँ", (x, w) -> {
          String me = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : null;
          if (me == null || other == null) return;
          ChatStore.removeChat(this, me, other);
          refresh();
          toast("🗑 " + name + " की चैट और हिस्ट्री हटा दी गई");
        })
        .setNegativeButton("रद्द", null).show();
  }

  private void confirmClearAllChats() {
    new AlertDialog.Builder(this).setTitle("🗑 सारी चैट हिस्ट्री हटाएँ")
        .setMessage("क्या आप सारी चैट और हिस्ट्री हटाना चाहते हैं?\n\nसभी बातचीत आपकी लिस्ट से हट जाएँगी और आपके भेजे सारे मैसेज सर्वर से भी मिटा दिए जाएँगे। यह वापस नहीं आएगी।")
        .setPositiveButton("सब हटाएँ", (x, w) -> {
          String me = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : null;
          if (me == null) return;
          for (DocumentSnapshot c : new ArrayList<>(chats)) ChatStore.removeChat(this, me, otherUid(c, me));
          refresh();
          toast("🗑 सारी चैट हिस्ट्री हटा दी गई");
        })
        .setNegativeButton("रद्द", null).show();
  }

  private void confirmRemoveCall(DocumentSnapshot c) {
    new AlertDialog.Builder(this).setMessage("यह कॉल हिस्ट्री से हटाएँ?")
        .setPositiveButton("हटाएँ", (x, w) -> {
          if (auth.getCurrentUser() == null) return;
          ChatStore.hideCall(this, auth.getCurrentUser().getUid(), c.getId());
          refresh();
          toast("🗑 कॉल हिस्ट्री से हटा दी गई");
        })
        .setNegativeButton("रद्द", null).show();
  }

  private void confirmClearCalls() {
    new AlertDialog.Builder(this).setTitle("🗑 कॉल हिस्ट्री सब हटाएँ")
        .setMessage("क्या आप ऐप की पूरी कॉल हिस्ट्री हटाना चाहते हैं? (सिर्फ़ आपकी लिस्ट से हटेगी)")
        .setPositiveButton("सब हटाएँ", (x, w) -> {
          if (auth.getCurrentUser() == null) return;
          List<String> ids = new ArrayList<>();
          for (DocumentSnapshot c : calls) ids.add(c.getId());
          ChatStore.hideAllCalls(this, auth.getCurrentUser().getUid(), ids);
          refresh();
          toast("🗑 कॉल हिस्ट्री हटा दी गई");
        })
        .setNegativeButton("रद्द", null).show();
  }

  private void settingsDialog() {
    LinearLayout w = new LinearLayout(this);
    w.setOrientation(LinearLayout.VERTICAL);
    int p = Ui.dp(this, 22);
    w.setPadding(p, Ui.dp(this, 12), p, 0);
    android.widget.Switch sw = new android.widget.Switch(this);
    sw.setText("🔊 लॉगिन पर स्वागत आवाज़");
    sw.setTextSize(16);
    sw.setChecked(Welcome.voiceOn(this));
    Ui.tintSwitch(sw);
    sw.setOnCheckedChangeListener((b, on) -> Welcome.setVoiceOn(this, on));
    w.addView(sw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));
    TextView info = Ui.text(this, "चालू होने पर, Google से लॉगिन करते ही ऐप हिंदी में आपका नाम लेकर स्वागत करेगा और ऐप के फ़ीचर बताएगा।", 13, Color.GRAY);
    w.addView(info);
    new AlertDialog.Builder(this).setTitle("⚙️ सेटिंग्स").setView(w).setPositiveButton("ठीक है", null).show();
  }

  private void newChatDialog() {
    final EditText in = new EditText(this);
    in.setHint("दोस्त का Gmail (जैसे ram@gmail.com)");
    in.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_CLASS_TEXT);
    int p = Ui.dp(this, 20);
    LinearLayout w = new LinearLayout(this);
    w.setPadding(p, p / 2, p, 0);
    w.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    TextView info = Ui.text(this, "जिस दोस्त से बात करनी है, उसका Gmail लिखें। उसने भी Rang Baat में Google से लॉगिन किया हो। Gmail किसी को दिखेगा नहीं, सिर्फ़ खोजने के काम आएगा।", 14, Color.DKGRAY);
    w.setOrientation(LinearLayout.VERTICAL);
    w.addView(info, 0);
    new AlertDialog.Builder(this).setTitle("➕ दोस्त जोड़ें").setView(w)
        .setPositiveButton("खोजें", (d, x) -> findUser(in.getText().toString().trim().toLowerCase(Locale.ROOT)))
        .setNegativeButton("रद्द", null).show();
  }

  private void findUser(String email) {
    if (email.isEmpty()) return;
    db.collection("emails").document(email).get().addOnSuccessListener(e -> {
      String uid = e.exists() ? e.getString("uid") : null;
      if (uid == null) { toast("यह Gmail Rang Baat पर नहीं मिला। दोस्त से पहले ऐप में लॉगिन करवाएँ।"); return; }
      if (uid.equals(auth.getCurrentUser().getUid())) { toast("यह आपका ही Gmail है 🙂"); return; }
      db.collection("users").document(uid).get().addOnCompleteListener(t -> {
        String n = t.isSuccessful() && t.getResult() != null ? t.getResult().getString("name") : null;
        openChatWith(uid, n != null ? n : "दोस्त");
      });
    }).addOnFailureListener(e -> toast("खोज नहीं हो पाई: " + e.getMessage()));
  }

  private void showMenu() {
    String[] items = {"✏️ अपना नाम बदलें", "📤 ऐप दोस्तों को भेजें", "ℹ️ ऐप के बारे में", "🚪 लॉग आउट",
        "🗑 सारी चैट हिस्ट्री हटाएँ", "🔊 स्वागत संदेश सुनें", "⚙️ सेटिंग्स", "🔔 कॉल की घंटी सेटअप"};
    new AlertDialog.Builder(this).setItems(items, (d, w) -> {
      if (w == 4) { confirmClearAllChats(); return; }
      if (w == 5) { welcome().show(auth.getCurrentUser(), true); return; }
      if (w == 6) { settingsDialog(); return; }
      if (w == 7) { RingSetup.show(this); return; }
      if (w == 0) renameDialog();
      else if (w == 1) {
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(Intent.EXTRA_TEXT, "Rang Baat पर मुझसे मैसेज, ऑडियो और वीडियो कॉल पर बात करो। ऐप यहाँ से डाउनलोड करें:\nhttps://github.com/mannukumarbank222-cmd/rang-baat/releases/latest");
        startActivity(Intent.createChooser(s, "ऐप भेजें"));
      } else if (w == 2) {
        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        new AlertDialog.Builder(this).setTitle("Rang Baat " + v)
            .setMessage("PlayRang Technologies का मुफ़्त ऐप।\n\n💬 मैसेज और 🖼 फोटो\n📞 ऑडियो कॉल\n📹 वीडियो कॉल\n☎️ फ़ोन डायलर (SIM कॉल)\n🛡 स्पैम/अनजान कॉल से सुरक्षा\n🗑 चैट, लोग और कॉल हिस्ट्री हटाएँ\n🔊 हिंदी में स्वागत आवाज़\n\nदूसरों को सिर्फ़ आपका नाम दिखता है, Gmail नहीं।")
            .setPositiveButton("ठीक है", null).show();
      } else {
        stopService(new Intent(this, CallWatchService.class));
        auth.signOut();
        gsc.signOut();
        removeRegs();
        if (welcome != null) welcome.stop();
        nav = null;
        showLogin();
      }
    }).show();
  }

  private void renameDialog() {
    final EditText in = new EditText(this);
    in.setText(myName != null ? myName : "");
    in.setSingleLine(true);
    int p = Ui.dp(this, 20);
    LinearLayout w = new LinearLayout(this);
    w.setPadding(p, p / 2, p, 0);
    w.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(this).setTitle("आपका नाम (सबको यही दिखेगा)").setView(w)
        .setPositiveButton("सेव करें", (d, x) -> {
          String n = in.getText().toString().trim();
          if (n.isEmpty()) return;
          if (n.length() > 40) n = n.substring(0, 40);
          final String name = n;
          db.collection("users").document(auth.getCurrentUser().getUid()).update("name", name)
              .addOnSuccessListener(v -> { myName = name; meLine.setText("आप: " + name); toast("नाम बदल गया ✔"); })
              .addOnFailureListener(e -> toast("नाम नहीं बदला: " + e.getMessage()));
        }).setNegativeButton("रद्द", null).show();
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
    if (req == Phone.RC_PHONE_PERMS) {
      if (phoneView != null) phoneView.load();
      if (protectView != null) protectView.onShown();
      return;
    }
    startWatch();
  }

  private void startWatch() {
    CallWatchService.start(this);
    Push.register();
    if (welcome != null && welcome.isShowing()) welcome.afterClose = () -> RingSetup.maybeShow(this);
    else RingSetup.maybeShow(this);
  }

  private void removeRegs() {
    for (ListenerRegistration r : new ListenerRegistration[]{chatsReg, peopleReg, callsOutReg, callsInReg}) if (r != null) r.remove();
    chatsReg = peopleReg = callsOutReg = callsInReg = null;
    callMap.clear(); calls.clear(); people.clear(); chats.clear();
  }

  @Override protected void onDestroy() {
    removeRegs();
    if (welcome != null) welcome.shutdown();
    super.onDestroy();
  }

  private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

  private class RowAdapter extends BaseAdapter {
    private final SimpleDateFormat fmt = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
    @Override public int getCount() { return shown.size(); }
    @Override public Object getItem(int i) { return i; }
    @Override public long getItemId(int i) { return i; }

    private TextView iconBtn(String icon, int color, View.OnClickListener l) {
      TextView b = Ui.text(MainActivity.this, icon, 19, Color.WHITE);
      b.setGravity(Gravity.CENTER);
      b.setBackground(Ui.round(MainActivity.this, color, 24));
      b.setOnClickListener(l);
      return b;
    }

    @Override public View getView(int i, View cv, ViewGroup parent) {
      String me = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "";
      String uid, name, line, right;
      View.OnClickListener rowClick;
      if (tab == 0) {
        DocumentSnapshot c = shown.get(i);
        uid = otherUid(c, me);
        String pn = personName(uid);
        name = pn != null ? pn : nameOf(c, uid);
        String last = c.getString("last");
        line = last != null ? last : "बात शुरू करें 👋";
        right = ts(c) > 0 ? fmt.format(new Date(ts(c))) : "";
        rowClick = v -> openChat(c);
      } else if (tab == 1) {
        DocumentSnapshot p = shown.get(i);
        uid = p.getId();
        name = p.getString("name") != null ? p.getString("name") : "दोस्त";
        line = "Rang Baat पर है";
        right = "";
        final String n0 = name, u0 = uid;
        rowClick = v -> openChatWith(u0, n0);
      } else {
        DocumentSnapshot c = shown.get(i);
        boolean out = me.equals(c.getString("caller"));
        uid = out ? c.getString("callee") : c.getString("caller");
        String pn = personName(uid);
        name = pn != null ? pn : (out ? "दोस्त" : String.valueOf(c.getString("callerName")));
        String st = String.valueOf(c.getString("status"));
        String what = "missed".equals(st) || "ringing".equals(st) ? (out ? "नहीं उठी" : "मिस्ड कॉल")
            : "rejected".equals(st) ? "काटी गई" : "बात हुई";
        boolean au = "audio".equals(c.getString("type"));
        line = (au ? "📞 " : "📹 ") + (out ? "↗ की गई · " : "↙ आई · ") + what;
        right = num(c, "created") > 0 ? fmt.format(new Date(num(c, "created"))) : "";
        final String n0 = name, u0 = uid;
        rowClick = v -> startCall(u0, n0, au);
      }
      final String fUid = uid, fName = name;
      final DocumentSnapshot fDoc = shown.get(i);
      final int fTab = tab;
      final Runnable del = () -> { if (fTab == 2) confirmRemoveCall(fDoc); else confirmRemove(fUid, fName); };

      LinearLayout row = new LinearLayout(MainActivity.this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      int p = Ui.dp(MainActivity.this, 12);
      row.setPadding(p, p, p, p);
      row.setMinimumHeight(Ui.dp(MainActivity.this, 72));
      row.setOnClickListener(rowClick);
      row.setOnLongClickListener(v -> {
        new AlertDialog.Builder(MainActivity.this).setTitle(fName)
            .setItems(new String[]{fTab == 2 ? "🗑 कॉल हिस्ट्री से हटाएँ" : "🗑 चैट और हिस्ट्री हटाएँ"}, (dd, ww) -> del.run()).show();
        return true;
      });
      TextView av = Ui.text(MainActivity.this, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), 20, Color.WHITE);
      av.setGravity(Gravity.CENTER);
      av.setBackground(Ui.round(MainActivity.this, Ui.PURPLE, 24));
      int s = Ui.dp(MainActivity.this, 48);
      row.addView(av, new LinearLayout.LayoutParams(s, s));
      LinearLayout t = new LinearLayout(MainActivity.this);
      t.setOrientation(LinearLayout.VERTICAL);
      t.setPadding(p, 0, p / 2, 0);
      TextView n = Ui.text(MainActivity.this, name, 17, Color.BLACK);
      n.setSingleLine(true);
      TextView l = Ui.text(MainActivity.this, line, 13, Color.GRAY);
      l.setSingleLine(true);
      t.addView(n); t.addView(l);
      if (!right.isEmpty()) t.addView(Ui.text(MainActivity.this, right, 11, Color.GRAY));
      row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
      int b = Ui.dp(MainActivity.this, 38);
      LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(b, b);
      bp.setMargins(Ui.dp(MainActivity.this, 6), 0, 0, 0);
      if (fUid != null) {
        row.addView(iconBtn("💬", Ui.PURPLE, v -> openChatWith(fUid, fName)), bp);
        row.addView(iconBtn("📞", Color.parseColor("#1565C0"), v -> startCall(fUid, fName, true)), new LinearLayout.LayoutParams(bp));
        row.addView(iconBtn("📹", Ui.GREEN, v -> startCall(fUid, fName, false)), new LinearLayout.LayoutParams(bp));
      }
      // v1.5: visible delete button on every row
      TextView delBtn = Ui.text(MainActivity.this, "🗑", 17, Ui.DANGER);
      delBtn.setGravity(Gravity.CENTER);
      delBtn.setBackground(Ui.card(MainActivity.this, Ui.DANGER_BG, Color.parseColor("#FECACA")));
      delBtn.setContentDescription("हटाएँ");
      delBtn.setOnClickListener(v -> del.run());
      LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 34), b);
      dlp.setMargins(Ui.dp(MainActivity.this, 6), 0, 0, 0);
      row.addView(delBtn, dlp);
      return row;
    }
  }
}
