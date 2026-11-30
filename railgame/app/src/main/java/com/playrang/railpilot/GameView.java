package com.playrang.railpilot;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

@SuppressLint("ViewConstructor")
public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

  // ---------------- world constants ----------------
  private static final double MASS = 1.15e6;          // WAP-4 + 22 coaches, kg
  private static final double MAX_TE = 300e3;         // N
  private static final double POWER = 3.8e6;          // W
  private static final double BASE_LIMIT = 110;       // km/h, MPS
  private static final double CAM_H = 3.6;            // cab eye height, m
  private static final double TRAIN_LEN = 560;        // m

  private static final int RUN = 0, HALT = 1, DONE = 2, SPAD = 3;

  // ---------------- state ----------------
  private final GameActivity act;
  private final Voice voice;
  private final Sound sound = new Sound();
  private Thread loop;
  private volatile boolean running;

  private int start, target;          // target = index of next station to stop at
  private int phase = HALT;
  private double s, v;                 // position of loco front (m) and speed (m/s)
  private int notch;                   // 0..8
  private double brakeCmd, brakeAct;   // 0..1
  private boolean emergency, kavachBrake;
  private double simT;                 // sim seconds
  private double clock;                // timetable minutes
  private double haltLeft, haltTotal, haltClockRate;
  private boolean departCalled, greenGiven, earlyMoveWarned;
  private int score;
  private int timeScale = 1;
  private int view;                    // 0 cab, 1 outside
  private boolean paused;
  private double vcdT; private boolean vcdAlarm;
  private double overT;                // seconds of overspeed
  private String msg = ""; private double msgUntil;
  private String msg2 = "";
  private boolean annApproach, annBridge, annRed, annPsr;
  private int lastRedWarned = -1;
  private double kavachWarnT;
  private double seed;

  private static final class Signal {
    double pos; boolean red; double clearAt = -1; boolean starter, home, distant, held;
    int aspect; // 0 R,1 Y,2 YY,3 G
  }
  private final List<Signal> sigs = new ArrayList<>();
  private static final class Zone { double a, b; int limit; String name; }
  private final List<Zone> psr = new ArrayList<>();
  private double otFront = -1, otSpeed;        // oncoming goods train on the other line
  private final Random rnd = new Random();

  // people at platforms
  private static final int CROWD = 260;
  private final float[] pz = new float[CROWD], px = new float[CROWD];
  private final int[] pc = new int[CROWD], ps = new int[CROWD];
  private int crowdStation = -1; private int crowdVisible = CROWD;

  // ---------------- drawing ----------------
  private int W, H; private float hy, f, cx;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path path = new Path();
  private final RectF rf = new RectF();
  private double bendK;

  private static final class Obj implements Comparable<Obj> {
    double d, x; int type, i;
    @Override public int compareTo(Obj o) { return Double.compare(o.d, d); }
  }
  private final ArrayList<Obj> pool = new ArrayList<>();
  private final ArrayList<Obj> objs = new ArrayList<>();
  private int poolUsed;

  private static final int T_TREE = 1, T_HOUSE = 2, T_MAST = 3, T_SIGNAL = 4, T_PERSON = 5, T_BOARD = 6,
      T_KM = 7, T_WAGON = 8, T_GIRDER = 9, T_ROOFPOST = 10, T_LIMIT = 11;

  // touch
  private int throttlePtr = -1, brakePtr = -1;
  private RectF thrR, brkR, hornR, vcdR, viewR, ffR, pauseR;
  private boolean hornHeld; private int hornPtr = -1;

  public GameView(GameActivity a, int startIdx, Voice voice) {
    super(a);
    act = a;
    this.voice = voice;
    getHolder().addCallback(this);
    setFocusable(true);
    start = startIdx;
    SharedPreferences sp = a.getSharedPreferences("rail", Context.MODE_PRIVATE);
    score = startIdx == sp.getInt("station", 0) ? sp.getInt("score", 0) : 0;
    seed = startIdx * 17.0;
    target = start + 1;
    Route.St st = Route.S[start];
    s = st.km * 1000;
    clock = st.dep - 0.6;
    setupSegment(start);
    phase = HALT;
    haltTotal = haltLeft = 12;
    haltClockRate = (0.6 * 60) / haltTotal;
    departCalled = false; greenGiven = false;
    tp.setTypeface(Typeface.DEFAULT_BOLD);
  }

  // =====================================================================
  //  Segment generation
  // =====================================================================
  private void setupSegment(int from) {
    sigs.clear(); psr.clear();
    if (from + 1 >= Route.S.length) return;
    Random r = new Random(from * 7919L + 13);
    double a = Route.S[from].km * 1000, b = Route.S[from + 1].km * 1000;
    double len = b - a;
    Signal st = new Signal(); st.pos = a + 90; st.starter = true; st.held = true; sigs.add(st);
    if (len > 5000) { Signal as = new Signal(); as.pos = a + 1300; sigs.add(as); }
    for (double x = a + 3500; x < b - 3800; x += 1800 + r.nextInt(900)) {
      Signal g = new Signal(); g.pos = x; g.red = r.nextDouble() < 0.12; sigs.add(g);
    }
    Signal di = new Signal(); di.pos = b - 2200; di.distant = true; sigs.add(di);
    Signal ho = new Signal(); ho.pos = b - 1100; ho.home = true; sigs.add(ho);
    Signal tst = new Signal(); tst.pos = b + 90; tst.starter = true; tst.held = true; sigs.add(tst);
    // caution orders (temporary speed restrictions) on long sections
    if (len > 12000 && r.nextDouble() < 0.7) {
      Zone z = new Zone();
      z.a = a + 4000 + r.nextDouble() * (len - 9000); z.b = z.a + 600 + r.nextInt(900);
      z.limit = r.nextBoolean() ? 50 : 75; z.name = "कॉशन ऑर्डर"; psr.add(z);
    }
    for (Route.Bridge br : Route.BRIDGES) {
      double ba = br.fromKm * 1000, bb = br.toKm * 1000;
      if (bb > a && ba < b) { Zone z = new Zone(); z.a = ba - 300; z.b = bb + TRAIN_LEN; z.limit = br.limit; z.name = br.hi; psr.add(z); }
    }
    if (Route.S[from].junctionSlow()) { Zone z = new Zone(); z.a = a - 50; z.b = a + 400 + TRAIN_LEN; z.limit = 30; z.name = "टर्नआउट"; psr.add(z); }
    if (Route.S[from + 1].junctionSlow()) { Zone z = new Zone(); z.a = b - 1100; z.b = b + 200; z.limit = 30; z.name = "लूप लाइन"; psr.add(z); }
    annApproach = annBridge = annRed = annPsr = false;
    lastRedWarned = -1;
  }

  private void updateAspects() {
    int next = 0; // aspect of signal ahead of the last one: treat beyond as red (station starter)
    for (int i = sigs.size() - 1; i >= 0; i--) {
      Signal g = sigs.get(i);
      if (g.red && g.clearAt < 0 && g.pos - s < 2500) g.clearAt = simT + 25 + rnd.nextInt(40);
      if (g.red && g.clearAt >= 0 && simT > g.clearAt) g.red = false;
      int a;
      if (g.held || g.red) a = 0;
      else if (i == sigs.size() - 1) a = 3;
      else a = next == 0 ? 1 : next == 1 ? 2 : 3;
      g.aspect = a;
      next = a;
    }
  }

  private Signal nextSignal() {
    for (Signal g : sigs) if (g.pos > s - 1) return g;
    return null;
  }

  private double limitAt(double x) {
    double l = BASE_LIMIT;
    for (Zone z : psr) if (x >= z.a && x <= z.b) l = Math.min(l, z.limit);
    return l;
  }

  /** speed limit over the whole train length (the train must stay slow until its last coach clears). */
  private double currentLimit() {
    double l = BASE_LIMIT;
    for (Zone z : psr) if (s >= z.a && s - TRAIN_LEN <= z.b) l = Math.min(l, z.limit);
    return l;
  }

  private Zone nextZone() {
    Zone best = null;
    for (Zone z : psr) if (z.a > s && (best == null || z.a < best.a)) best = z;
    return best;
  }

  // =====================================================================
  //  Loop
  // =====================================================================
  @Override public void surfaceCreated(SurfaceHolder h) {
    running = true;
    sound.start();
    loop = new Thread(this, "game");
    loop.start();
    if (phase == HALT && !departCalled) announceStartDuty();
  }

  @Override public void surfaceChanged(SurfaceHolder h, int fmt, int w, int ht) { }

  @Override public void surfaceDestroyed(SurfaceHolder h) {
    running = false;
    try { if (loop != null) loop.join(500); } catch (InterruptedException ignored) { }
    sound.stop();
  }

  @Override public void run() {
    long last = System.nanoTime();
    while (running) {
      long now = System.nanoTime();
      double dt = Math.min(0.05, (now - last) / 1e9);
      last = now;
      if (!paused) {
        double total = dt * timeScale;
        while (total > 0) { double st = Math.min(0.05, total); step(st); total -= st; }
      }
      sound.speed = (float) v; sound.notch = notch; sound.horn = hornHeld;
      sound.brakeHiss = (float) Math.max(0, Math.min(1, (brakeCmd - brakeAct) * 3 + (emergency ? 0.6 : 0)));
      sound.beep = vcdAlarm || overT > 0.5 || kavachWarnT > simT;
      Canvas c = null;
      try {
        c = getHolder().lockCanvas();
        if (c != null) synchronized (getHolder()) { draw0(c); }
      } catch (Exception ignored) {
      } finally {
        if (c != null) try { getHolder().unlockCanvasAndPost(c); } catch (Exception ignored) { }
      }
      long spent = (System.nanoTime() - now) / 1_000_000;
      if (spent < 30) try { Thread.sleep(30 - spent); } catch (InterruptedException ignored) { }
    }
  }

  private void say(String t) { msg = t; msgUntil = simT + 6; }

  // =====================================================================
  //  Simulation step
  // =====================================================================
  private void step(double dt) {
    simT += dt;
    if (phase == DONE || phase == SPAD) { v = Math.max(0, v - 1.0 * dt); return; }
    updateAspects();

    // --- vigilance control device ---
    if (v > 1) vcdT += dt; else vcdT = 0;
    if (vcdT > 75 && !vcdAlarm) { vcdAlarm = true; say("VCD: बटन दबाइए!"); }
    if (vcdAlarm && vcdT > 85) { emergency = true; brakeCmd = 1; vcdAlarm = false; vcdT = 0; score -= 50; voice.urgent("VCD नहीं दबाया, आपातकालीन ब्रेक लग गया।"); say("VCD नहीं दबाया: इमरजेंसी ब्रेक (-50)"); }

    // --- halt handling ---
    if (phase == HALT) {
      clock += dt * haltClockRate / 60.0;
      haltLeft -= dt;
      if (crowdStation == start || crowdStation == target - 1) {
        int want = (int) (CROWD * 0.25 + CROWD * 0.75 * Math.max(0, haltLeft / Math.max(1, haltTotal)));
        crowdVisible = Math.min(crowdVisible, want);
      }
      if (!departCalled && haltLeft < 7) { departCalled = true; announceDeparture(); }
      if (haltLeft <= 0 && !greenGiven) {
        greenGiven = true;
        for (Signal g : sigs) if (g.starter && g.pos < s + 200) g.held = false;
        sound.whistle();
        int nx = target;
        double dist = (Route.S[nx].km - Route.S[nx - 1].km);
        voice.say("hi", "गार्ड साहब ने हरी झंडी दिखा दी है। लाइन क्लियर। अगला स्टॉपेज " + Route.S[nx].hi + ", दूरी " + (int) dist + " किलोमीटर।");
        say("हरी झंडी! गाड़ी चलाइए → " + Route.S[nx].hi + " (" + (int) dist + " km)");
      }
      if (v > 0.3 && !greenGiven && !earlyMoveWarned) { earlyMoveWarned = true; score -= 30; voice.urgent("रुकिए! अभी ठहराव पूरा नहीं हुआ।"); say("ठहराव पूरा नहीं हुआ (-30)"); }
      if (greenGiven && s > Route.S[target - 1].km * 1000 + 30) { phase = RUN; earlyMoveWarned = false; }
    } else {
      clock += dt / 60.0;
    }

    // --- physics ---
    if (emergency) brakeCmd = 1;
    double cmd = Math.max(brakeCmd, kavachBrake ? 0.8 : 0);
    brakeAct += (cmd - brakeAct) * Math.min(1, dt / 1.6);
    double F = 0;
    if (notch > 0 && !emergency && brakeAct < 0.5) F = (notch / 8.0) * Math.min(MAX_TE, POWER / Math.max(v, 1));
    double res = v > 0.01 ? 16e3 + 66 * v * v : 0;
    double dec = brakeAct * 0.62 + (emergency ? 0.33 : 0);
    double a = (F - res) / MASS - (v > 0 ? dec : 0);
    v += a * dt;
    if (v < 0) v = 0;
    s += v * dt;
    if (emergency && v == 0) emergency = false;

    // --- speed limit & Kavach ---
    double lim = currentLimit();
    double kmh = v * 3.6;
    if (kmh > lim + 3) {
      overT += dt;
      if (overT > 1) { score -= 1; overT = 0.6; }
      if (msgUntil < simT) say("गति सीमा " + (int) lim + " — धीमा कीजिए!");
    } else overT = 0;
    if (kmh > lim + 12 && !kavachBrake) { kavachBrake = true; score -= 40; voice.urgent("कवच: गति सीमा पार, ब्रेक लगाया जा रहा है।"); say("कवच ने ब्रेक लगाए (-40)"); }
    if (kavachBrake && kmh < lim - 2) kavachBrake = false;

    Signal ng = nextSignal();
    if (ng != null) {
      double dist = ng.pos - s;
      if (ng.aspect == 0 && dist < 1600 && lastRedWarned != sigs.indexOf(ng) && phase == RUN) {
        lastRedWarned = sigs.indexOf(ng);
        if (!ng.starter) voice.urgent("सावधान लोको पायलट जी, आगे सिग्नल लाल है।");
      }
      if (ng.aspect == 0 && v > 0.5) {
        double need = v * v / (2 * Math.max(1, dist - 25));
        if (need > 0.42) kavachWarnT = simT + 1;
        if (need > 0.6 && !emergency) { emergency = true; brakeCmd = 1; score -= 100; voice.urgent("कवच ने आपातकालीन ब्रेक लगाया! लाल सिग्नल।"); say("कवच: इमरजेंसी ब्रेक (-100)"); }
      }
      if (dist < 0 && ng.aspect == 0) { spad(); return; }
    }

    // --- announcements ---
    if (phase == RUN) {
      double toStop = Route.S[target].km * 1000 - s;
      if (!annApproach && toStop < 2600) { annApproach = true; announceArrival(); }
      Zone z = nextZone();
      if (z != null && z.a - s < 1500 && z.a - s > 0) {
        if (z.name.contains("नदी") && !annBridge) { annBridge = true; voice.say("hi", "आगे " + z.name + " का पुल है। गति सीमा " + z.limit + " किलोमीटर प्रति घंटा।"); say("🌉 आगे " + z.name + " — " + z.limit + " km/h"); }
        else if (z.name.equals("कॉशन ऑर्डर") && !annPsr) { annPsr = true; voice.say("hi", "कॉशन ऑर्डर। आगे गति " + z.limit + " किलोमीटर प्रति घंटा रखें।"); say("⚠ कॉशन ऑर्डर: " + z.limit + " km/h"); }
      }
      // oncoming train on the other line now and then
      if (otFront < 0 && rnd.nextDouble() < dt / 90) { otFront = s + 2500; otSpeed = 15 + rnd.nextInt(12); }
      if (otFront >= 0) { otFront -= otSpeed * dt; if (otFront + 700 < s - 50) otFront = -1; }
      // stop at station
      if (v == 0 && Math.abs(toStop) < 160) arrive(toStop);
      else if (v == 0 && toStop >= 160 && toStop < 900 && msgUntil < simT) say("प्लेटफॉर्म अभी " + (int) toStop + " मीटर आगे है");
    }
  }

  private void spad() {
    phase = SPAD; emergency = true; brakeCmd = 1;
    voice.urgent("लाल सिग्नल पार हो गया! यह गंभीर गलती है। ड्यूटी खत्म।");
    say("🚨 लाल सिग्नल पार (SPAD) — ड्यूटी समाप्त");
  }

  private void arrive(double toStop) {
    Route.St st = Route.S[target];
    int err = (int) Math.round(Math.abs(toStop));
    int pts = err <= 10 ? 100 : err <= 30 ? 70 : err <= 80 ? 40 : 10;
    double late = clock - st.arr;
    int lp = Math.abs(late) <= 5 ? 50 : late < -5 ? 10 : late <= 20 ? 20 : 0;
    score += pts + lp;
    String acc = err <= 10 ? "एकदम सही जगह!" : err <= 30 ? "बढ़िया रोका।" : err <= 80 ? "ठीक है, थोड़ा फर्क रहा।" : "निशान से काफ़ी दूर रुके।";
    String lateTxt = Math.abs(late) <= 5 ? "समय पर" : late > 0 ? ((int) late + " मिनट लेट") : ((int) -late + " मिनट जल्दी");
    msg2 = st.hi + ": " + acc + " (" + err + " m, +" + pts + ")  " + lateTxt + " (+" + lp + ")";
    say(msg2);
    voice.say("hi", st.hi + "। गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + " प्लेटफॉर्म संख्या " + st.pf + " पर खड़ी है।" + (target == Route.S.length - 1 ? "" : " यहाँ इसका ठहराव " + st.haltMin() + " मिनट का है।"));
    voice.say("hi", greeting(st) + " " + acc);
    act.getSharedPreferences("rail", Context.MODE_PRIVATE).edit().putInt("station", target).putInt("score", score).apply();
    if (target == Route.S.length - 1) {
      phase = DONE;
      voice.say("hi", "बधाई हो लोको पायलट जी! आपने " + Route.TRAIN_HI + " को बरौनी से बठिंडा तक पहुँचा दिया। आपका स्कोर " + score + " है।");
      voice.say("pa", "ਬਹੁਤ ਵਧੀਆ ਪਾਇਲਟ ਜੀ, ਬਠਿੰਡਾ ਵਿੱਚ ਤੁਹਾਡਾ ਸਵਾਗਤ ਹੈ।");
      say("🏁 ड्यूटी पूरी! स्कोर " + score);
      return;
    }
    phase = HALT;
    haltTotal = haltLeft = Math.min(55, 12 + st.haltMin() * 5);
    haltClockRate = (Math.max(1, st.dep - clock) * 60) / haltTotal;
    if (haltClockRate < 0.5) haltClockRate = 1;
    departCalled = false; greenGiven = false;
    target++;
    setupSegment(target - 1);
    notch = 0;
  }

  private String greeting(Route.St st) {
    switch (st.state) {
      case "BR": return "प्रणाम ड्राइवर साहेब! गाड़ी बढ़िया चलत बा।";
      case "UP": return "राम राम पायलट साहब! सब ठीक बा?";
      case "DL": return "नमस्ते पायलट जी, दिल्ली में स्वागत है।";
      case "HR": return "राम राम ताऊ! गाड्डी घणी बढ़िया चाल री सै।";
      default: return "सत श्री अकाल पायलट जी!";
    }
  }

  private void announceStartDuty() {
    Route.St st = Route.S[start];
    voice.say("hi", "स्वागत है लोको पायलट जी। आप " + st.hi + " पर " + Route.TRAIN_HI + " के इंजन में हैं। ब्रेक छोड़िए, हरी झंडी का इंतज़ार कीजिए।");
  }

  private void announceDeparture() {
    Route.St st = Route.S[target - 1];
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। डिब्रूगढ़ से चलकर लालगढ़ जंक्शन को जाने वाली गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + ", प्लेटफॉर्म संख्या " + st.pf + " से जाने के लिए तैयार है।");
    if (st.punjab()) voice.say("pa", "ਯਾਤਰੀ ਕਿਰਪਾ ਕਰਕੇ ਧਿਆਨ ਦੇਣ। ਗੱਡੀ ਨੰਬਰ 1 5 9 0 9 ਅਵਧ ਅਸਾਮ ਐਕਸਪ੍ਰੈਸ ਪਲੇਟਫਾਰਮ ਨੰਬਰ " + st.pf + " ਤੋਂ ਜਾਣ ਲਈ ਤਿਆਰ ਹੈ।");
  }

  private void announceArrival() {
    Route.St st = Route.S[target];
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। डिब्रूगढ़ से चलकर लालगढ़ जंक्शन को जाने वाली गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + ", थोड़ी ही देर में प्लेटफॉर्म संख्या " + st.pf + " पर आ रही है।");
    voice.say("en", "May I have your attention please. Train number " + Route.digitsEn(Route.TRAIN_NO) + ", Dibrugarh to Lalgarh Junction " + Route.TRAIN_EN + ", is arriving shortly on platform number " + st.pf + ".");
    if (st.punjab()) voice.say("pa", "ਯਾਤਰੀ ਕਿਰਪਾ ਕਰਕੇ ਧਿਆਨ ਦੇਣ। ਗੱਡੀ ਨੰਬਰ 1 5 9 0 9 ਅਵਧ ਅਸਾਮ ਐਕਸਪ੍ਰੈਸ ਥੋੜ੍ਹੀ ਦੇਰ ਵਿੱਚ ਪਲੇਟਫਾਰਮ ਨੰਬਰ " + st.pf + " ਉੱਤੇ ਆ ਰਹੀ ਹੈ।");
    say("📢 " + st.hi + " आ रहा है — प्लेटफॉर्म " + st.pf + " पर रोकिए");
  }

  // =====================================================================
  //  Crowd
  // =====================================================================
  private static final int[] CLOTH = {
    0xFFD32F2F, 0xFFFFB300, 0xFF1976D2, 0xFF388E3C, 0xFFF5F5F5, 0xFF7B1FA2, 0xFFFF7043, 0xFF5D4037,
    0xFFE91E63, 0xFF00897B, 0xFFFFEB3B, 0xFF455A64, 0xFFFFFFFF, 0xFF8D6E63
  };

  private void ensureCrowd(int st) {
    if (crowdStation == st) return;
    crowdStation = st; crowdVisible = CROWD;
    Random r = new Random(st * 31L + 5);
    boolean big = Route.S[st].haltMin() >= 5;
    for (int i = 0; i < CROWD; i++) {
      double u = r.nextDouble();
      pz[i] = (float) (-(big ? 560 : 420) * Math.pow(u, 0.8) + 15);
      px[i] = (float) (-2.7 - Math.abs(r.nextGaussian()) * (big ? 3.5 : 2.5));
      pc[i] = CLOTH[r.nextInt(CLOTH.length)];
      ps[i] = r.nextInt(100);
    }
  }

  // =====================================================================
  //  Rendering
  // =====================================================================
  private float px(double x, double d) { return (float) (cx + f * (x + bendK * d * d) / d); }
  private float py(double h, double d) { return (float) (hy + f * (CAM_H - h) / d); }

  private Obj obj(int type, double d, double x, int i) {
    Obj o;
    if (poolUsed < pool.size()) o = pool.get(poolUsed); else { o = new Obj(); pool.add(o); }
    poolUsed++;
    o.type = type; o.d = d; o.x = x; o.i = i;
    objs.add(o);
    return o;
  }

  private static double hash(double n) { double x = Math.sin(n * 12.9898) * 43758.5453; return x - Math.floor(x); }

  private int skyTop, skyBot, ground, ground2; private float night;

  private void palette() {
    double h = ((clock % 1440) + 1440) % 1440 / 60.0;
    // night factor 0..1
    double n;
    if (h >= 6.5 && h <= 17.3) n = 0;
    else if (h > 17.3 && h < 19) n = (h - 17.3) / 1.7;
    else if (h >= 5 && h < 6.5) n = 1 - (h - 5) / 1.5;
    else n = 1;
    night = (float) n;
    boolean dusk = (h > 16.8 && h < 18.8) || (h > 5.2 && h < 6.8);
    int dayTop = 0xFF4A90D9, dayBot = dusk ? 0xFFFFB074 : 0xFFBFE3F7;
    skyTop = mix(dayTop, 0xFF050A1A, n);
    skyBot = mix(dayBot, 0xFF141A33, n);
    boolean pb = Route.S[Math.min(target, Route.S.length - 1)].punjab();
    int g = pb ? 0xFF9CB34A : 0xFF6E9B3C;
    ground = mix(g, 0xFF0B140A, n * 0.9);
    ground2 = mix(pb ? 0xFFD4C04A : 0xFF8DB050, 0xFF0B140A, n * 0.9);
  }

  private static int mix(int a, int b, double t) {
    t = Math.max(0, Math.min(1, t));
    int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
    int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
    return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
  }

  private int dim(int c) { return mix(c, 0xFF000000, night * 0.75); }

  private void draw0(Canvas c) {
    canvasRef = c;
    W = c.getWidth(); H = c.getHeight();
    cx = W / 2f; hy = H * 0.40f; f = W * 0.75f;
    bendK = 0.00022 * Math.sin(s / 3100.0 + seed) + 0.00012 * Math.sin(s / 1300.0);
    palette();
    if (view == 0) drawCab(c); else drawSide(c);
    drawHud(c);
  }

  // ---------------------------------------------------------------- cab view
  private void drawCab(Canvas c) {
    p.setShader(new LinearGradient(0, 0, 0, hy, skyTop, skyBot, Shader.TileMode.CLAMP));
    c.drawRect(0, 0, W, hy + 1, p);
    p.setShader(null);
    if (night > 0.6) { p.setColor(0x99FFFFFF); for (int i = 0; i < 40; i++) c.drawCircle((float) (hash(i) * W), (float) (hash(i + 99) * hy * 0.9), 1.5f, p); }
    // distant tree line
    p.setColor(dim(0xFF3F6B2A));
    path.reset(); path.moveTo(0, hy);
    for (int i = 0; i <= 40; i++) path.lineTo(W * i / 40f, hy - H * 0.012f - (float) (hash(i + Math.floor(s / 4000)) * H * 0.025));
    path.lineTo(W, hy); path.close(); c.drawPath(path, p);
    p.setShader(new LinearGradient(0, hy, 0, H, ground2, ground, Shader.TileMode.CLAMP));
    c.drawRect(0, hy, W, H, p);
    p.setShader(null);

    // river under bridge
    for (Route.Bridge br : Route.BRIDGES) {
      double a = br.fromKm * 1000 - s, b = br.toKm * 1000 - s;
      if (b > 2 && a < 3000) strip(-400, 400, 0, Math.max(2, a), b, dim(0xFF3D7FA8));
    }
    // ballast + other line + rails
    strip(-2.2, 2.2, 0, 2, 3000, dim(0xFF7A7068));
    strip(2.8, 7.2, 0, 2, 3000, dim(0xFF6E655E));
    // sleepers
    p.setColor(dim(0xFF4E3B2C));
    double first = Math.ceil((s + 2) / 0.75) * 0.75;
    for (double z = first; z < s + 70; z += 0.75) {
      double d = z - s;
      p.setStrokeWidth(Math.max(1, f * 0.25f / (float) d));
      c.drawLine(px(-1.35, d), py(0, d), px(1.35, d), py(0, d), p);
      c.drawLine(px(3.65, d), py(0, d), px(6.35, d), py(0, d), p);
    }
    rails(c, 0); rails(c, 5);

    // platform at target / current station
    for (int k = Math.max(0, target - 1); k <= Math.min(Route.S.length - 1, target); k++) {
      double stop = Route.S[k].km * 1000 - s;
      double pa = stop - 600, pb = stop + 40;
      if (pb > 2 && pa < 2500) {
        ensureCrowd(k);
        strip(-15, -2.0, 0.85, Math.max(2, pa), pb, dim(0xFFB9B2A6));
        wall(-2.0, 0, 0.85, Math.max(2, pa), pb, dim(0xFF8F877C));
        strip(-2.4, -2.0, 0.851, Math.max(2, pa), pb, dim(0xFFF2D43A));
        // roof
        strip(-11, -3.2, 4.2, Math.max(2, pa + 120), stop - 60, dim(0xFF7B4A33));
        for (double z = pa + 130; z < stop - 60; z += 40) { if (z - 0 > 2) { obj(T_ROOFPOST, z, -3.4, 0); obj(T_ROOFPOST, z, -10.5, 0); } }
        obj(T_BOARD, pa + 20, -6.5, k);
        obj(T_BOARD, stop - 300, -6.5, k);
        for (int i = 0; i < crowdVisible; i++) {
          double d = stop + pz[i];
          if (d > 2 && d < 320) obj(T_PERSON, d, px[i], i);
        }
      }
    }

    // scenery objects
    double base = Math.floor((s - 50) / 30) * 30;
    for (double z = base; z < s + 1400; z += 30) {
      double d = z - s; if (d < 3) continue;
      double hsh = hash(z * 0.37 + 1);
      boolean nearSt = nearStation(z);
      if (!nearSt && hsh < 0.55) obj(T_TREE, d, -(12 + hash(z) * 60), (int) (hsh * 1000));
      if (hash(z + 3) < 0.45) obj(T_TREE, d, 12 + hash(z + 9) * 70, (int) (hash(z + 5) * 1000));
      if (!nearSt && hash(z + 7) < 0.06) obj(T_HOUSE, d, -(25 + hash(z + 8) * 40), (int) (hash(z + 2) * 1000));
    }
    for (double z = Math.floor(s / 60) * 60; z < s + 1500; z += 60) { double d = z - s; if (d > 3) obj(T_MAST, d, -3.0, 0); }
    for (double z = Math.floor(s / 1000) * 1000; z < s + 600; z += 1000) { double d = z - s; if (d > 3) obj(T_KM, d, -2.6, (int) Math.round(z / 1000)); }
    for (int i = 0; i < sigs.size(); i++) { double d = sigs.get(i).pos - s; if (d > 3 && d < 2500) obj(T_SIGNAL, d, -2.9, i); }
    for (Zone z : psr) { double d = z.a - 800 - s; if (d > 3 && d < 900) obj(T_LIMIT, d, -2.8, z.limit); }
    for (Route.Bridge br : Route.BRIDGES) {
      double a = br.fromKm * 1000, b = br.toKm * 1000;
      for (double z = Math.max(a, Math.floor(s / 12) * 12); z <= b && z < s + 1500; z += 12) { double d = z - s; if (d > 2) obj(T_GIRDER, d, 0, 0); }
    }
    if (otFront >= 0) for (int i = 0; i < 40; i++) { double d = otFront + i * 15 - s; if (d > 2 && d < 2500) obj(T_WAGON, d, 5, i); }

    Collections.sort(objs);
    for (Obj o : objs) drawObj(c, o);
    objs.clear(); poolUsed = 0;

    // catenary wire
    p.setColor(0xFF222222); p.setStrokeWidth(1.5f);
    c.drawLine(px(0, 4), py(5.6, 4), px(0, 2500), py(5.6, 2500), p);

    if (night > 0.3) { // headlight
      p.setShader(new LinearGradient(0, H * 0.75f, 0, hy, 0x00FFF6C8, (int) (0x55 * night) << 24 | 0xFFF6C8, Shader.TileMode.CLAMP));
      path.reset(); path.moveTo(W * 0.2f, H); path.lineTo(cx - W * 0.03f, hy + 4); path.lineTo(cx + W * 0.03f, hy + 4); path.lineTo(W * 0.8f, H); path.close();
      c.drawPath(path, p); p.setShader(null);
    }
    // cab window frame
    p.setColor(0xFF2B2B2E);
    c.drawRect(0, 0, W, H * 0.035f, p);
    c.drawRect(W * 0.485f, 0, W * 0.515f, H * 0.62f, p);
  }

  private boolean nearStation(double z) {
    for (int k = Math.max(0, target - 1); k <= Math.min(Route.S.length - 1, target); k++) {
      double st = Route.S[k].km * 1000;
      if (z > st - 900 && z < st + 300) return true;
    }
    return false;
  }

  private void rails(Canvas c, double x0) {
    p.setColor(dim(0xFFC9C9C9));
    for (int side = -1; side <= 1; side += 2) {
      double x = x0 + side * 0.84;
      path.reset();
      boolean firstPt = true;
      for (int i = 0; i <= 40; i++) {
        double d = 2 * Math.pow(1500, i / 40.0);
        float X = px(x, d), Y = py(0.15, d);
        if (firstPt) { path.moveTo(X, Y); firstPt = false; } else path.lineTo(X, Y);
      }
      p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2, W / 260f));
      c.drawPath(path, p);
      p.setStyle(Paint.Style.FILL);
    }
  }

  /** horizontal surface from x1..x2 at height h between distances d0..d1 (follows the curve). */
  private void strip(double x1, double x2, double h, double d0, double d1, int color) {
    if (d1 <= d0) return;
    path.reset();
    int n = 16;
    for (int i = 0; i <= n; i++) { double d = d0 * Math.pow(d1 / d0, i / (double) n); float X = px(x1, d), Y = py(h, d); if (i == 0) path.moveTo(X, Y); else path.lineTo(X, Y); }
    for (int i = n; i >= 0; i--) { double d = d0 * Math.pow(d1 / d0, i / (double) n); path.lineTo(px(x2, d), py(h, d)); }
    path.close();
    p.setColor(color);
    canvasRef.drawPath(path, p);
  }

  private void wall(double x, double h0, double h1, double d0, double d1, int color) {
    if (d1 <= d0) return;
    path.reset();
    int n = 16;
    for (int i = 0; i <= n; i++) { double d = d0 * Math.pow(d1 / d0, i / (double) n); float X = px(x, d), Y = py(h1, d); if (i == 0) path.moveTo(X, Y); else path.lineTo(X, Y); }
    for (int i = n; i >= 0; i--) { double d = d0 * Math.pow(d1 / d0, i / (double) n); path.lineTo(px(x, d), py(h0, d)); }
    path.close();
    p.setColor(color);
    canvasRef.drawPath(path, p);
  }

  private Canvas canvasRef;

  private void drawObj(Canvas c, Obj o) {
    double d = o.d;
    float sc = (float) (f / d);
    switch (o.type) {
      case T_TREE: {
        float X = px(o.x, d), Yg = py(0, d);
        double hgt = 6 + (o.i % 7);
        float top = py(hgt, d);
        p.setColor(dim(0xFF5B4130));
        c.drawRect(X - sc * 0.25f, py(hgt * 0.45, d), X + sc * 0.25f, Yg, p);
        int leaf = (o.i % 3 == 0) ? 0xFF2E6B2E : (o.i % 3 == 1 ? 0xFF3C7D33 : 0xFF4E8A2E);
        p.setColor(dim(leaf));
        float r = sc * (float) (2.2 + (o.i % 5) * 0.4);
        c.drawCircle(X, top + r * 0.8f, r, p);
        c.drawCircle(X - r * 0.6f, top + r * 1.3f, r * 0.8f, p);
        c.drawCircle(X + r * 0.6f, top + r * 1.3f, r * 0.8f, p);
        break;
      }
      case T_HOUSE: {
        float X = px(o.x, d), Yg = py(0, d), top = py(3.2, d);
        float w = sc * 7;
        int[] walls = {0xFFE8D7B0, 0xFFD98C5F, 0xFFBFD3E6, 0xFFE6C36A};
        p.setColor(dim(walls[o.i % walls.length])); c.drawRect(X - w / 2, top, X + w / 2, Yg, p);
        p.setColor(dim(0xFF8C3B2A)); c.drawRect(X - w * 0.55f, top - sc * 0.6f, X + w * 0.55f, top, p);
        p.setColor(night > 0.5 ? 0xFFFFD54F : dim(0xFF3A3A3A)); c.drawRect(X - w * 0.2f, top + sc, X - w * 0.05f, top + sc * 1.8f, p);
        break;
      }
      case T_MAST: {
        float X = px(o.x, d), Yg = py(0, d), top = py(6.2, d);
        p.setColor(dim(0xFF6D6D6D)); p.setStrokeWidth(Math.max(1, sc * 0.25f));
        c.drawLine(X, Yg, X, top, p);
        c.drawLine(X, py(5.9, d), px(0.3, d), py(5.9, d), p);
        break;
      }
      case T_ROOFPOST: {
        float X = px(o.x, d);
        p.setColor(dim(0xFF5F5F5F)); p.setStrokeWidth(Math.max(1, sc * 0.2f));
        c.drawLine(X, py(0.85, d), X, py(4.2, d), p);
        break;
      }
      case T_SIGNAL: {
        Signal g = sigs.get(o.i);
        float X = px(o.x, d), Yg = py(0, d), top = py(5.2, d);
        p.setColor(dim(0xFF9E9E9E)); p.setStrokeWidth(Math.max(1, sc * 0.18f));
        c.drawLine(X, Yg, X, top, p);
        float hw = sc * 0.55f, hh = sc * 1.9f;
        p.setColor(0xFF111111);
        rf.set(X - hw, top - hh, X + hw, top); c.drawRoundRect(rf, hw * 0.4f, hw * 0.4f, p);
        float r = Math.max(2, sc * 0.2f);
        float[] ly = {top - hh * 0.82f, top - hh * 0.58f, top - hh * 0.36f, top - hh * 0.14f}; // Y(top), G, R, Y(bottom)
        int a = g.aspect;
        int[] on = {0x33FFEB3B, 0x3300E676, 0x33FF1744, 0x33FFEB3B};
        if (a == 0) on[2] = 0xFFFF1744; else if (a == 1) on[3] = 0xFFFFEB3B; else if (a == 2) { on[0] = 0xFFFFEB3B; on[3] = 0xFFFFEB3B; } else on[1] = 0xFF00E676;
        for (int k = 0; k < 4; k++) {
          p.setColor(on[k]); c.drawCircle(X, ly[k], r, p);
          if ((on[k] >>> 24) == 0xFF) { p.setColor((on[k] & 0x00FFFFFF) | 0x44000000); c.drawCircle(X, ly[k], r * (2.5f + night * 3), p); }
        }
        if (d < 200) { // number plate
          tp.setColor(0xFF000000); tp.setTextSize(Math.max(8, sc * 0.4f));
          p.setColor(0xFFF5F5F5); c.drawRect(X - hw, top + sc * 0.1f, X + hw, top + sc * 0.6f, p);
          c.drawText(g.home ? "H" : g.distant ? "D" : g.starter ? "S" : "A", X - hw * 0.4f, top + sc * 0.5f, tp);
        }
        break;
      }
      case T_PERSON: {
        float X = px(o.x, d), feet = py(0.85, d);
        int i = o.i;
        double hgt = 1.5 + (ps[i] % 30) / 100.0;
        boolean sitting = ps[i] % 9 == 0;
        float head = py(0.85 + (sitting ? 1.0 : hgt), d);
        float w = sc * 0.26f;
        p.setColor(dim(pc[i]));
        c.drawRect(X - w, head + sc * 0.18f, X + w, feet - (sitting ? 0 : sc * 0.55f), p);
        if (!sitting) { p.setColor(dim(ps[i] % 2 == 0 ? 0xFF37474F : pc[i])); c.drawRect(X - w * 0.9f, feet - sc * 0.6f, X + w * 0.9f, feet, p); }
        p.setColor(dim(0xFF8D5524)); c.drawCircle(X, head + sc * 0.1f, sc * 0.13f, p);
        p.setColor(dim(0xFF1B1B1B)); c.drawCircle(X, head + sc * 0.05f, sc * 0.12f, p);
        if (ps[i] % 11 == 0) { p.setColor(dim(0xFF6D4C41)); c.drawRect(X + w, feet - sc * 0.45f, X + w * 2.6f, feet - sc * 0.1f, p); } // luggage
        if (ps[i] % 13 == 0 && phase == HALT) { p.setColor(dim(pc[i])); p.setStrokeWidth(sc * 0.08f); c.drawLine(X + w, head + sc * 0.4f, X + w * 2.2f, head - sc * 0.2f + (float) Math.sin(simT * 6 + i) * sc * 0.2f, p); }
        break;
      }
      case T_BOARD: {
        Route.St st = Route.S[o.i];
        float X = px(o.x, d), top = py(4.4, d), bot = py(2.8, d);
        float w = sc * 4.8f;
        p.setColor(dim(0xFF555555)); p.setStrokeWidth(Math.max(1, sc * 0.12f));
        c.drawLine(X - w * 0.4f, bot, X - w * 0.4f, py(0.85, d), p); c.drawLine(X + w * 0.4f, bot, X + w * 0.4f, py(0.85, d), p);
        p.setColor(dim(0xFFFFD600)); c.drawRect(X - w / 2, top, X + w / 2, bot, p);
        p.setColor(0xFF111111); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, sc * 0.08f)); c.drawRect(X - w / 2, top, X + w / 2, bot, p); p.setStyle(Paint.Style.FILL);
        if (sc > 6) {
          tp.setColor(0xFF111111); tp.setTextAlign(Paint.Align.CENTER);
          String a = st.punjab() ? Route.punjabiName(st) : st.hi;
          tp.setTextSize(sc * 0.42f); c.drawText(a, X, top + (bot - top) * (st.punjab() ? 0.3f : 0.38f), tp);
          if (st.punjab()) c.drawText(st.hi, X, top + (bot - top) * 0.62f, tp);
          tp.setTextSize(sc * 0.34f); c.drawText(st.en.toUpperCase(Locale.ROOT), X, top + (bot - top) * 0.9f, tp);
          tp.setTextAlign(Paint.Align.LEFT);
        }
        break;
      }
      case T_KM: {
        float X = px(o.x, d), Yg = py(0, d), top = py(1.1, d);
        p.setColor(dim(0xFFFAFAFA)); c.drawRect(X - sc * 0.35f, top, X + sc * 0.35f, Yg, p);
        if (sc > 18) { tp.setColor(0xFF000000); tp.setTextSize(sc * 0.28f); tp.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf(o.i), X, top + sc * 0.45f, tp); tp.setTextAlign(Paint.Align.LEFT); }
        break;
      }
      case T_LIMIT: {
        float X = px(o.x, d), top = py(3.0, d);
        p.setColor(dim(0xFF9E9E9E)); p.setStrokeWidth(Math.max(1, sc * 0.1f)); c.drawLine(X, py(0, d), X, top, p);
        float r = sc * 0.55f;
        p.setColor(0xFFFFFFFF); c.drawCircle(X, top - r, r, p);
        p.setColor(0xFFD50000); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.2f); c.drawCircle(X, top - r, r * 0.9f, p); p.setStyle(Paint.Style.FILL);
        if (sc > 10) { tp.setColor(0xFF000000); tp.setTextSize(r * 0.8f); tp.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf(o.i), X, top - r * 0.7f, tp); tp.setTextAlign(Paint.Align.LEFT); }
        break;
      }
      case T_GIRDER: {
        p.setColor(dim(0xFF5A6570)); p.setStrokeWidth(Math.max(1, sc * 0.25f));
        for (int sd = -1; sd <= 1; sd += 2) {
          float X = px(sd * 3.4, d), X2 = px(sd * 3.4, d + 12);
          c.drawLine(X, py(0, d), X, py(6.5, d), p);
          c.drawLine(X, py(0, d), X2, py(6.5, d + 12), p);
          c.drawLine(X, py(6.5, d), X2, py(6.5, d + 12), p);
        }
        c.drawLine(px(-3.4, d), py(6.5, d), px(3.4, d), py(6.5, d), p);
        break;
      }
      case T_WAGON: {
        float x1 = px(3.7, d), x2 = px(3.7, d + 14);
        float yt1 = py(3.9, d), yb1 = py(0.6, d), yt2 = py(3.9, d + 14), yb2 = py(0.6, d + 14);
        path.reset(); path.moveTo(x1, yt1); path.lineTo(x2, yt2); path.lineTo(x2, yb2); path.lineTo(x1, yb1); path.close();
        p.setColor(dim(o.i == 0 ? 0xFFB71C1C : (o.i % 2 == 0 ? 0xFF6D4C41 : 0xFF5D4037)));
        c.drawPath(path, p);
        if (o.i == 0) { // loco face
          p.setColor(dim(0xFFB71C1C)); c.drawRect(px(3.7, d), py(4.2, d), px(6.3, d), py(0.6, d), p);
          p.setColor(0xFFFFF59D); c.drawCircle(px(5, d), py(3.9, d), sc * 0.18f, p);
          p.setColor(0xFF263238); c.drawRect(px(4.1, d), py(3.4, d), px(5.9, d), py(2.5, d), p);
        }
        break;
      }
    }
  }

  // ---------------------------------------------------------------- outside view
  private void drawSide(Canvas c) {
    p.setShader(new LinearGradient(0, 0, 0, H * 0.55f, skyTop, skyBot, Shader.TileMode.CLAMP));
    c.drawRect(0, 0, W, H * 0.55f, p); p.setShader(null);
    float gy = H * 0.62f; // rail level
    float m = W / 70f;    // pixels per metre
    // far hills / trees (parallax)
    p.setColor(dim(0xFF4F7A3A));
    path.reset(); path.moveTo(0, H * 0.55f);
    for (int i = 0; i <= 30; i++) { double wx = (s * 0.15) / 40 + i; path.lineTo(W * i / 30f, H * 0.47f - (float) (hash(Math.floor(wx)) * H * 0.06)); }
    path.lineTo(W, H * 0.55f); path.close(); c.drawPath(path, p);
    p.setColor(ground2); c.drawRect(0, H * 0.53f, W, gy, p);
    p.setColor(ground); c.drawRect(0, gy, W, H, p);
    // trees mid layer
    double mid = s * 0.5;
    for (int k = (int) Math.floor((mid - 20) / 9); k < (mid + W / m * 1.2) / 9; k++) {
      if (hash(k * 1.7) > 0.5) continue;
      float X = (float) ((k * 9 - mid) * m * 0.5 + W * 0.2);
      float hh = (float) (5 + hash(k) * 5) * m * 0.5f;
      p.setColor(dim(0xFF2F6B2F)); c.drawCircle(X, H * 0.54f - hh, hh * 0.45f, p);
      p.setColor(dim(0xFF5B4130)); c.drawRect(X - 2, H * 0.54f - hh * 0.6f, X + 2, H * 0.55f, p);
    }
    float locoX = W * 0.80f; // loco front on screen
    // platform
    for (int k = Math.max(0, target - 1); k <= Math.min(Route.S.length - 1, target); k++) {
      double stop = Route.S[k].km * 1000;
      float a = (float) (locoX + (stop - 600 - s) * m), b = (float) (locoX + (stop + 40 - s) * m);
      if (b < 0 || a > W) continue;
      ensureCrowd(k);
      p.setColor(dim(0xFFB9B2A6)); c.drawRect(a, gy + m * 0.2f, b, gy + m * 1.4f, p);
      p.setColor(dim(0xFFF2D43A)); c.drawRect(a, gy + m * 0.2f, b, gy + m * 0.4f, p);
      for (int i = 0; i < crowdVisible; i++) {
        float X = (float) (locoX + (stop + pz[i] - s) * m);
        if (X < -10 || X > W + 10) continue;
        float yy = gy + m * (1.2f + (-px[i] - 2.7f) * 0.25f);
        p.setColor(dim(pc[i])); c.drawRect(X - m * 0.25f, yy - m * 1.4f, X + m * 0.25f, yy - m * 0.5f, p);
        p.setColor(dim(0xFF37474F)); c.drawRect(X - m * 0.22f, yy - m * 0.5f, X + m * 0.22f, yy, p);
        p.setColor(dim(0xFF1B1B1B)); c.drawCircle(X, yy - m * 1.6f, m * 0.2f, p);
      }
      tp.setTextSize(m * 0.9f); tp.setColor(0xFF111111);
      float bx = (float) (locoX + (stop - 300 - s) * m);
      p.setColor(dim(0xFFFFD600)); c.drawRect(bx - m * 4, gy - m * 7, bx + m * 4, gy - m * 4.6f, p);
      tp.setTextAlign(Paint.Align.CENTER); c.drawText(Route.S[k].hi, bx, gy - m * 5.6f, tp);
      tp.setTextSize(m * 0.6f); c.drawText(Route.S[k].en.toUpperCase(Locale.ROOT), bx, gy - m * 4.85f, tp); tp.setTextAlign(Paint.Align.LEFT);
    }
    // track
    p.setColor(dim(0xFF7A7068)); c.drawRect(0, gy, W, gy + m * 0.6f, p);
    p.setColor(dim(0xFFBDBDBD)); c.drawRect(0, gy - m * 0.12f, W, gy, p);
    // OHE masts
    for (double z = Math.floor((s - 100) / 60) * 60; z < s + 40; z += 60) {
      float X = (float) (locoX + (z - s) * m);
      p.setColor(dim(0xFF6D6D6D)); c.drawRect(X - m * 0.12f, gy - m * 6.5f, X + m * 0.12f, gy, p);
    }
    p.setColor(0xFF222222); c.drawRect(0, gy - m * 5.6f, W, gy - m * 5.55f, p);
    // the train: loco + coaches going left
    float x = locoX;
    drawLocoSide(c, x - m * 19.5f, gy, m);
    x -= m * 20;
    String[] coaches = {"SLR", "GEN", "GEN", "S1", "S2", "S3", "S4", "S5", "B1", "B2", "A1", "S6", "S7", "GEN", "GEN", "SLR"};
    for (int i = 0; i < coaches.length && x > -m * 25; i++) {
      drawCoachSide(c, x - m * 22.5f, gy, m, coaches[i], i);
      x -= m * 23.2f;
    }
  }

  private void drawLocoSide(Canvas c, float x, float gy, float m) {
    float top = gy - m * 4.2f, bot = gy - m * 1.1f;
    p.setColor(dim(0xFFC62828)); rf.set(x, top, x + m * 19.5f, bot); c.drawRoundRect(rf, m * 0.6f, m * 0.6f, p);
    p.setColor(dim(0xFFF5E6C8)); c.drawRect(x, bot - m * 1.0f, x + m * 19.5f, bot - m * 0.6f, p);
    p.setColor(dim(0xFF263238)); c.drawRect(x + m * 17.2f, top + m * 0.5f, x + m * 19.0f, top + m * 1.5f, p);
    c.drawRect(x + m * 0.5f, top + m * 0.5f, x + m * 2.3f, top + m * 1.5f, p);
    tp.setColor(0xFFFFFFFF); tp.setTextSize(m * 0.8f); c.drawText("WAP-4  22xxx", x + m * 6, top + m * 1.6f, tp);
    p.setColor(0xFF333333); p.setStrokeWidth(m * 0.12f);
    c.drawLine(x + m * 6, top, x + m * 8, top - m * 1.2f, p); c.drawLine(x + m * 8, top - m * 1.2f, x + m * 10, top - m * 1.2f, p); // pantograph
    c.drawLine(x + m * 10, top - m * 1.2f, x + m * 8, top, p);
    wheels(c, x + m * 3, gy, m, 3); wheels(c, x + m * 13, gy, m, 3);
    if (night > 0.3) { p.setColor(0x88FFF59D); c.drawCircle(x + m * 19.6f, top + m * 0.4f, m * 0.6f, p); }
  }

  private void drawCoachSide(Canvas c, float x, float gy, float m, String code, int idx) {
    float top = gy - m * 4.0f, bot = gy - m * 1.1f;
    boolean ac = code.startsWith("A") || code.startsWith("B");
    int body = ac ? 0xFF1A3A6E : (code.equals("GEN") || code.equals("SLR") ? 0xFF8B2E2E : 0xFF1E4F8F);
    p.setColor(dim(body)); rf.set(x, top, x + m * 22.5f, bot); c.drawRoundRect(rf, m * 0.4f, m * 0.4f, p);
    p.setColor(dim(0xFFF5E6C8)); c.drawRect(x, bot - m * 0.5f, x + m * 22.5f, bot - m * 0.3f, p);
    // windows with passengers
    for (int w = 0; w < 9; w++) {
      float wx = x + m * (2.6f + w * 2.1f);
      p.setColor(ac ? dim(0xFF90A4AE) : 0xFF1B1B1B); c.drawRect(wx, top + m * 0.9f, wx + m * 1.3f, top + m * 1.9f, p);
      if (!ac || w % 2 == 0) {
        int seedp = idx * 31 + w;
        p.setColor(dim(0xFF1B1B1B)); c.drawCircle(wx + m * 0.4f, top + m * 1.35f, m * 0.22f, p);
        if (code.equals("GEN") || seedp % 3 == 0) c.drawCircle(wx + m * 0.95f, top + m * 1.4f, m * 0.22f, p);
        if (!ac) { p.setColor(0xFF555555); for (int b = 1; b < 4; b++) c.drawLine(wx, top + m * 0.9f + b * m * 0.25f, wx + m * 1.3f, top + m * 0.9f + b * m * 0.25f, p); }
      }
    }
    // doors, crowded general coaches with people at the doors
    p.setColor(dim(0xFF0D0D0D)); c.drawRect(x + m * 0.6f, top + m * 0.6f, x + m * 1.8f, bot - m * 0.2f, p); c.drawRect(x + m * 20.7f, top + m * 0.6f, x + m * 21.9f, bot - m * 0.2f, p);
    if (code.equals("GEN")) {
      for (int k = 0; k < 3; k++) {
        float dx = x + m * (0.8f + k * 0.4f);
        p.setColor(dim(CLOTH[(idx + k) % CLOTH.length])); c.drawRect(dx, top + m * 1.2f, dx + m * 0.35f, bot - m * 0.6f, p);
        p.setColor(dim(0xFF1B1B1B)); c.drawCircle(dx + m * 0.17f, top + m * 1.05f, m * 0.18f, p);
      }
    }
    tp.setColor(0xFFFFFFFF); tp.setTextSize(m * 0.7f); c.drawText(code, x + m * 10.5f, bot - m * 0.8f, tp);
    if (code.equals("GEN")) { tp.setTextSize(m * 0.5f); c.drawText("सामान्य", x + m * 13, bot - m * 0.8f, tp); }
    wheels(c, x + m * 2.5f, gy, m, 2); wheels(c, x + m * 18f, gy, m, 2);
  }

  private void wheels(Canvas c, float x, float gy, float m, int n) {
    p.setColor(0xFF212121); c.drawRect(x - m * 0.4f, gy - m * 1.4f, x + m * (n - 1) * 1.8f + m * 0.4f, gy - m * 0.9f, p);
    for (int i = 0; i < n; i++) {
      float wx = x + i * m * 1.8f;
      p.setColor(0xFF424242); c.drawCircle(wx, gy - m * 0.5f, m * 0.5f, p);
      p.setColor(0xFF9E9E9E); double ang = s / 0.55; c.drawLine(wx, gy - m * 0.5f, wx + (float) Math.cos(ang) * m * 0.45f, gy - m * 0.5f + (float) Math.sin(ang) * m * 0.45f, p);
    }
  }

  // ---------------------------------------------------------------- HUD
  private void drawHud(Canvas c) {
    float u = H / 100f;
    // top info bar
    p.setColor(0xB0000000); c.drawRect(0, 0, W, u * 11, p);
    tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 4.2f);
    Route.St nx = Route.S[Math.min(target, Route.S.length - 1)];
    double toStop = nx.km * 1000 - s;
    String dist = phase == HALT ? "ठहराव: " + (int) Math.max(0, Math.ceil(haltLeft)) + " से" : (toStop > 1000 ? String.format(Locale.US, "%.1f km", toStop / 1000) : (int) toStop + " m");
    c.drawText("अगला: " + nx.hi + " (" + nx.code + ")  •  " + dist, u * 2, u * 5, tp);
    tp.setTextSize(u * 3.3f); tp.setColor(0xFFFFE082);
    c.drawText("🕒 " + Route.hhmm(clock) + "   समय सारणी: " + Route.hhmm(nx.arr) + "   15909 अवध असम एक्सप्रेस", u * 2, u * 9.4f, tp);
    tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 4.2f);
    c.drawText("⭐ " + score, W - u * 14, u * 5, tp);
    tp.setTextSize(u * 3.2f); tp.setColor(0xFFB0BEC5);
    c.drawText("x" + timeScale + (view == 0 ? "  केबिन" : "  बाहर"), W - u * 14, u * 9.4f, tp);
    tp.setTextAlign(Paint.Align.LEFT);
    pauseR = new RectF(W - u * 12, u * 1, W - u * 2, u * 10);
    p.setColor(0xFF37474F); c.drawRoundRect(pauseR, u, u, p);
    tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 5); tp.setTextAlign(Paint.Align.CENTER); c.drawText(paused ? "▶" : "⏸", pauseR.centerX(), pauseR.centerY() + u * 1.8f, tp); tp.setTextAlign(Paint.Align.LEFT);

    // signal + limit panel (top-left under bar)
    Signal ng = nextSignal();
    float sx = u * 2, sy = u * 13;
    p.setColor(0xB0000000); rf.set(sx, sy, sx + u * 30, sy + u * 11); c.drawRoundRect(rf, u, u, p);
    if (ng != null) {
      int col = ng.aspect == 0 ? 0xFFFF1744 : ng.aspect == 3 ? 0xFF00E676 : 0xFFFFEB3B;
      p.setColor(col); c.drawCircle(sx + u * 4, sy + u * 5.5f, u * 2.6f, p);
      if (ng.aspect == 2) c.drawCircle(sx + u * 9.5f, sy + u * 5.5f, u * 2.6f, p);
      tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 3.3f);
      String nm = ng.aspect == 0 ? "लाल" : ng.aspect == 1 ? "पीला" : ng.aspect == 2 ? "डबल पीला" : "हरा";
      c.drawText(nm + " " + (int) Math.max(0, ng.pos - s) + "m", sx + u * 13, sy + u * 6.6f, tp);
    }
    double lim = currentLimit();
    p.setColor(0xFFFFFFFF); c.drawCircle(sx + u * 36, sy + u * 5.5f, u * 5, p);
    p.setColor(0xFFD50000); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.9f); c.drawCircle(sx + u * 36, sy + u * 5.5f, u * 4.4f, p); p.setStyle(Paint.Style.FILL);
    tp.setColor(0xFF000000); tp.setTextSize(u * 3.6f); tp.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf((int) lim), sx + u * 36, sy + u * 6.8f, tp); tp.setTextAlign(Paint.Align.LEFT);
    Zone z = nextZone();
    if (z != null && z.a - s < 3000) { tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 3); c.drawText("आगे " + z.limit + " (" + z.name + ") " + (int) (z.a - s) + "m", sx, sy + u * 15, tp); }

    // dashboard
    float dy = H * 0.70f;
    if (view == 0) { p.setColor(0xFF263238); c.drawRect(0, dy, W, H, p); p.setColor(0xFF37474F); c.drawRect(0, dy, W, dy + u * 1.2f, p); }
    else { p.setColor(0x88000000); c.drawRect(0, dy, W, H, p); }

    // speedometer
    float scx = W * 0.5f, scy = H * 0.86f, rr = u * 13;
    p.setColor(0xFF111111); c.drawCircle(scx, scy, rr, p);
    p.setColor(0xFFECEFF1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.6f); c.drawCircle(scx, scy, rr, p);
    for (int k = 0; k <= 140; k += 10) {
      double ang = Math.toRadians(150 + k * 240.0 / 140);
      float r1 = rr * (k % 20 == 0 ? 0.80f : 0.88f);
      c.drawLine(scx + (float) Math.cos(ang) * r1, scy + (float) Math.sin(ang) * r1, scx + (float) Math.cos(ang) * rr * 0.96f, scy + (float) Math.sin(ang) * rr * 0.96f, p);
    }
    double la = Math.toRadians(150 + Math.min(140, lim) * 240.0 / 140);
    p.setColor(0xFFFF1744); p.setStrokeWidth(u * 1.1f);
    c.drawLine(scx + (float) Math.cos(la) * rr * 0.80f, scy + (float) Math.sin(la) * rr * 0.80f, scx + (float) Math.cos(la) * rr, scy + (float) Math.sin(la) * rr, p);
    p.setStyle(Paint.Style.FILL);
    double kmh = v * 3.6;
    double na = Math.toRadians(150 + Math.min(140, kmh) * 240.0 / 140);
    p.setColor(0xFFFFC107); p.setStrokeWidth(u * 0.8f);
    c.drawLine(scx, scy, scx + (float) Math.cos(na) * rr * 0.85f, scy + (float) Math.sin(na) * rr * 0.85f, p);
    tp.setTextAlign(Paint.Align.CENTER); tp.setColor(kmh > lim + 3 ? 0xFFFF5252 : 0xFFFFFFFF); tp.setTextSize(u * 6);
    c.drawText(String.valueOf((int) Math.round(kmh)), scx, scy + rr * 0.55f, tp);
    tp.setTextSize(u * 2.4f); tp.setColor(0xFFB0BEC5); c.drawText("km/h", scx, scy + rr * 0.80f, tp);
    tp.setTextAlign(Paint.Align.LEFT);

    // throttle (left) and brake (right) levers
    thrR = new RectF(u * 2, dy - u * 26, u * 16, H - u * 2);
    brkR = new RectF(W - u * 16, dy - u * 26, W - u * 2, H - u * 2);
    lever(c, thrR, notch / 8f, "पावर " + notch, 0xFF43A047, true);
    lever(c, brkR, (float) brakeCmd, emergency ? "आपात" : "ब्रेक " + (int) Math.round(brakeCmd * 100) + "%", emergency ? 0xFFD50000 : 0xFFE53935, false);

    // buttons
    float by = H * 0.78f, bh = u * 14, bw = W * 0.085f;
    hornR = new RectF(W * 0.13f, by, W * 0.13f + bw, by + bh);
    vcdR = new RectF(W * 0.23f, by, W * 0.23f + bw, by + bh);
    viewR = new RectF(W * 0.65f, by, W * 0.65f + bw, by + bh);
    ffR = new RectF(W * 0.75f, by, W * 0.75f + bw, by + bh);
    button(c, hornR, "📯 हॉर्न", hornHeld ? 0xFFFFA000 : 0xFF455A64);
    button(c, vcdR, "VCD", vcdAlarm ? ((int) (simT * 4) % 2 == 0 ? 0xFFFF6F00 : 0xFFFFD54F) : 0xFF455A64);
    button(c, viewR, view == 0 ? "🚆 बाहर" : "🪟 केबिन", 0xFF455A64);
    button(c, ffR, "⏩ x" + timeScale, 0xFF455A64);

    // brake pipe pressure gauge text
    tp.setColor(0xFFB0BEC5); tp.setTextSize(u * 2.6f);
    c.drawText(String.format(Locale.US, "BP %.1f kg/cm²", 5.0 - brakeAct * 1.5 - (emergency ? 3.5 : 0)), W * 0.13f, H * 0.75f, tp);
    if (kavachBrake || kavachWarnT > simT) { tp.setColor(0xFFFF5252); c.drawText("कवच सक्रिय", W * 0.65f, H * 0.75f, tp); }

    // messages
    if (simT < msgUntil || phase == DONE || phase == SPAD) {
      tp.setTextSize(u * 4.4f);
      float tw = tp.measureText(msg);
      p.setColor(0xCC000000); rf.set(cx - tw / 2 - u * 2, H * 0.47f, cx + tw / 2 + u * 2, H * 0.47f + u * 7.5f); c.drawRoundRect(rf, u, u, p);
      tp.setColor(phase == SPAD ? 0xFFFF5252 : 0xFFFFFFFF); tp.setTextAlign(Paint.Align.CENTER);
      c.drawText(msg, cx, H * 0.47f + u * 5.3f, tp); tp.setTextAlign(Paint.Align.LEFT);
    }
    if (phase == DONE || phase == SPAD || paused) {
      tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(u * 3.6f); tp.setColor(0xFFFFFFFF);
      c.drawText(paused ? "रुका हुआ — ▶ दबाकर जारी रखें, या बैक दबाकर मेन्यू" : "बैक दबाकर मेन्यू पर जाएँ", cx, H * 0.60f, tp);
      tp.setTextAlign(Paint.Align.LEFT);
    }
  }

  private void lever(Canvas c, RectF r, float val, String label, int color, boolean throttle) {
    float u = H / 100f;
    p.setColor(0xFF1C2429); c.drawRoundRect(r, u * 1.5f, u * 1.5f, p);
    float slotTop = r.top + u * 6, slotBot = r.bottom - u * 3;
    p.setColor(0xFF000000); c.drawRect(r.centerX() - u * 0.8f, slotTop, r.centerX() + u * 0.8f, slotBot, p);
    int marks = throttle ? 8 : 10;
    p.setColor(0xFF78909C); p.setStrokeWidth(u * 0.3f);
    for (int k = 0; k <= marks; k++) { float y = slotTop + (slotBot - slotTop) * k / marks; c.drawLine(r.left + u * 2, y, r.left + u * 4, y, p); }
    if (!throttle) { p.setColor(0x55D50000); c.drawRect(r.left + u, slotBot - (slotBot - slotTop) * 0.08f, r.right - u, slotBot, p); }
    float y = throttle ? slotBot - (slotBot - slotTop) * val : slotTop + (slotBot - slotTop) * val;
    p.setColor(color); rf.set(r.left + u * 1.5f, y - u * 2.6f, r.right - u * 1.5f, y + u * 2.6f); c.drawRoundRect(rf, u, u, p);
    tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 2.8f); tp.setTextAlign(Paint.Align.CENTER);
    c.drawText(label, r.centerX(), r.top + u * 4, tp); tp.setTextAlign(Paint.Align.LEFT);
  }

  private void button(Canvas c, RectF r, String t, int color) {
    float u = H / 100f;
    p.setColor(color); c.drawRoundRect(r, u * 1.5f, u * 1.5f, p);
    tp.setColor(0xFFFFFFFF); tp.setTextSize(u * 3.4f); tp.setTextAlign(Paint.Align.CENTER);
    c.drawText(t, r.centerX(), r.centerY() + u * 1.2f, tp); tp.setTextAlign(Paint.Align.LEFT);
  }

  // =====================================================================
  //  Input
  // =====================================================================
  @Override public boolean onTouchEvent(MotionEvent e) {
    int act0 = e.getActionMasked();
    int idx = e.getActionIndex();
    int id = e.getPointerId(idx);
    float x = e.getX(idx), y = e.getY(idx);
    synchronized (getHolder()) {
      switch (act0) {
        case MotionEvent.ACTION_DOWN:
        case MotionEvent.ACTION_POINTER_DOWN:
          ack();
          if (thrR != null && thrR.contains(x, y)) { throttlePtr = id; setThrottle(y); }
          else if (brkR != null && brkR.contains(x, y)) { brakePtr = id; setBrake(y); }
          else if (hornR != null && hornR.contains(x, y)) { hornHeld = true; hornPtr = id; }
          else if (vcdR != null && vcdR.contains(x, y)) { vcdAlarm = false; vcdT = 0; }
          else if (viewR != null && viewR.contains(x, y)) view = 1 - view;
          else if (ffR != null && ffR.contains(x, y)) timeScale = timeScale >= 8 ? 1 : timeScale * 2;
          else if (pauseR != null && pauseR.contains(x, y)) paused = !paused;
          break;
        case MotionEvent.ACTION_MOVE:
          for (int i = 0; i < e.getPointerCount(); i++) {
            int pid = e.getPointerId(i);
            if (pid == throttlePtr) setThrottle(e.getY(i));
            if (pid == brakePtr) setBrake(e.getY(i));
          }
          break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_POINTER_UP:
        case MotionEvent.ACTION_CANCEL:
          if (id == throttlePtr) throttlePtr = -1;
          if (id == brakePtr) brakePtr = -1;
          if (id == hornPtr) { hornHeld = false; hornPtr = -1; }
          if (act0 == MotionEvent.ACTION_UP || act0 == MotionEvent.ACTION_CANCEL) { throttlePtr = brakePtr = hornPtr = -1; hornHeld = false; }
          break;
      }
    }
    return true;
  }

  private void ack() { if (v > 0.5) { vcdT = 0; vcdAlarm = false; } }

  private void setThrottle(float y) {
    float u = H / 100f;
    float top = thrR.top + u * 6, bot = thrR.bottom - u * 3;
    float t = (bot - y) / (bot - top);
    notch = Math.max(0, Math.min(8, Math.round(t * 8)));
    if (notch > 0 && brakeCmd > 0.05 && !emergency) { /* driver should release brakes */ }
  }

  private void setBrake(float y) {
    float u = H / 100f;
    float top = brkR.top + u * 6, bot = brkR.bottom - u * 3;
    double t = Math.max(0, Math.min(1, (y - top) / (bot - top)));
    if (t > 0.93) { if (!emergency && v > 0.5) { emergency = true; voice.urgent("आपातकालीन ब्रेक।"); } t = 1; }
    else if (emergency && v > 0.1) t = 1; // emergency must run to a stop
    brakeCmd = Math.round(t * 20) / 20.0;
  }

  boolean finished() { return phase == DONE || phase == SPAD; }

  void pauseGame() { paused = true; }

}
