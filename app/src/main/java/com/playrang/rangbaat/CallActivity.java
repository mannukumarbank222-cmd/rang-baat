package com.playrang.rangbaat;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera1Enumerator;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.MediaStreamTrack;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RendererCommon;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CallActivity extends Activity {
  private static final int RC = 21;

  private boolean isCaller;
  private String me, myName, other, otherName, callId;
  private FirebaseFirestore db;
  private DocumentReference callRef;
  private final List<ListenerRegistration> regs = new ArrayList<>();
  private final Handler ui = new Handler(Looper.getMainLooper());

  private EglBase egl;
  private PeerConnectionFactory factory;
  private PeerConnection pc;
  private CameraVideoCapturer capturer;
  private SurfaceTextureHelper sth;
  private VideoSource videoSource;
  private AudioSource audioSource;
  private VideoTrack localVideo;
  private AudioTrack localAudio;
  private SurfaceViewRenderer remoteView, localView;
  private TextView status;
  private boolean remoteSet, ended, micOn = true, camOn = true, audioOnly, speakerOn;
  private final List<IceCandidate> pending = new ArrayList<>();
  private AudioManager am;
  private int oldMode;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
    if (u == null) { finish(); return; }
    me = u.getUid();
    myName = u.getDisplayName() != null ? u.getDisplayName() : "दोस्त";
    isCaller = getIntent().getBooleanExtra("caller", true);
    other = getIntent().getStringExtra("other");
    otherName = getIntent().getStringExtra("otherName");
    callId = getIntent().getStringExtra("callId");
    audioOnly = getIntent().getBooleanExtra("audio", false);
    speakerOn = !audioOnly;
    db = FirebaseFirestore.getInstance();
    CallWatchService.inCall = true;
    buildUi();
    if (hasPerms()) start();
    else if (Build.VERSION.SDK_INT >= 23)
      requestPermissions(audioOnly ? new String[]{Manifest.permission.RECORD_AUDIO}
          : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, RC);
  }

  private boolean hasPerms() {
    if (Build.VERSION.SDK_INT < 23) return true;
    return (audioOnly || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
  }

  @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
    super.onRequestPermissionsResult(req, p, r);
    if (hasPerms()) start();
    else { Toast.makeText(this, audioOnly ? "कॉल के लिए माइक की अनुमति चाहिए" : "वीडियो कॉल के लिए कैमरा और माइक की अनुमति चाहिए", Toast.LENGTH_LONG).show(); hangup(); }
  }

  private void buildUi() {
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    remoteView = new SurfaceViewRenderer(this);
    root.addView(remoteView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    localView = new SurfaceViewRenderer(this);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 160), Gravity.TOP | Gravity.END);
    lp.setMargins(0, Ui.dp(this, 40), Ui.dp(this, 16), 0);
    root.addView(localView, lp);
    if (audioOnly) {
      remoteView.setVisibility(android.view.View.GONE);
      localView.setVisibility(android.view.View.GONE);
      root.setBackgroundColor(Color.parseColor("#2A0A3A"));
      LinearLayout mid = new LinearLayout(this);
      mid.setOrientation(LinearLayout.VERTICAL);
      mid.setGravity(Gravity.CENTER);
      String nm = otherName != null && !otherName.isEmpty() ? otherName : "दोस्त";
      TextView av = Ui.text(this, nm.substring(0, 1).toUpperCase(), 54, Color.WHITE);
      av.setGravity(Gravity.CENTER);
      av.setBackground(Ui.round(this, Ui.PURPLE, 70));
      int s = Ui.dp(this, 140);
      mid.addView(av, new LinearLayout.LayoutParams(s, s));
      TextView n = Ui.text(this, nm, 26, Color.WHITE);
      n.setGravity(Gravity.CENTER);
      n.setPadding(0, Ui.dp(this, 16), 0, 0);
      mid.addView(n);
      TextView k = Ui.text(this, "📞 ऑडियो कॉल", 15, Color.LTGRAY);
      k.setGravity(Gravity.CENTER);
      mid.addView(k);
      root.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
    }

    status = Ui.text(this, (isCaller ? "कॉल लग रही है… " : "जुड़ रहे हैं… ") + (otherName != null ? otherName : ""), 18, Color.WHITE);
    status.setShadowLayer(4, 0, 0, Color.BLACK);
    FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
    sp.setMargins(Ui.dp(this, 20), Ui.dp(this, 48), 0, 0);
    root.addView(status, sp);

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER);
    int p = Ui.dp(this, 12);
    bar.setPadding(p, p, p, Ui.dp(this, 32));
    final Button mic = Ui.button(this, "🎤", Color.parseColor("#55FFFFFF"));
    final Button cam = Ui.button(this, "📷", Color.parseColor("#55FFFFFF"));
    Button flip = Ui.button(this, "🔄", Color.parseColor("#55FFFFFF"));
    Button end = Ui.button(this, "📞 काटें", Ui.RED);
    final Button spk = Ui.button(this, speakerOn ? "🔊" : "🔈", Color.parseColor("#55FFFFFF"));
    spk.setOnClickListener(v -> { speakerOn = !speakerOn; if (am != null) am.setSpeakerphoneOn(speakerOn); spk.setText(speakerOn ? "🔊" : "🔈"); });
    mic.setOnClickListener(v -> { micOn = !micOn; if (localAudio != null) localAudio.setEnabled(micOn); mic.setText(micOn ? "🎤" : "🔇"); });
    cam.setOnClickListener(v -> { camOn = !camOn; if (localVideo != null) localVideo.setEnabled(camOn); cam.setText(camOn ? "📷" : "🚫"); });
    flip.setOnClickListener(v -> { if (capturer != null) capturer.switchCamera(null); });
    end.setOnClickListener(v -> hangup());
    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 56));
    bp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
    bar.addView(mic, bp);
    if (audioOnly) bar.addView(spk, new LinearLayout.LayoutParams(bp));
    else { bar.addView(cam, new LinearLayout.LayoutParams(bp)); bar.addView(flip, new LinearLayout.LayoutParams(bp)); }
    bar.addView(end, new LinearLayout.LayoutParams(bp));
    root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    setContentView(root);
  }

  private void start() {
    am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
    oldMode = am.getMode();
    am.setMode(AudioManager.MODE_IN_COMMUNICATION);
    am.setSpeakerphoneOn(speakerOn);

    egl = EglBase.create();
    remoteView.init(egl.getEglBaseContext(), null);
    remoteView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
    localView.init(egl.getEglBaseContext(), null);
    localView.setMirror(true);
    localView.setZOrderMediaOverlay(true);
    localView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);

    PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(getApplicationContext()).createInitializationOptions());
    factory = PeerConnectionFactory.builder()
        .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
        .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()))
        .createPeerConnectionFactory();

    capturer = audioOnly ? null : makeCapturer();
    if (capturer != null) {
      sth = SurfaceTextureHelper.create("cam", egl.getEglBaseContext());
      videoSource = factory.createVideoSource(false);
      capturer.initialize(sth, getApplicationContext(), videoSource.getCapturerObserver());
      capturer.startCapture(640, 480, 24);
      localVideo = factory.createVideoTrack("v0", videoSource);
      localVideo.addSink(localView);
    }
    audioSource = factory.createAudioSource(new MediaConstraints());
    localAudio = factory.createAudioTrack("a0", audioSource);

    List<PeerConnection.IceServer> ice = new ArrayList<>();
    ice.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
    ice.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
    List<String> turn = new ArrayList<>();
    turn.add("turn:openrelay.metered.ca:80");
    turn.add("turn:openrelay.metered.ca:443");
    turn.add("turn:openrelay.metered.ca:443?transport=tcp");
    ice.add(PeerConnection.IceServer.builder(turn).setUsername("openrelayproject").setPassword("openrelayproject").createIceServer());
    PeerConnection.RTCConfiguration cfg = new PeerConnection.RTCConfiguration(ice);
    cfg.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
    pc = factory.createPeerConnection(cfg, new PcObserver());
    if (pc == null) { toast("कॉल शुरू नहीं हो पाई"); hangup(); return; }
    List<String> sid = Collections.singletonList("s0");
    if (localVideo != null) pc.addTrack(localVideo, sid);
    pc.addTrack(localAudio, sid);

    if (isCaller) startAsCaller(); else startAsCallee();
  }

  private CameraVideoCapturer makeCapturer() {
    CameraEnumerator en = Camera2Enumerator.isSupported(this) ? new Camera2Enumerator(this) : new Camera1Enumerator(true);
    for (String n : en.getDeviceNames()) if (en.isFrontFacing(n)) { CameraVideoCapturer c = en.createCapturer(n, null); if (c != null) return c; }
    for (String n : en.getDeviceNames()) { CameraVideoCapturer c = en.createCapturer(n, null); if (c != null) return c; }
    return null;
  }

  // ---------- caller ----------
  private void startAsCaller() {
    callRef = db.collection("calls").document();
    callId = callRef.getId();
    pc.createOffer(new SdpAdapter() {
      @Override public void onCreateSuccess(SessionDescription sdp) {
        pc.setLocalDescription(new SdpAdapter(), sdp);
        Map<String, Object> c = new HashMap<>();
        c.put("caller", me);
        c.put("callee", other);
        c.put("callerName", myName);
        c.put("status", "ringing");
        c.put("type", audioOnly ? "audio" : "video");
        c.put("created", System.currentTimeMillis());
        Map<String, Object> o = new HashMap<>();
        o.put("type", sdp.type.canonicalForm());
        o.put("sdp", sdp.description);
        c.put("offer", o);
        callRef.set(c).addOnSuccessListener(x -> ui.post(() -> {
          Push.ringCallee(callId); // v1.5: FCM wake-up for a callee whose app is closed (if push server set up)
          watchCall();
          listenCandidates("calleeCandidates");
        })).addOnFailureListener(e -> ui.post(() -> { toast("कॉल नहीं लगी: " + e.getMessage()); hangup(); }));
      }
    }, new MediaConstraints());
    ui.postDelayed(() -> {
      if (!remoteSet && !ended) {
        if (callRef != null) callRef.update("status", "missed");
        toast((otherName != null ? otherName : "दोस्त") + " ने कॉल नहीं उठाई");
        hangup();
      }
    }, 45_000);
  }

  // ---------- callee ----------
  @SuppressWarnings("unchecked")
  private void startAsCallee() {
    callRef = db.collection("calls").document(callId);
    callRef.get().addOnSuccessListener(d -> {
      Object o = d.get("offer");
      if (!(o instanceof Map) || !"ringing".equals(d.getString("status"))) { toast("कॉल खत्म हो चुकी है"); hangup(); return; }
      Map<String, Object> offer = (Map<String, Object>) o;
      SessionDescription remote = new SessionDescription(SessionDescription.Type.OFFER, (String) offer.get("sdp"));
      pc.setRemoteDescription(new SdpAdapter() {
        @Override public void onSetSuccess() {
          ui.post(() -> { remoteSet = true; flushPending(); });
          pc.createAnswer(new SdpAdapter() {
            @Override public void onCreateSuccess(SessionDescription sdp) {
              pc.setLocalDescription(new SdpAdapter(), sdp);
              Map<String, Object> a = new HashMap<>();
              a.put("type", sdp.type.canonicalForm());
              a.put("sdp", sdp.description);
              Map<String, Object> up = new HashMap<>();
              up.put("answer", a);
              up.put("status", "accepted");
              callRef.update(up);
            }
          }, new MediaConstraints());
        }
      }, remote);
      watchCall();
      listenCandidates("callerCandidates");
    }).addOnFailureListener(e -> { toast("कॉल नहीं जुड़ी: " + e.getMessage()); hangup(); });
  }

  @SuppressWarnings("unchecked")
  private void watchCall() {
    regs.add(callRef.addSnapshotListener((d, e) -> {
      if (d == null || ended) return;
      String st = d.getString("status");
      if (!d.exists() || "ended".equals(st) || "rejected".equals(st) || "missed".equals(st)) {
        if ("rejected".equals(st)) toast("कॉल काट दी गई");
        hangup();
        return;
      }
      if (isCaller && !remoteSet && d.get("answer") instanceof Map) {
        Map<String, Object> a = (Map<String, Object>) d.get("answer");
        remoteSet = true;
        pc.setRemoteDescription(new SdpAdapter() {
          @Override public void onSetSuccess() { ui.post(CallActivity.this::flushPending); }
        }, new SessionDescription(SessionDescription.Type.ANSWER, (String) a.get("sdp")));
        status.setText("जुड़ रहे हैं…");
      }
    }));
  }

  private void listenCandidates(String coll) {
    regs.add(callRef.collection(coll).addSnapshotListener((qs, e) -> {
      if (qs == null) return;
      for (DocumentChange dc : qs.getDocumentChanges()) {
        if (dc.getType() != DocumentChange.Type.ADDED) continue;
        DocumentSnapshot d = dc.getDocument();
        Long idx = d.getLong("sdpMLineIndex");
        IceCandidate c = new IceCandidate(d.getString("sdpMid"), idx == null ? 0 : idx.intValue(), d.getString("candidate"));
        if (remoteSet && pc != null) pc.addIceCandidate(c); else pending.add(c);
      }
    }));
  }

  private void flushPending() {
    if (pc == null) return;
    for (IceCandidate c : pending) pc.addIceCandidate(c);
    pending.clear();
  }

  private void sendCandidate(IceCandidate c) {
    if (callRef == null) return;
    Map<String, Object> m = new HashMap<>();
    m.put("sdpMid", c.sdpMid);
    m.put("sdpMLineIndex", c.sdpMLineIndex);
    m.put("candidate", c.sdp);
    callRef.collection(isCaller ? "callerCandidates" : "calleeCandidates").add(m);
  }

  private void hangup() {
    if (ended) return;
    ended = true;
    if (callRef != null) callRef.update("status", "ended");
    for (ListenerRegistration r : regs) r.remove();
    regs.clear();
    release();
    finish();
  }

  private void release() {
    try { if (capturer != null) { capturer.stopCapture(); capturer.dispose(); } } catch (Exception ignored) { }
    capturer = null;
    if (pc != null) { pc.dispose(); pc = null; }
    if (videoSource != null) { videoSource.dispose(); videoSource = null; }
    if (audioSource != null) { audioSource.dispose(); audioSource = null; }
    if (sth != null) { sth.dispose(); sth = null; }
    try { remoteView.release(); localView.release(); } catch (Exception ignored) { }
    if (factory != null) { factory.dispose(); factory = null; }
    if (egl != null) { egl.release(); egl = null; }
    if (am != null) { am.setSpeakerphoneOn(false); am.setMode(oldMode); }
    CallWatchService.inCall = false;
  }

  @Override public void onBackPressed() { hangup(); }

  @Override protected void onDestroy() {
    if (!ended) hangup();
    super.onDestroy();
  }

  private void toast(String s) { ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show()); }

  private class PcObserver implements PeerConnection.Observer {
    @Override public void onSignalingChange(PeerConnection.SignalingState s) { }
    @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {
      ui.post(() -> {
        if (ended) return;
        if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.COMPLETED) status.setText("");
        else if (s == PeerConnection.IceConnectionState.DISCONNECTED) status.setText("नेटवर्क कमज़ोर है…");
        else if (s == PeerConnection.IceConnectionState.FAILED) { toast("कनेक्शन नहीं बन पाया"); hangup(); }
      });
    }
    @Override public void onIceConnectionReceivingChange(boolean b) { }
    @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) { }
    @Override public void onIceCandidate(IceCandidate c) { ui.post(() -> sendCandidate(c)); }
    @Override public void onIceCandidatesRemoved(IceCandidate[] c) { }
    @Override public void onAddStream(MediaStream s) { }
    @Override public void onRemoveStream(MediaStream s) { }
    @Override public void onDataChannel(DataChannel d) { }
    @Override public void onRenegotiationNeeded() { }
    @Override public void onAddTrack(RtpReceiver r, MediaStream[] streams) {
      MediaStreamTrack t = r.track();
      if (t instanceof VideoTrack) ui.post(() -> { if (!ended) ((VideoTrack) t).addSink(remoteView); });
    }
  }

  private static class SdpAdapter implements SdpObserver {
    @Override public void onCreateSuccess(SessionDescription s) { }
    @Override public void onSetSuccess() { }
    @Override public void onCreateFailure(String e) { }
    @Override public void onSetFailure(String e) { }
  }
}
