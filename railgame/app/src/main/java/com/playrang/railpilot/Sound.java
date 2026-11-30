package com.playrang.railpilot;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** Small procedural sound engine: loco hum, wheel clatter, horn, beeps, guard whistle. No sound files needed. */
final class Sound implements Runnable {
  private static final int RATE = 22050;
  private volatile boolean running;
  private Thread thread;
  private AudioTrack track;

  volatile float speed;      // m/s
  volatile float notch;      // 0..8
  volatile boolean horn;
  volatile boolean beep;     // VCD / warning buzzer
  volatile float brakeHiss;  // 0..1
  private volatile int whistleSamples;
  private volatile int clackSamples;

  private double ph1, ph2, ph3, phB, phW, lp, lp2, clackPos;
  private final java.util.Random rnd = new java.util.Random(7);

  void start() {
    if (running) return;
    int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
    track = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096), AudioTrack.MODE_STREAM);
    running = true;
    track.play();
    thread = new Thread(this, "sound");
    thread.start();
  }

  void stop() {
    running = false;
    try { if (thread != null) thread.join(300); } catch (InterruptedException ignored) { }
    try { if (track != null) { track.stop(); track.release(); } } catch (Exception ignored) { }
    track = null;
  }

  void whistle() { whistleSamples = (int) (RATE * 1.4); }

  private volatile int chimeT = -1;
  /** the "ting-tong-ting" before a station announcement */
  void chime() { chimeT = 0; }
  private double chimeSample() {
    if (chimeT < 0) return 0;
    int t = chimeT++;
    double[] notes = {783.99, 659.25, 523.25, 659.25};
    int len = (int) (RATE * 0.42);
    int idx = t / len;
    if (idx >= notes.length + 2) { chimeT = -1; return 0; }
    double out = 0;
    for (int k = 0; k <= Math.min(idx, notes.length - 1); k++) {
      int tt = t - k * len;
      if (tt < 0) continue;
      double env = Math.exp(-tt / (RATE * 0.55));
      double ph = 2 * Math.PI * notes[k] * tt / RATE;
      out += (Math.sin(ph) + 0.35 * Math.sin(2 * ph) + 0.12 * Math.sin(3 * ph)) * env;
    }
    return out * 0.16;
  }

  @Override public void run() {
    short[] buf = new short[512];
    while (running) {
      float v = speed, n = notch;
      for (int i = 0; i < buf.length; i++) {
        double s = 0;
        // traction motor / blower hum
        double hz = 38 + v * 2.2 + n * 6;
        ph1 += hz / RATE; if (ph1 > 1) ph1 -= 1;
        double hum = Math.sin(2 * Math.PI * ph1) * 0.5 + Math.sin(4 * Math.PI * ph1) * 0.25;
        double noise = rnd.nextDouble() * 2 - 1;
        lp += 0.02 * (noise - lp);
        s += hum * (0.05 + n * 0.012) + lp * (0.15 + v * 0.012);
        // wheel clatter on rail joints every 13 m, two bogies
        if (v > 0.5) {
          clackPos += v / RATE;
          if (clackPos > 13) { clackPos -= 13; clackSamples = 1; }
        }
        if (clackSamples > 0) {
          int c = clackSamples++;
          double env = Math.exp(-c / 180.0);
          if (c == (int) (RATE * 0.12)) env += 1;
          if (c > RATE * 0.12) env = Math.exp(-(c - RATE * 0.12) / 180.0);
          s += (rnd.nextDouble() * 2 - 1) * env * Math.min(0.5, 0.1 + v * 0.015);
          if (c > RATE * 0.25) clackSamples = 0;
        }
        // brake hiss
        if (brakeHiss > 0.01) { lp2 += 0.5 * (noise - lp2); s += (noise - lp2) * 0.12 * brakeHiss; }
        // horn: two-tone like an Indian electric loco
        if (horn) {
          ph2 += 311.0 / RATE; if (ph2 > 1) ph2 -= 1;
          ph3 += 370.0 / RATE; if (ph3 > 1) ph3 -= 1;
          double a = (ph2 * 2 - 1) * 0.5 + Math.sin(2 * Math.PI * ph2) * 0.5;
          double b = (ph3 * 2 - 1) * 0.5 + Math.sin(2 * Math.PI * ph3) * 0.5;
          s += (a + b) * 0.22;
        }
        // buzzer
        if (beep) {
          phB += 880.0 / RATE; if (phB > 1) phB -= 1;
          s += (phB < 0.5 ? 0.12 : -0.12) * ((System.nanoTime() / 150_000_000L) % 2 == 0 ? 1 : 0);
        }
        // guard's whistle
        if (whistleSamples > 0) {
          whistleSamples--;
          phW += (2600 + 120 * Math.sin(whistleSamples / 300.0)) / RATE; if (phW > 1) phW -= 1;
          s += Math.sin(2 * Math.PI * phW) * 0.18 * Math.min(1, whistleSamples / 2000.0);
        }
        s += chimeSample();
        if (s > 1) s = 1; else if (s < -1) s = -1;
        buf[i] = (short) (s * 20000);
      }
      AudioTrack t = track;
      if (t == null) break;
      t.write(buf, 0, buf.length);
    }
  }
}
