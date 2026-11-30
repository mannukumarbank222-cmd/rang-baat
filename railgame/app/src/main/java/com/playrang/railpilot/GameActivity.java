package com.playrang.railpilot;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

public class GameActivity extends Activity {
  private GameView game;
  private Voice voice;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
    int start = getIntent().getIntExtra("start", 0);
    voice = new Voice(this);
    game = new GameView(this, start, voice);
    setContentView(game);
    hideBars();
  }

  private void hideBars() {
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
  }

  @Override public void onWindowFocusChanged(boolean has) { super.onWindowFocusChanged(has); if (has) hideBars(); }

  private long backAt;
  @Override public void onBackPressed() {
    if (game.finished() || System.currentTimeMillis() - backAt < 2500) { finish(); return; }
    backAt = System.currentTimeMillis();
    game.pauseGame();
    Toast.makeText(this, "गेम रुका। बाहर जाने के लिए फिर से बैक दबाएँ", Toast.LENGTH_SHORT).show();
  }

  @Override protected void onPause() { game.pauseGame(); super.onPause(); }

  @Override protected void onDestroy() { voice.shutdown(); super.onDestroy(); }
}
