package com.playrang.rangbaat;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Phone + Protection without needing a Google login. Opens for "dial" links (tel:) from other apps,
 * which Android requires from a default phone app.
 */
public class DialerActivity extends Activity {
  private PhoneView phone;
  private ProtectView protect;
  private TextView[] nav;
  private TextView header;
  private int section;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setFitsSystemWindows(true);
    header = Ui.header(this, "Rang Baat · फ़ोन");
    col.addView(header);
    FrameLayout body = new FrameLayout(this);
    phone = new PhoneView(this);
    protect = new ProtectView(this);
    body.addView(phone);
    body.addView(protect);
    col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    nav = Ui.bottomNav(this, col, new String[]{"💬 चैट", "📞 फ़ोन", "🛡️ सुरक्षा"}, k -> {
      if (k == 0) {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
      } else show(k - 1);
    });
    setContentView(col);
    handle(getIntent());
  }

  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handle(i); }

  private void handle(Intent i) {
    int sec = i != null ? i.getIntExtra("section", 0) : 0;
    show(sec);
    Uri d = i != null ? i.getData() : null;
    if (d != null && "tel".equals(d.getScheme())) phone.setNumber(d.getSchemeSpecificPart());
  }

  private void show(int k) {
    section = k;
    phone.setVisibility(k == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
    protect.setVisibility(k == 1 ? android.view.View.VISIBLE : android.view.View.GONE);
    header.setVisibility(k == 1 ? android.view.View.GONE : android.view.View.VISIBLE);   // protection has its own app bar
    Ui.markNav(nav, k + 1);
    if (k == 0) phone.onShown(); else protect.onShown();
  }

  @Override protected void onResume() {
    super.onResume();
    if (section == 0) phone.onShown(); else protect.onShown();
  }

  @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
    super.onRequestPermissionsResult(req, p, r);
    phone.load();
    protect.onShown();
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    protect.onShown();
    phone.onShown();
  }

}
