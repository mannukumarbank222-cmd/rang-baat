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
  private boolean paused;
  private double vcdT; private boolean vcdAlarm;
  private double overT;                // seconds of overspeed
  private String msg = ""; private double msgUntil;
  private String msg2 = "";
  private boolean annApproach, annBridge, annRed, annPsr, annSoon;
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

  private static final int CROWD = 300;
  private int crowdStation = -1; private int crowdVisible = CROWD;

  // touch
  private int throttlePtr = -1, brakePtr = -1;
  private RectF thrR, brkR, hornR, vcdR, viewR, ffR, pauseR;
  private int lookPtr = -1; private float lookX, lookY;
  private boolean hornHeld; private int hornPtr = -1;

  public GameView(GameActivity a, int startIdx, Voice voice) {
    super(a);
    act = a;
    this.voice = voice;
    getHolder().addCallback(this);
    voice.setChime(sound::chime);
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
    annApproach = annBridge = annRed = annPsr = annSoon = false;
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
      if (!annSoon && toStop < 7000 && toStop > 3000) { annSoon = true; announceSoon(toStop); }
      if (!annApproach && toStop < 1300) { annApproach = true; announceArrival(); }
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
    voice.chime();
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। " + FROM_TO + " गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + ", प्लेटफॉर्म संख्या " + st.pf + " पर खड़ी है।" + (target == Route.S.length - 1 ? "" : " यहाँ इसका ठहराव " + st.haltMin() + " मिनट का है।"));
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
    voice.chime();
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। " + FROM_TO + " गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + ", प्लेटफॉर्म संख्या " + st.pf + " से चलने को तैयार है।");
    voice.say("en", "Train number " + Route.digitsEn(Route.TRAIN_NO) + ", " + Route.TRAIN_EN + ", is ready to depart from platform number " + st.pf + ".");
    if (st.punjab()) voice.say("pa", "ਯਾਤਰੀ ਕਿਰਪਾ ਕਰਕੇ ਧਿਆਨ ਦੇਣ। ਗੱਡੀ ਨੰਬਰ 1 5 9 0 9 ਅਵਧ ਅਸਾਮ ਐਕਸਪ੍ਰੈਸ ਪਲੇਟਫਾਰਮ ਨੰਬਰ " + st.pf + " ਤੋਂ ਜਾਣ ਲਈ ਤਿਆਰ ਹੈ।");
  }

  private static final String FROM_TO = "डिब्रूगढ़ से चलकर लालगढ़ जंक्शन को जाने वाली";
  private static final String FROM_TO_EN = "from Dibrugarh to Lalgarh Junction";

  private String delayHi(int late) { return late >= 5 ? " अपने निर्धारित समय से " + late + " मिनट की देरी से" : ""; }

  private String coachList() {
    StringBuilder b = new StringBuilder();
    for (String c : COACHES) {
      if (b.length() > 0) b.append(", ");
      if (c.equals("GEN")) b.append("जनरल");
      else if (c.equals("SLR")) b.append("एस एल आर");
      else {
        String[] n = {"शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ", "दस", "ग्यारह"};
        String l = c.substring(0, 1);
        String pre = l.equals("S") ? "एस" : l.equals("B") ? "बी" : "ए";
        b.append(pre).append(' ').append(n[Integer.parseInt(c.substring(1))]);
      }
    }
    return b.toString();
  }

  private void announceSoon(double toStop) {
    Route.St st = Route.S[target];
    double eta = clock + (toStop / Math.max(12, v)) / 60.0;
    int late = (int) Math.round(eta - st.arr);
    voice.chime();
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। " + FROM_TO + " गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + "," + delayHi(late) + " थोड़ी ही देर में प्लेटफॉर्म संख्या " + st.pf + " पर आने वाली है।");
    voice.say("en", "May I have your attention please. Train number " + Route.digitsEn(Route.TRAIN_NO) + ", " + FROM_TO_EN + ", " + Route.TRAIN_EN + (late >= 5 ? ", running late by " + late + " minutes," : "") + " is expected shortly on platform number " + st.pf + ".");
    if (st.punjab()) voice.say("pa", "ਯਾਤਰੀ ਕਿਰਪਾ ਕਰਕੇ ਧਿਆਨ ਦੇਣ। ਗੱਡੀ ਨੰਬਰ 1 5 9 0 9 ਅਵਧ ਅਸਾਮ ਐਕਸਪ੍ਰੈਸ ਥੋੜ੍ਹੀ ਦੇਰ ਵਿੱਚ ਪਲੇਟਫਾਰਮ ਨੰਬਰ " + st.pf + " ਉੱਤੇ ਆਉਣ ਵਾਲੀ ਹੈ।");
    if (bigStation(st)) voice.say("hi", "इस गाड़ी के डिब्बों की स्थिति इंजन की ओर से इस प्रकार है: " + coachList() + "।");
    say("📢 " + st.hi + ": गाड़ी आने की घोषणा हो रही है");
  }

  private void announceArrival() {
    Route.St st = Route.S[target];
    voice.chime();
    voice.say("hi", "यात्रीगण कृपया ध्यान दें। " + FROM_TO + " गाड़ी संख्या " + Route.digitsHi(Route.TRAIN_NO) + ", " + Route.TRAIN_HI + ", प्लेटफॉर्म संख्या " + st.pf + " पर आ रही है।");
    voice.say("en", "Train number " + Route.digitsEn(Route.TRAIN_NO) + ", " + Route.TRAIN_EN + ", is arriving on platform number " + st.pf + ".");
    if (st.punjab()) voice.say("pa", "ਗੱਡੀ ਨੰਬਰ 1 5 9 0 9 ਅਵਧ ਅਸਾਮ ਐਕਸਪ੍ਰੈਸ ਪਲੇਟਫਾਰਮ ਨੰਬਰ " + st.pf + " ਉੱਤੇ ਆ ਰਹੀ ਹੈ।");
    say("📢 " + st.hi + " — प्लेटफॉर्म " + st.pf + " पर रोकिए");
  }

  // =====================================================================
  //  Crowd (people on every platform of the station)
  // =====================================================================
  private static final int[] CLOTH = {
    0xFFD32F2F, 0xFFFFB300, 0xFF1976D2, 0xFF388E3C, 0xFFF5F5F5, 0xFF7B1FA2, 0xFFFF7043, 0xFF5D4037,
    0xFFE91E63, 0xFF00897B, 0xFFFFEB3B, 0xFF455A64, 0xFFFFFFFF, 0xFF8D6E63, 0xFFFF8F00, 0xFF283593
  };
  private static final int K_MAN = 0, K_WOMAN = 1, K_CHILD = 2, K_COOLIE = 3, K_VENDOR = 4, K_SIT = 5;
  private final float[] cz0 = new float[CROWD], cx0 = new float[CROWD], cspd = new float[CROWD];
  private final int[] ck = new int[CROWD], cc1 = new int[CROWD], cc2 = new int[CROWD], cph = new int[CROWD];
  private int ourCount;            // the first ourCount people stand on our platform
  private float zLo, zHi;          // platform extent relative to stop point

  static boolean bigStation(Route.St st) {
    if (st.haltMin() >= 5) return true;
    switch (st.code) {
      case "BJU": case "SPJ": case "MFP": case "HJP": case "SEE": case "CPR": case "SV": case "GKP": case "GD":
      case "LKO": case "BE": case "MB": case "GZB": case "DLI": case "ROK": case "JIND": case "BTI": case "BTT": case "HPU":
        return true;
      default: return false;
    }
  }

  private void ensureCrowd(int st) {
    if (crowdStation == st) return;
    crowdStation = st;
    Random r = new Random(st * 31L + 5);
    boolean big = bigStation(Route.S[st]);
    zLo = big ? -600 : -450; zHi = 40;
    ourCount = big ? (int) (CROWD * 0.55) : (int) (CROWD * 0.8);
    crowdVisible = CROWD;
    for (int i = 0; i < CROWD; i++) {
      boolean ours = i < ourCount;
      float x;
      if (ours) x = (float) (-2.6 - Math.abs(r.nextGaussian()) * (big ? 3.2 : 2.3));
      else if (big && r.nextBoolean()) x = (float) (7.3 + r.nextDouble() * 4.4);
      else if (big) x = (float) (21.3 + r.nextDouble() * 5.5);
      else x = (float) (7.3 + r.nextDouble() * 3.2);
      cx0[i] = Math.max(ours ? -11.5f : x, Math.min(x, ours ? -2.5f : 40));
      double u = r.nextDouble();
      cz0[i] = (float) (zLo + 10 + (zHi - zLo - 20) * (ours ? Math.pow(u, 0.75) : u));
      int k = r.nextInt(100);
      ck[i] = k < 40 ? K_MAN : k < 70 ? K_WOMAN : k < 80 ? K_CHILD : k < 87 ? K_COOLIE : k < 91 ? K_VENDOR : K_SIT;
      cc1[i] = ck[i] == K_COOLIE ? 0xFFC62828 : CLOTH[r.nextInt(CLOTH.length)];
      cc2[i] = ck[i] == K_WOMAN ? CLOTH[r.nextInt(CLOTH.length)] : (r.nextInt(3) == 0 ? 0xFFF5F5F5 : 0xFF37474F);
      cph[i] = r.nextInt(1000);
      cspd[i] = (ck[i] == K_SIT || r.nextInt(100) < 55) ? 0 : (float) ((r.nextBoolean() ? 1 : -1) * (0.7 + r.nextDouble() * 0.9));
    }
  }

  // =====================================================================
  //  3D renderer (software, Canvas)
  // =====================================================================
  static final String[] CAMS = {"कैब (ड्राइवर)", "इंजन के ऊपर", "ड्रोन", "बायाँ साइड", "दायाँ साइड",
      "पहिया कैमरा", "यात्री खिड़की (S3)", "जनरल डिब्बे का गेट", "गार्ड (पीछे)", "प्लेटफॉर्म कैमरा"};
  static final String[] COACHES = {"SLR", "GEN", "GEN", "S1", "S2", "S3", "S4", "S5", "S6", "S7", "S8", "S9", "S10", "S11",
      "B1", "B2", "B3", "B4", "A1", "GEN", "GEN", "SLR"};
  private static final double LOCO_LEN = 19.5, COACH_LEN = 22.3, COACH_GAP = 1.2;
  private int cam;                  // 0..9
  private double lookYaw, lookPitch;
  private double camX, camY, camZ, yaw, pitch, cyw, syw, cpt, spt;
  private int W, H; private float hcx, hcy, f;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path path = new Path();
  private final RectF rf = new RectF();
  private double bendK;
  private Canvas cv;

  private static final int I_POLY = 0, I_LINE = 1, I_SPR = 2, I_TEXT = 3;
  private static final int S_PERSON = 0, S_TREE = 1, S_LAMP = 2, S_HEAD = 3, S_WHEEL = 4, S_GLOW = 5;

  private static final class Item implements Comparable<Item> {
    int kind, n, color, sub, a, b; double depth; float sx, sy, sc, w; String str; int bg;
    final float[] pts = new float[20];
    @Override public int compareTo(Item o) { return Double.compare(o.depth, depth); }
  }
  private final ArrayList<Item> ipool = new ArrayList<>();
  private final ArrayList<Item> items = new ArrayList<>();
  private int iused;

  private Item newItem(int kind, double depth) {
    Item it;
    if (iused < ipool.size()) it = ipool.get(iused); else { it = new Item(); ipool.add(it); }
    iused++;
    it.kind = kind; it.depth = depth; it.str = null;
    items.add(it);
    return it;
  }

  private double bend(double z) { double d = z - s; return bendK * d * d; }

  private final double[] tc = new double[3];
  private void toCam(double x, double y, double z) {
    double dx = x + bend(z) - camX, dy = y - camY, dz = z - camZ; // camX is already on the curved track
    double x1 = dx * cyw - dz * syw, z1 = dx * syw + dz * cyw;
    tc[0] = x1; tc[1] = dy * cpt - z1 * spt; tc[2] = dy * spt + z1 * cpt;
  }

  private static final double NEAR = 0.25;
  private final double[] qx = new double[12], qy = new double[12], qz = new double[12];
  private final double[] ox = new double[12], oy = new double[12], oz = new double[12];

  /** polygon in world space (n<=4), clipped against the near plane and queued (sorted) or drawn now. */
  private void poly(double[] wx, double[] wy, double[] wz, int n, int color, boolean now) {
    double dep = 0; boolean any = false;
    for (int i = 0; i < n; i++) { toCam(wx[i], wy[i], wz[i]); qx[i] = tc[0]; qy[i] = tc[1]; qz[i] = tc[2]; dep += tc[2]; if (tc[2] > NEAR) any = true; }
    if (!any) return;
    int m = 0;
    for (int i = 0; i < n; i++) {
      int j = (i + 1) % n;
      boolean in1 = qz[i] > NEAR, in2 = qz[j] > NEAR;
      if (in1) { ox[m] = qx[i]; oy[m] = qy[i]; oz[m] = qz[i]; m++; }
      if (in1 != in2) {
        double t = (NEAR - qz[i]) / (qz[j] - qz[i]);
        ox[m] = qx[i] + (qx[j] - qx[i]) * t; oy[m] = qy[i] + (qy[j] - qy[i]) * t; oz[m] = NEAR; m++;
      }
    }
    if (m < 3) return;
    if (now) {
      path.reset();
      for (int i = 0; i < m; i++) { float X = (float) (hcx + f * ox[i] / oz[i]), Y = (float) (hcy - f * oy[i] / oz[i]); if (i == 0) path.moveTo(X, Y); else path.lineTo(X, Y); }
      path.close(); p.setColor(color); cv.drawPath(path, p);
      return;
    }
    Item it = newItem(I_POLY, dep / n);
    it.n = Math.min(m, 10); it.color = color;
    for (int i = 0; i < it.n; i++) { it.pts[i * 2] = (float) (hcx + f * ox[i] / oz[i]); it.pts[i * 2 + 1] = (float) (hcy - f * oy[i] / oz[i]); }
  }

  private final double[] ax = new double[4], ay = new double[4], az = new double[4];
  private void quad(double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, double x4, double y4, double z4, int color, boolean now) {
    ax[0] = x1; ay[0] = y1; az[0] = z1; ax[1] = x2; ay[1] = y2; az[1] = z2; ax[2] = x3; ay[2] = y3; az[2] = z3; ax[3] = x4; ay[3] = y4; az[3] = z4;
    poly(ax, ay, az, 4, color, now);
  }

  /** flat horizontal rectangle */
  private void flat(double x0, double x1, double y, double z0, double z1, int color, boolean now) {
    quad(x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, color, now);
  }

  private static int shade(int c, double k) {
    int r = (int) Math.min(255, ((c >> 16) & 255) * k), g = (int) Math.min(255, ((c >> 8) & 255) * k), b = (int) Math.min(255, (c & 255) * k);
    return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
  }

  private void box(double x0, double x1, double y0, double y1, double z0, double z1, int color) {
    int c = dim(color);
    double off = bend((z0 + z1) / 2);
    double cxr = camX - off;
    if (camY > y1) flat(x0, x1, y1, z0, z1, shade(c, 1.12), false);
    if (camY < y0) flat(x0, x1, y0, z0, z1, shade(c, 0.5), false);
    if (cxr < x0) quad(x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, shade(c, 0.86), false);
    if (cxr > x1) quad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, shade(c, 0.86), false);
    if (camZ < z0) quad(x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, shade(c, 0.72), false);
    if (camZ > z1) quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, shade(c, 0.72), false);
  }

  private void line3(double x1, double y1, double z1, double x2, double y2, double z2, double wm, int color, boolean now) {
    toCam(x1, y1, z1); double a0 = tc[0], a1 = tc[1], a2 = tc[2];
    toCam(x2, y2, z2); double b0 = tc[0], b1 = tc[1], b2 = tc[2];
    if (a2 <= NEAR && b2 <= NEAR) return;
    if (a2 <= NEAR) { double t = (NEAR - a2) / (b2 - a2); a0 += (b0 - a0) * t; a1 += (b1 - a1) * t; a2 = NEAR; }
    if (b2 <= NEAR) { double t = (NEAR - b2) / (a2 - b2); b0 += (a0 - b0) * t; b1 += (a1 - b1) * t; b2 = NEAR; }
    float X1 = (float) (hcx + f * a0 / a2), Y1 = (float) (hcy - f * a1 / a2), X2 = (float) (hcx + f * b0 / b2), Y2 = (float) (hcy - f * b1 / b2);
    float w = (float) Math.max(1, f * wm / ((a2 + b2) / 2));
    if (now) { p.setColor(color); p.setStrokeWidth(w); cv.drawLine(X1, Y1, X2, Y2, p); return; }
    Item it = newItem(I_LINE, (a2 + b2) / 2);
    it.pts[0] = X1; it.pts[1] = Y1; it.pts[2] = X2; it.pts[3] = Y2; it.w = w; it.color = color;
  }

  private Item sprite(int sub, double x, double y, double z, int a, int b) {
    toCam(x, y, z);
    if (tc[2] < 0.6) return null;
    float sx = (float) (hcx + f * tc[0] / tc[2]), sy = (float) (hcy - f * tc[1] / tc[2]);
    if (sx < -W * 0.3f || sx > W * 1.3f) return null;
    Item it = newItem(I_SPR, tc[2]);
    it.sub = sub; it.sx = sx; it.sy = sy; it.sc = (float) (f / tc[2]); it.a = a; it.b = b;
    return it;
  }

  private void text(double x, double y, double z, double hm, String str, int fg, int bg) {
    toCam(x, y, z);
    if (tc[2] < 1) return;
    float size = (float) (f * hm / tc[2]);
    if (size < 4) return;
    Item it = newItem(I_TEXT, tc[2] - 0.05);
    it.sx = (float) (hcx + f * tc[0] / tc[2]); it.sy = (float) (hcy - f * tc[1] / tc[2]); it.sc = size; it.str = str; it.color = fg; it.bg = bg;
  }

  private static double hash(double n) { double x = Math.sin(n * 12.9898) * 43758.5453; return x - Math.floor(x); }

  // --------------------------------------------------------------- palette
  private int skyTop, skyBot, ground, ground2; private float night;

  private void palette() {
    double h = ((clock % 1440) + 1440) % 1440 / 60.0;
    double n;
    if (h >= 6.5 && h <= 17.3) n = 0;
    else if (h > 17.3 && h < 19) n = (h - 17.3) / 1.7;
    else if (h >= 5 && h < 6.5) n = 1 - (h - 5) / 1.5;
    else n = 1;
    night = (float) n;
    boolean dusk = (h > 16.8 && h < 18.8) || (h > 5.2 && h < 6.8);
    skyTop = mix(0xFF4A90D9, 0xFF050A1A, n);
    skyBot = mix(dusk ? 0xFFFFB074 : 0xFFBFE3F7, 0xFF141A33, n);
    boolean pb = Route.S[Math.min(target, Route.S.length - 1)].punjab();
    ground = mix(pb ? 0xFF9CB34A : 0xFF6E9B3C, 0xFF0B140A, n * 0.9);
    ground2 = mix(pb ? 0xFFD4C04A : 0xFF8DB050, 0xFF0B140A, n * 0.9);
  }

  private static int mix(int a, int b, double t) {
    t = Math.max(0, Math.min(1, t));
    int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
    int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
    return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
  }

  private int dim(int c) { return mix(c, 0xFF000000, night * 0.72); }

  // --------------------------------------------------------------- cameras
  private double tailZ() { return s - LOCO_LEN - COACHES.length * (COACH_LEN + COACH_GAP); }
  private double coachFront(int i) { return s - LOCO_LEN - COACH_GAP - i * (COACH_LEN + COACH_GAP); }

  private void lookAt(double tx, double ty, double tz) {
    double dx = tx + bend(tz) - (camX + bend(camZ)), dz = tz - camZ, dy = ty - camY;
    yaw = Math.atan2(dx, dz);
    pitch = Math.atan2(dy, Math.sqrt(dx * dx + dz * dz));
  }

  private int skipUnit = -99; // train unit hidden because the camera is inside it (-1 loco)

  private void setupCamera() {
    skipUnit = -99;
    switch (cam) {
      case 0: camX = -0.6; camY = 3.5; camZ = s - 1.0; yaw = 0; pitch = -0.04; skipUnit = -1; break;
      case 1: camX = 0; camY = 6.2; camZ = s - 7; yaw = 0; pitch = -0.12; break;
      case 2: camX = -28; camY = 24; camZ = s - 70; lookAt(0, 2, s - 35); break;
      case 3: camX = -15; camY = 3.2; camZ = s - 55; lookAt(0, 2.6, s - 12); break;
      case 4: camX = 15; camY = 3.2; camZ = s - 55; lookAt(0, 2.6, s - 12); break;
      case 5: camX = -3.4; camY = 0.9; camZ = s + 1.5; lookAt(-1.4, 0.7, s - 20); break;
      case 6: { double c0 = coachFront(5); camX = -1.0; camY = 2.3; camZ = c0 - 9; yaw = -Math.PI / 2; pitch = -0.05; skipUnit = 5; break; }
      case 7: { double c0 = coachFront(1); camX = -1.9; camY = 2.3; camZ = c0 - 0.8; lookAt(-1.6, 2.6, s + 15); break; }
      case 8: camX = 0; camY = 3.0; camZ = tailZ() + 0.2; yaw = Math.PI; pitch = -0.03; skipUnit = COACHES.length - 1; break;
      default: {
        int k = Math.min(target, Route.S.length - 1);
        if (phase == HALT) k = target - 1;
        double stop = Route.S[k].km * 1000;
        camX = -6.5; camY = 2.5; camZ = stop + 25; yaw = Math.PI - 0.08; pitch = -0.02;
      }
    }
    boolean aimed = cam == 2 || cam == 3 || cam == 4 || cam == 5 || cam == 7;
    if (!aimed) yaw += Math.atan(2 * bendK * (camZ - s));
    camX += bend(camZ);
    yaw += lookYaw; pitch += lookPitch;
    pitch = Math.max(-1.3, Math.min(1.3, pitch));
    cyw = Math.cos(yaw); syw = Math.sin(yaw); cpt = Math.cos(pitch); spt = Math.sin(pitch);
  }

  // --------------------------------------------------------------- frame
  private void draw0(Canvas c) {
    cv = c;
    W = c.getWidth(); H = c.getHeight();
    hcx = W / 2f; hcy = H * 0.42f; f = W * 0.7f;
    bendK = 0.00022 * Math.sin(s / 3100.0 + seed) + 0.00012 * Math.sin(s / 1300.0);
    palette();
    setupCamera();
    drawWorld();
    drawOverlay();
    drawHud(c);
  }

  private void drawWorld() {
    // sky
    p.setShader(new LinearGradient(0, 0, 0, H, skyTop, skyBot, Shader.TileMode.CLAMP));
    cv.drawRect(0, 0, W, H, p); p.setShader(null);
    if (night > 0.6) { p.setColor(0x99FFFFFF); for (int i = 0; i < 50; i++) cv.drawCircle((float) (hash(i) * W), (float) (hash(i + 99) * H * 0.5), 1.5f, p); }
    // ground
    double R = 3000;
    flat(camX - R, camX + R, 0, camZ - R, camZ + R, ground, true);
    // far fields, slightly different colour patches
    for (int i = -6; i <= 6; i++) {
      double z0 = Math.floor(camZ / 400) * 400 + i * 400;
      if (hash(z0) < 0.5) flat(-400, -20, 0.003, z0, z0 + 260, ground2, true);
      if (hash(z0 + 7) < 0.5) flat(25, 400, 0.003, z0 + 80, z0 + 330, ground2, true);
    }
    for (Route.Bridge br : Route.BRIDGES) {
      double a = br.fromKm * 1000, b = br.toKm * 1000;
      if (b > camZ - 2500 && a < camZ + 2500) flat(-600, 600, 0.006, a, b, dim(0xFF3D7FA8), true);
    }

    // station near?
    int stK = -1; double stop = 0;
    for (int k = Math.max(0, target - 1); k <= Math.min(Route.S.length - 1, target); k++) {
      double z = Route.S[k].km * 1000;
      if (Math.abs(z - camZ) < 2600) { stK = k; stop = z; break; }
    }
    boolean big = stK >= 0 && bigStation(Route.S[stK]);

    // track beds
    double zA = camZ - 1500, zB = camZ + 1500;
    double[] tracks = big ? new double[]{0, 5, 14, 19} : new double[]{0, 5};
    for (double z = Math.floor(zA / 60) * 60; z < zB; z += 60) {
      boolean inSt = stK >= 0 && z > stop - 900 && z < stop + 300;
      for (double tx : (inSt ? tracks : new double[]{0, 5})) flat(tx - 2.1, tx + 2.1, 0.01, z, z + 60, dim(0xFF7A7068), true);
    }
    // sleepers near camera
    p.setColor(dim(0xFF4E3B2C));
    for (double z = Math.floor((camZ - 50) / 0.9) * 0.9; z < camZ + 50; z += 0.9) {
      line3(-1.35, 0.03, z, 1.35, 0.03, z, 0.22, dim(0xFF4E3B2C), true);
      line3(3.65, 0.03, z, 6.35, 0.03, z, 0.22, dim(0xFF4E3B2C), true);
    }
    // rails
    int rc = dim(0xFFC9C9C9);
    for (double tx : tracks) {
      for (int sd = -1; sd <= 1; sd += 2) {
        double x = tx + sd * 0.84;
        double zz = zA;
        while (zz < zB) {
          double step = Math.max(6, Math.abs(zz - camZ) * 0.08);
          boolean inSt = stK >= 0 && zz > stop - 900 && zz < stop + 300;
          if (tx == 0 || tx == 5 || inSt) line3(x, 0.16, zz, x, 0.16, zz + step, 0.07, rc, true);
          zz += step;
        }
      }
    }

    // ---- sorted scene ----
    // trees, houses
    for (double z = Math.floor((camZ - 1300) / 30) * 30; z < camZ + 1300; z += 30) {
      boolean near = stK >= 0 && z > stop - 1000 && z < stop + 400;
      if (!near && hash(z * 0.37 + 1) < 0.5) sprite(S_TREE, -(14 + hash(z) * 60), 0, z, (int) (hash(z + 1) * 1000), 0);
      if (hash(z + 3) < 0.45) sprite(S_TREE, (near && big ? 34 : 12) + hash(z + 9) * 70, 0, z, (int) (hash(z + 5) * 1000), 0);
      if (!near && hash(z + 7) < 0.07) {
        double hx = -(25 + hash(z + 8) * 40);
        int[] walls = {0xFFE8D7B0, 0xFFD98C5F, 0xFFBFD3E6, 0xFFE6C36A};
        box(hx - 4, hx + 4, 0, 3.2, z, z + 7, walls[(int) (hash(z + 2) * 4)]);
        box(hx - 4.4, hx + 4.4, 3.2, 3.5, z - 0.3, z + 7.3, 0xFF8C3B2A);
      }
    }
    // OHE masts and contact wire
    for (double z = Math.floor((camZ - 1000) / 60) * 60; z < camZ + 1200; z += 60) {
      line3(-3.0, 0, z, -3.0, 6.3, z, 0.25, dim(0xFF707070), false);
      line3(-3.0, 6.0, z, 6.0, 6.0, z, 0.12, dim(0xFF707070), false);
      line3(0, 5.6, z, 0, 5.6, z + 60, 0.025, 0xFF202020, false);
      line3(5, 5.6, z, 5, 5.6, z + 60, 0.025, 0xFF202020, false);
    }
    // km posts
    for (double z = Math.floor((camZ - 600) / 1000) * 1000; z < camZ + 600; z += 1000) {
      box(-2.9, -2.5, 0, 1.1, z, z + 0.1, 0xFFFAFAFA);
      text(-2.7, 0.75, z - 0.05, 0.3, String.valueOf((int) Math.round(z / 1000)), 0xFF000000, 0);
    }
    // signals
    for (int i = 0; i < sigs.size(); i++) {
      Signal g = sigs.get(i);
      if (Math.abs(g.pos - camZ) > 2500) continue;
      double z = g.pos, x = -2.9;
      line3(x, 0, z, x, 5.0, z, 0.15, dim(0xFF9E9E9E), false);
      box(x - 0.33, x + 0.33, 5.0, 6.9, z - 0.2, z + 0.1, 0xFF111111);
      int a = g.aspect;
      double[] ly = {6.65, 6.2, 5.75, 5.3};
      int[] on = {0, 0, 0, 0};
      if (a == 0) on[2] = 0xFFFF1744; else if (a == 1) on[3] = 0xFFFFEB3B; else if (a == 2) { on[0] = 0xFFFFEB3B; on[3] = 0xFFFFEB3B; } else on[1] = 0xFF00E676;
      for (int k = 0; k < 4; k++) if (on[k] != 0) sprite(S_GLOW, x, ly[k], z - 0.25, on[k], 0);
      text(x, 4.6, z - 0.25, 0.35, g.home ? "H" : g.distant ? "D" : g.starter ? "S" : "A", 0xFF000000, 0xFFF5F5F5);
    }
    // speed boards
    for (Zone zn : psr) {
      double z = zn.a - 800;
      if (Math.abs(z - camZ) > 1200) continue;
      line3(-2.8, 0, z, -2.8, 2.6, z, 0.1, dim(0xFF9E9E9E), false);
      text(-2.8, 2.9, z, 0.6, String.valueOf(zn.limit), 0xFF000000, 0xFFFFFFFF);
    }
    // bridges: steel trusses
    for (Route.Bridge br : Route.BRIDGES) {
      double a = br.fromKm * 1000, b = br.toKm * 1000;
      if (b < camZ - 1500 || a > camZ + 1500) continue;
      for (double z = a; z < b; z += 12) {
        if (Math.abs(z - camZ) > 1500) continue;
        for (int sd = -1; sd <= 1; sd += 2) {
          for (double tx : new double[]{0, 5}) {
            double x = tx + sd * 2.6;
            line3(x, 0, z, x, 6.5, z, 0.25, dim(0xFF5A6570), false);
            line3(x, 0, z, x, 6.5, z + 12, 0.18, dim(0xFF5A6570), false);
            line3(x, 6.5, z, x, 6.5, z + 12, 0.25, dim(0xFF5A6570), false);
          }
        }
        line3(-2.6, 6.5, z, 7.6, 6.5, z, 0.2, dim(0xFF5A6570), false);
      }
      text(-3.5, 3.2, a - 120, 0.9, br.hi, 0xFFFFFFFF, 0xFF1565C0);
    }
    if (stK >= 0) station(stK, stop, big);
    // oncoming goods train on the other line
    if (otFront >= 0) {
      for (int i = 0; i < 40; i++) {
        double z0 = otFront + i * 15;
        if (Math.abs(z0 - camZ) > 1800) continue;
        if (i == 0) { box(3.5, 6.5, 1.0, 4.3, z0, z0 + 19, 0xFF1E5AA8); box(3.6, 6.4, 3.5, 4.0, z0 - 0.02, z0 + 0.2, 0xFFF5E6C8); sprite(S_GLOW, 5, 4.0, z0 - 0.1, 0xFFFFF59D, 0); }
        else box(3.6, 6.4, 0.9, 3.9, z0 + 4, z0 + 18.5, (i % 3 == 0) ? 0xFF6D4C41 : 0xFF5D4037);
      }
    }
    ourTrain();

    Collections.sort(items);
    for (Item it : items) drawItem(it);
    items.clear(); iused = 0;
  }

  private void ourTrain() {
    double w = 1.55;
    if (skipUnit != -1) {
      double z0 = s - LOCO_LEN, z1 = s;
      box(-w, w, 1.15, 4.3, z0, z1, 0xFFC62828);
      box(-w - 0.01, w + 0.01, 1.9, 2.25, z0 + 0.3, z1 + 0.01, 0xFFF5E6C8);
      box(-w + 0.2, w - 0.2, 0.55, 1.15, z0 + 1, z1 - 1, 0xFF212121);
      // front face windows & lights
      box(-1.3, -0.15, 3.0, 3.8, z1 + 0.01, z1 + 0.03, 0xFF263238);
      box(0.15, 1.3, 3.0, 3.8, z1 + 0.01, z1 + 0.03, 0xFF263238);
      sprite(S_GLOW, 0, 4.1, z1 + 0.05, 0xFFFFF9C4, 1);
      sprite(S_GLOW, -1.0, 1.6, z1 + 0.05, 0xFFFFF9C4, 0); sprite(S_GLOW, 1.0, 1.6, z1 + 0.05, 0xFFFFF9C4, 0);
      text(0, 2.6, z1 + 0.06, 0.32, "22" + (300 + start), 0xFFFFFFFF, 0);
      // pantograph
      line3(0, 4.3, s - 13, 0, 5.3, s - 11.5, 0.06, 0xFF333333, false);
      line3(0, 5.3, s - 11.5, 0, 5.6, s - 12.5, 0.06, 0xFF333333, false);
      line3(-0.7, 5.6, s - 12.5, 0.7, 5.6, s - 12.5, 0.08, 0xFF333333, false);
      wheels(z0 + 3, z0 + 7.5, 3);
      wheels(z1 - 7.5, z1 - 3, 3);
    }
    for (int i = 0; i < COACHES.length; i++) {
      if (i == skipUnit) continue;
      double zf = coachFront(i), zb = zf - COACH_LEN;
      if (zf < camZ - 1500 || zb > camZ + 1500) continue;
      String code = COACHES[i];
      boolean ac = code.startsWith("A") || code.startsWith("B");
      boolean gen = code.equals("GEN") || code.equals("SLR");
      int body = ac ? 0xFF1A3A6E : (gen ? 0xFF8B2E2E : 0xFF1E4F8F);
      box(-1.6, 1.6, 1.05, 4.0, zb, zf, body);
      box(-1.4, 1.4, 4.0, 4.25, zb + 0.3, zf - 0.3, 0xFF9E9E9E);
      box(-1.3, 1.3, 0.5, 1.05, zb + 1, zf - 1, 0xFF212121);
      double dist = Math.abs((zf + zb) / 2 - camZ);
      for (int sd = -1; sd <= 1; sd += 2) {
        double x = sd * 1.601;
        boolean facing = sd < 0 ? camX - bend((zf + zb) / 2) < -1.6 : camX - bend((zf + zb) / 2) > 1.6;
        if (!facing && i != skipUnit) continue;
        if (dist < 160) {
          for (int k = 0; k < 9; k++) {
            double wz = zb + 2.4 + k * 2.05;
            quad(x, 2.35, wz, x, 3.3, wz, x, 3.3, wz + 1.3, x, 2.35, wz + 1.3, ac ? dim(0xFF90A4AE) : 0xFF151515, false);
            if (dist < 70 && (gen || hash(i * 13 + k) < 0.7)) sprite(S_HEAD, x + sd * 0.01, 2.75, wz + 0.45, CLOTH[(i + k) % CLOTH.length], gen ? 2 : 1);
          }
          quad(x, 1.3, zf - 1.7, x, 3.7, zf - 1.7, x, 3.7, zf - 0.6, x, 1.3, zf - 0.6, 0xFF0D0D0D, false);
          quad(x, 1.3, zb + 0.6, x, 3.7, zb + 0.6, x, 3.7, zb + 1.7, x, 1.3, zb + 1.7, 0xFF0D0D0D, false);
          if (gen && dist < 80) for (int k = 0; k < 3; k++) sprite(S_PERSON, x + sd * 0.15, 1.3, zf - 1.5 + k * 0.35, (i * 7 + k) % 300, 1000 + k);
          text(x + sd * 0.02, 1.6, (zf + zb) / 2, 0.5, code, 0xFFFFFFFF, 0);
        } else {
          quad(x, 2.35, zb + 2, x, 3.3, zb + 2, x, 3.3, zf - 2, x, 2.35, zf - 2, 0xFF151515, false);
        }
      }
      if (dist < 60) { wheels(zb + 2, zb + 4.5, 2); wheels(zf - 4.5, zf - 2, 2); }
    }
  }

  private void wheels(double za, double zb, int n) {
    for (int sd = -1; sd <= 1; sd += 2) {
      double x = sd * 1.45;
      double cr = camX - bend((za + zb) / 2);
      boolean facing = sd < 0 ? cr < -1.0 : cr > 1.0;
      if (!facing) continue;
      for (int k = 0; k < n; k++) {
        double z = za + (zb - za) * (n == 1 ? 0.5 : k / (double) (n - 1));
        sprite(S_WHEEL, x, 0.5, z, 0, 0);
      }
    }
  }

  // --------------------------------------------------------------- the station
  private static final String[][] URDU = {
    {"BJU", "برونی جنکشن"}, {"SPJ", "سمستی پور جنکشن"}, {"MFP", "مظفرپور جنکشن"}, {"HJP", "حاجی پور جنکشن"},
    {"SEE", "سونپور جنکشن"}, {"CPR", "چھپرہ جنکشن"}, {"SV", "سیوان جنکشن"}, {"GKP", "گورکھپور جنکشن"},
    {"BST", "بستی"}, {"GD", "گونڈا جنکشن"}, {"LKO", "لکھنؤ"}, {"BE", "بریلی"}, {"RMU", "رام پور"},
    {"MB", "مرادآباد"}, {"AMRO", "امروہہ"}, {"HPU", "ہاپوڑ"}, {"GZB", "غازی آباد"}, {"DLI", "پرانی دہلی"}
  };
  private static String urdu(String code) { for (String[] u : URDU) if (u[0].equals(code)) return u[1]; return null; }

  private void station(int k, double stop, boolean big) {
    Route.St st = Route.S[k];
    ensureCrowd(k);
    double pa = stop + zLo, pb = stop + zHi;
    int plat = dim(0xFFB9B2A6), edge = dim(0xFF8F877C), yel = dim(0xFFF2D43A);
    // platforms in 20 m slices (for correct depth order)
    double[][] plats = big ? new double[][]{{-12, -1.75}, {6.75, 12.25}, {20.75, 28}} : new double[][]{{-9, -1.75}, {6.75, 10}};
    for (double[] pl : plats) {
      for (double z = pa; z < pb; z += 20) {
        double z2 = Math.min(pb, z + 20);
        if (Math.abs(z - camZ) > 1400) continue;
        double depthTest = camY > 0.85 ? 1 : 0;
        box(pl[0], pl[1], 0, 0.85, z, z2, 0xFFB9B2A6);
        if (depthTest > 0) {
          quad(pl[1] - 0.5, 0.852, z, pl[1], 0.852, z, pl[1], 0.852, z2, pl[1] - 0.5, 0.852, z2, yel, false);
          quad(pl[0], 0.852, z, pl[0] + 0.5, 0.852, z, pl[0] + 0.5, 0.852, z2, pl[0], 0.852, z2, yel, false);
        }
      }
      // roof over the middle part, columns, lamps, benches
      double ra = stop - (big ? 470 : 330), rb = stop - 40;
      for (double z = ra; z < rb; z += 20) {
        if (Math.abs(z - camZ) > 1200) continue;
        double mid = (pl[0] + pl[1]) / 2;
        box(pl[0] + 0.6, pl[1] - 0.6, 4.5, 4.75, z, z + 20, 0xFF7B4A33);
        line3(mid, 0.85, z + 10, mid, 4.5, z + 10, 0.25, dim(0xFF5F5F5F), false);
        if ((int) ((z - ra) / 20) % 2 == 0) { box(mid - 1.6, mid - 0.4, 0.85, 1.3, z + 5, z + 7, 0xFF546E7A); }
        if (night > 0.3) sprite(S_LAMP, mid, 4.4, z + 10, 0, 0);
      }
    }
    // station building with the name in three scripts
    if (big) {
      box(-34, -14, 0, 10, stop - 380, stop - 170, 0xFFD9A066);
      box(-34.5, -13.5, 10, 10.6, stop - 382, stop - 168, 0xFFFFFFFF);
      for (double z = stop - 370; z < stop - 175; z += 14) box(-14.05, -14, 2.5, 6.5, z, z + 3, 0xFF6D4C41);
      box(-24, -14, 10.6, 14, stop - 290, stop - 260, 0xFFD9A066);
      text(-13.9, 12.6, stop - 275, 1.2, "🕒", 0xFF000000, 0);
    } else {
      box(-22, -10, 0, 5.5, stop - 250, stop - 180, 0xFFE0B07A);
      box(-22.4, -9.6, 5.5, 6.0, stop - 252, stop - 178, 0xFFFFFFFF);
    }
    // yellow name boards (Indian Railways style)
    String l1, l2 = st.en.toUpperCase(Locale.ROOT), l3;
    if (st.punjab()) { l1 = Route.punjabiName(st); l3 = st.hi; }
    else { l1 = st.hi; l3 = urdu(st.code); }
    for (double z : big ? new double[]{stop - 560, stop - 320, stop - 60} : new double[]{stop - 400, stop - 220, stop - 40}) {
      line3(-6.5, 0.85, z, -6.5, 3.0, z, 0.12, dim(0xFF555555), false);
      text(-6.5, 3.75, z, 0.55, l1, 0xFF111111, 0xFFFFD600);
      text(-6.5, 3.2, z - 0.01, 0.4, l2, 0xFF111111, 0xFFFFD600);
      if (l3 != null) text(-6.5, 4.3, z + 0.01, 0.45, l3, 0xFF111111, 0xFFFFD600);
    }
    if (big) { text(-13.9, 8.4, stop - 275, 1.6, l1, 0xFF111111, 0xFFFFFFFF); text(-13.9, 6.9, stop - 275.01, 1.0, l2, 0xFF111111, 0xFFFFFFFF); }
    // platform number boards and coach position indicators (our train's real coach order)
    text(-4, 4.2, stop - 200, 0.42, "प्लेटफॉर्म " + st.pf + " / PF " + st.pf, 0xFFFFFFFF, 0xFF0D47A1);
    for (int i = 0; i < COACHES.length; i++) {
      double zc = stop - LOCO_LEN - COACH_GAP - i * (COACH_LEN + COACH_GAP) - COACH_LEN / 2;
      if (zc < pa) break;
      text(-2.9, 3.9, zc, 0.38, COACHES[i], 0xFFFF5252, 0xFF101010);
    }
    // tea stalls, water booth
    for (double z = stop - 430; z < stop - 40; z += 130) {
      box(-9.5, -7.5, 0.85, 3.0, z, z + 3, 0xFF2E7D32);
      text(-8.5, 2.6, z - 0.02, 0.4, "चाय • नाश्ता", 0xFFFFFFFF, 0xFF1B5E20);
    }
    text(-9, 2.2, stop - 150, 0.3, "पीने का पानी", 0xFF0D47A1, 0xFFFFFFFF);
    // foot over bridge
    if (big) {
      double zf = stop - 250;
      box(-12, 28, 7.0, 9.5, zf - 2, zf + 2, 0xFF90A4AE);
      for (double x : new double[]{-10, 9.5, 24}) {
        box(x - 1.2, x + 1.2, 0.85, 7.0, zf + 2, zf + 4, 0xFF78909C);
        line3(x, 0.85, zf + 10, x, 7.0, zf + 3, 0.6, dim(0xFF78909C), false);
      }
      // another passenger train waiting at platform 3/4
      if (hash(k * 3.3) < 0.7) {
        double t0 = stop - 20;
        box(12.45, 15.55, 1.15, 4.3, t0 - 19.5, t0, 0xFF1E5AA8);
        for (int i = 0; i < 16; i++) {
          double zf2 = t0 - 20.7 - i * 23.5;
          if (zf2 < pa) break;
          box(12.4, 15.6, 1.05, 4.0, zf2 - 22.3, zf2, hash(k + i) < 0.5 ? 0xFF8B2E2E : 0xFF1E4F8F);
          if (Math.abs(zf2 - camZ) < 160) for (int w = 0; w < 9; w++) { double wz = zf2 - 22.3 + 2.4 + w * 2.05; quad(12.399, 2.35, wz, 12.399, 3.3, wz, 12.399, 3.3, wz + 1.3, 12.399, 2.35, wz + 1.3, 0xFF151515, false); }
        }
      }
    }
    // people
    for (int i = 0; i < CROWD; i++) {
      if (i < ourCount && i >= crowdVisible * ourCount / CROWD) continue;
      double z = cz0[i] + cspd[i] * simT;
      double span = zHi - zLo - 20;
      z = zLo + 10 + (((z - zLo - 10) % span) + span) % span;
      double wz = stop + z;
      if (Math.abs(wz - camZ) > 380) continue;
      sprite(S_PERSON, cx0[i], 0.85, wz, i, cspd[i] != 0 ? 1 : 0);
    }
  }

  // --------------------------------------------------------------- drawing queued items
  private void drawItem(Item it) {
    switch (it.kind) {
      case I_POLY: {
        path.reset();
        path.moveTo(it.pts[0], it.pts[1]);
        for (int i = 1; i < it.n; i++) path.lineTo(it.pts[i * 2], it.pts[i * 2 + 1]);
        path.close(); p.setColor(it.color); cv.drawPath(path, p);
        break;
      }
      case I_LINE:
        p.setColor(it.color); p.setStrokeWidth(it.w); cv.drawLine(it.pts[0], it.pts[1], it.pts[2], it.pts[3], p);
        break;
      case I_TEXT: {
        tp.setTextSize(it.sc); tp.setTextAlign(Paint.Align.CENTER);
        if (it.bg != 0) {
          float tw = tp.measureText(it.str);
          p.setColor(dim(it.bg)); rf.set(it.sx - tw / 2 - it.sc * 0.3f, it.sy - it.sc * 0.95f, it.sx + tw / 2 + it.sc * 0.3f, it.sy + it.sc * 0.3f); cv.drawRect(rf, p);
          p.setColor(0xFF111111); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, it.sc * 0.06f)); cv.drawRect(rf, p); p.setStyle(Paint.Style.FILL);
        }
        tp.setColor(it.color); cv.drawText(it.str, it.sx, it.sy, tp); tp.setTextAlign(Paint.Align.LEFT);
        break;
      }
      default: drawSprite(it);
    }
  }

  private void drawSprite(Item it) {
    float X = it.sx, Y = it.sy, sc = it.sc;
    switch (it.sub) {
      case S_TREE: {
        int v = it.a; double hgt = 6 + (v % 7);
        p.setColor(dim(0xFF5B4130)); cv.drawRect(X - sc * 0.25f, Y - sc * (float) (hgt * 0.55), X + sc * 0.25f, Y, p);
        int leaf = (v % 3 == 0) ? 0xFF2E6B2E : (v % 3 == 1 ? 0xFF3C7D33 : 0xFF4E8A2E);
        p.setColor(dim(leaf));
        float r = sc * (float) (2.2 + (v % 5) * 0.4), top = Y - sc * (float) hgt;
        cv.drawCircle(X, top + r * 0.8f, r, p);
        cv.drawCircle(X - r * 0.6f, top + r * 1.3f, r * 0.8f, p);
        cv.drawCircle(X + r * 0.6f, top + r * 1.3f, r * 0.8f, p);
        break;
      }
      case S_GLOW: {
        float r = Math.max(2, sc * (it.b == 1 ? 0.22f : 0.17f));
        p.setColor((it.a & 0x00FFFFFF) | 0x55000000); cv.drawCircle(X, Y, r * (2.2f + night * 3f), p);
        p.setColor(it.a); cv.drawCircle(X, Y, r, p);
        break;
      }
      case S_LAMP: {
        p.setColor(0x66FFF3C4); cv.drawCircle(X, Y, sc * 1.2f, p);
        p.setColor(0xFFFFF8E1); cv.drawRect(X - sc * 0.5f, Y - sc * 0.06f, X + sc * 0.5f, Y + sc * 0.06f, p);
        break;
      }
      case S_HEAD: {
        p.setColor(dim(it.a)); cv.drawRect(X - sc * 0.25f, Y + sc * 0.12f, X + sc * 0.25f, Y + sc * 0.45f, p);
        p.setColor(dim(0xFF8D5524)); cv.drawCircle(X, Y, sc * 0.13f, p);
        p.setColor(0xFF1B1B1B); cv.drawCircle(X, Y - sc * 0.05f, sc * 0.12f, p);
        if (it.b == 2) { p.setColor(dim(0xFF8D5524)); cv.drawCircle(X + sc * 0.38f, Y + sc * 0.03f, sc * 0.12f, p); p.setColor(0xFF1B1B1B); cv.drawCircle(X + sc * 0.38f, Y - sc * 0.03f, sc * 0.11f, p); }
        break;
      }
      case S_WHEEL: {
        float r = sc * 0.5f;
        p.setColor(0xFF303030); cv.drawCircle(X, Y, r, p);
        p.setColor(0xFF8A8A8A); p.setStrokeWidth(Math.max(1, sc * 0.05f));
        double ang = s / 0.5;
        for (int k = 0; k < 3; k++) { double a = ang + k * Math.PI / 3; cv.drawLine(X - (float) Math.cos(a) * r * 0.85f, Y - (float) Math.sin(a) * r * 0.85f, X + (float) Math.cos(a) * r * 0.85f, Y + (float) Math.sin(a) * r * 0.85f, p); }
        break;
      }
      case S_PERSON: drawPerson(it); break;
    }
  }

  private void drawPerson(Item it) {
    int i = it.a % CROWD;
    float X = it.sx, feet = it.sy, sc = it.sc;
    if (sc < 1.2f) return;
    int kind = it.b >= 1000 ? K_MAN : ck[i];
    boolean walking = it.b == 1;
    double hgt = kind == K_CHILD ? 1.05 : kind == K_SIT ? 1.15 : 1.55 + (cph[i] % 25) / 100.0;
    float top = feet - sc * (float) hgt;
    float w = sc * (kind == K_CHILD ? 0.18f : 0.24f);
    int c1 = dim(cc1[i]), c2 = dim(cc2[i]);
    float legTop = feet - sc * (float) (hgt * 0.47);
    if (kind == K_WOMAN) {
      p.setColor(c2); path.reset(); path.moveTo(X - w, legTop - sc * 0.3f); path.lineTo(X + w, legTop - sc * 0.3f); path.lineTo(X + w * 1.3f, feet); path.lineTo(X - w * 1.3f, feet); path.close(); cv.drawPath(path, p);
    } else if (kind != K_SIT) {
      float sw = walking ? (float) Math.sin(simT * 7 + cph[i]) * sc * 0.18f : 0;
      p.setColor(c2); p.setStrokeWidth(w * 0.8f);
      cv.drawLine(X - w * 0.45f, legTop, X - w * 0.45f + sw, feet, p);
      cv.drawLine(X + w * 0.45f, legTop, X + w * 0.45f - sw, feet, p);
    } else {
      p.setColor(dim(0xFF546E7A)); cv.drawRect(X - w * 2, feet - sc * 0.5f, X + w * 2, feet - sc * 0.4f, p);
      legTop = feet - sc * 0.45f;
    }
    p.setColor(c1); cv.drawRect(X - w, top + sc * 0.24f, X + w, legTop, p);
    if (walking) { float aw = (float) Math.sin(simT * 7 + cph[i]) * sc * 0.15f; p.setStrokeWidth(w * 0.5f); cv.drawLine(X - w, top + sc * 0.3f, X - w - aw * 0.5f, legTop, p); }
    p.setColor(dim(0xFF8D5524)); cv.drawCircle(X, top + sc * 0.12f, sc * 0.12f, p);
    p.setColor(dim(kind == K_WOMAN ? cc2[i] : 0xFF1B1B1B)); cv.drawCircle(X, top + sc * 0.07f, sc * 0.115f, p);
    if (kind == K_COOLIE) { p.setColor(dim(0xFF5D4037)); cv.drawRect(X - w * 1.3f, top - sc * 0.3f, X + w * 1.3f, top, p); p.setColor(0xFFFFD54F); cv.drawRect(X - w * 0.6f, top + sc * 0.6f, X - w * 0.1f, top + sc * 0.7f, p); }
    if (kind == K_VENDOR) { p.setColor(dim(0xFFBCAAA4)); cv.drawRect(X - w * 2.2f, top + sc * 0.55f, X + w * 2.2f, top + sc * 0.65f, p); p.setColor(dim(0xFFF5F5F5)); for (int k = -1; k <= 1; k++) cv.drawRect(X + k * w * 0.9f - sc * 0.05f, top + sc * 0.45f, X + k * w * 0.9f + sc * 0.05f, top + sc * 0.55f, p); }
    if (cph[i] % 11 == 0 && kind != K_COOLIE) { p.setColor(dim(0xFF6D4C41)); cv.drawRect(X + w, feet - sc * 0.45f, X + w * 2.6f, feet - sc * 0.05f, p); }
    if (phase == HALT && cph[i] % 13 == 0) { p.setColor(c1); p.setStrokeWidth(sc * 0.07f); cv.drawLine(X + w, top + sc * 0.35f, X + w * 2.2f, top - sc * 0.15f + (float) Math.sin(simT * 6 + i) * sc * 0.15f, p); }
  }

  // --------------------------------------------------------------- overlays per camera
  private void drawOverlay() {
    float u = H / 100f;
    if (cam == 0) {
      p.setColor(0xFF2B2B2E);
      cv.drawRect(0, 0, W, H * 0.06f, p);
      cv.drawRect(W * 0.49f, 0, W * 0.51f, H * 0.66f, p);
      cv.drawRect(0, 0, W * 0.02f, H, p); cv.drawRect(W * 0.98f, 0, W, H, p);
      if (night > 0.3) {
        p.setShader(new LinearGradient(0, H * 0.75f, 0, hcy, 0x00FFF6C8, (int) (0x50 * night) << 24 | 0xFFF6C8, Shader.TileMode.CLAMP));
        path.reset(); path.moveTo(W * 0.2f, H); path.lineTo(hcx - W * 0.03f, hcy + 4); path.lineTo(hcx + W * 0.03f, hcy + 4); path.lineTo(W * 0.8f, H); path.close();
        cv.drawPath(path, p); p.setShader(null);
      }
    } else if (cam == 6) {
      p.setColor(0xFF2D3E50);
      cv.drawRect(0, 0, W, H * 0.12f, p); cv.drawRect(0, H * 0.62f, W, H, p);
      cv.drawRect(0, 0, W * 0.12f, H, p); cv.drawRect(W * 0.88f, 0, W, H, p);
      p.setColor(0xFF9E9E9E); p.setStrokeWidth(u * 0.8f);
      for (int k = 1; k <= 4; k++) { float y = H * 0.12f + (H * 0.5f) * k / 5f; cv.drawLine(W * 0.12f, y, W * 0.88f, y, p); }
    } else if (cam == 7) {
      p.setColor(0xFF4E2A2A);
      cv.drawRect(0, 0, W * 0.22f, H, p); cv.drawRect(0, 0, W, H * 0.08f, p);
      p.setColor(0xFFBDBDBD); p.setStrokeWidth(u * 1.2f);
      cv.drawLine(W * 0.24f, H * 0.12f, W * 0.24f, H * 0.7f, p);
    }
    // camera name
    tp.setTextSize(u * 3.2f); tp.setColor(0xFFFFFFFF);
    String nm = "📷 " + (cam + 1) + "/10  " + CAMS[cam] + "   (ungli se ghumaiye)";
    float tw = tp.measureText(nm);
    p.setColor(0x99000000); rf.set(W - tw - u * 4, u * 12.5f, W - u * 1, u * 17.5f); cv.drawRoundRect(rf, u, u, p);
    cv.drawText(nm, W - tw - u * 2.5f, u * 16.2f, tp);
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
    c.drawText("x" + timeScale, W - u * 14, u * 9.4f, tp);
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
    if (cam == 0) { p.setColor(0xFF263238); c.drawRect(0, dy, W, H, p); p.setColor(0xFF37474F); c.drawRect(0, dy, W, dy + u * 1.2f, p); }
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
    button(c, viewR, "📷 कैमरा " + (cam + 1), 0xFF455A64);
    button(c, ffR, "⏩ x" + timeScale, 0xFF455A64);

    // brake pipe pressure gauge text
    tp.setColor(0xFFB0BEC5); tp.setTextSize(u * 2.6f);
    c.drawText(String.format(Locale.US, "BP %.1f kg/cm²", 5.0 - brakeAct * 1.5 - (emergency ? 3.5 : 0)), W * 0.13f, H * 0.75f, tp);
    if (kavachBrake || kavachWarnT > simT) { tp.setColor(0xFFFF5252); c.drawText("कवच सक्रिय", W * 0.65f, H * 0.75f, tp); }

    // messages
    if (simT < msgUntil || phase == DONE || phase == SPAD) {
      tp.setTextSize(u * 4.4f);
      float tw = tp.measureText(msg);
      float cx = hcx;
      p.setColor(0xCC000000); rf.set(cx - tw / 2 - u * 2, H * 0.47f, cx + tw / 2 + u * 2, H * 0.47f + u * 7.5f); c.drawRoundRect(rf, u, u, p);
      tp.setColor(phase == SPAD ? 0xFFFF5252 : 0xFFFFFFFF); tp.setTextAlign(Paint.Align.CENTER);
      c.drawText(msg, cx, H * 0.47f + u * 5.3f, tp); tp.setTextAlign(Paint.Align.LEFT);
    }
    if (phase == DONE || phase == SPAD || paused) {
      tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(u * 3.6f); tp.setColor(0xFFFFFFFF);
      float cx = hcx;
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
          else if (viewR != null && viewR.contains(x, y)) { cam = (cam + 1) % 10; lookYaw = 0; lookPitch = 0; }
          else if (ffR != null && ffR.contains(x, y)) timeScale = timeScale >= 8 ? 1 : timeScale * 2;
          else if (pauseR != null && pauseR.contains(x, y)) paused = !paused;
          else { lookPtr = id; lookX = x; lookY = y; }
          break;
        case MotionEvent.ACTION_MOVE:
          for (int i = 0; i < e.getPointerCount(); i++) {
            int pid = e.getPointerId(i);
            if (pid == throttlePtr) setThrottle(e.getY(i));
            if (pid == brakePtr) setBrake(e.getY(i));
            if (pid == lookPtr) {
              float nx = e.getX(i), ny = e.getY(i);
              lookYaw += (nx - lookX) / W * 2.6; lookPitch -= (ny - lookY) / H * 1.6;
              if (lookYaw > Math.PI) lookYaw -= 2 * Math.PI; if (lookYaw < -Math.PI) lookYaw += 2 * Math.PI;
              lookPitch = Math.max(-1.0, Math.min(1.0, lookPitch));
              lookX = nx; lookY = ny;
            }
          }
          break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_POINTER_UP:
        case MotionEvent.ACTION_CANCEL:
          if (id == throttlePtr) throttlePtr = -1;
          if (id == brakePtr) brakePtr = -1;
          if (id == hornPtr) { hornHeld = false; hornPtr = -1; }
          if (id == lookPtr) lookPtr = -1;
          if (act0 == MotionEvent.ACTION_UP || act0 == MotionEvent.ACTION_CANCEL) { throttlePtr = brakePtr = hornPtr = lookPtr = -1; hornHeld = false; }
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
