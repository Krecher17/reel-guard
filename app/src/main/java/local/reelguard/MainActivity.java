package local.reelguard;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(5, 5, 5);
    private static final int INK = Color.rgb(232, 234, 237);
    private static final int MUTED = Color.rgb(170, 174, 181);
    private static final int GOLD = Color.rgb(218, 181, 94);
    private TextView status;
    private Button setup;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("guard", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().setDecorFitsSystemWindows(false);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(26), dp(38), dp(26), dp(30));
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            page.setPadding(dp(26) + safe.left, dp(24) + safe.top, dp(26) + safe.right, dp(24) + safe.bottom);
            return insets;
        });
        scroll.addView(page);
        TextView eyebrow = label("A LITTLE LESS SCROLLING", 11, GOLD);
        eyebrow.setLetterSpacing(.16f);
        page.addView(eyebrow);
        TextView title = label("Reel Guard", 36, INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        add(page, title, 14);
        add(page, label("Keep the conversations.\nSkip the Reels tab.", 19, MUTED), 10);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(shape(Color.rgb(22, 22, 23), 20));
        add(page, card, 30);
        status = label("Checking accessibility…", 17, GOLD);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(status);
        Switch toggle = new Switch(this);
        toggle.setText("Block the Reels feed");
        toggle.setTextColor(INK);
        toggle.setTextSize(16);
        toggle.setThumbTintList(new ColorStateList(new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}}, new int[] {GOLD, MUTED}));
        toggle.setTrackTintList(new ColorStateList(new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}}, new int[] {0xff705c2f, 0xff45464a}));
        toggle.setPadding(0, dp(20), 0, dp(12));
        toggle.setChecked(prefs.getBoolean("enabled", true));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("enabled", checked).apply();
            updateStatus();
        });
        card.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        add(card, label("Blocks the bottom tab and returns swipes to your previous tab. Reels shared in messages stay available.", 14, MUTED), 6);

        setup = button("Enable accessibility", GOLD, BG);
        setup.setOnClickListener(v -> {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        add(page, setup, 24);
        Button instagram = button("Open Instagram", Color.rgb(39, 40, 43), INK);
        instagram.setOnClickListener(v -> {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.instagram.android");
            if (launch != null) startActivity(launch);
            else Toast.makeText(this, "Instagram is not installed", Toast.LENGTH_SHORT).show();
        });
        add(page, instagram, 10);
        add(page, label("YOUR PHONE, YOUR CONTROL", 11, GOLD), 30);
        add(page, label("Android will ask for accessibility access to locate and cover the tab. Reel Guard does not save messages, take screenshots, or send data anywhere. It has no internet permission.", 14, MUTED), 12);
        add(page, label("Turn the switch off to pause. To remove access, disable Reel Guard in Accessibility settings. Instagram updates may change how the tab is identified.", 13, MUTED), 16);
        setContentView(scroll);
    }

    @Override protected void onResume() { super.onResume(); updateStatus(); }

    private void updateStatus() {
        if (status == null) return;
        AccessibilityManager manager = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        boolean connected = false;
        ComponentName ours = new ComponentName(this, TabGuardService.class);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            ComponentName component = ComponentName.unflattenFromString(info.getId());
            if (ours.equals(component)) { connected = true; break; }
        }
        boolean enabled = prefs.getBoolean("enabled", true);
        status.setText(!connected ? "One step to get started" : enabled ? "Ready · Reels feed blocked" : "Paused · Instagram unchanged");
        setup.setText(connected ? "Accessibility settings" : "Enable accessibility");
    }

    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text); v.setTextSize(size); v.setTextColor(color);
        v.setFontFeatureSettings("kern");
        v.setLineSpacing(dp(3), 1f);
        return v;
    }
    private Button button(String text, int background, int foreground) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextSize(16);
        b.setTextColor(foreground); b.setBackground(shape(background, 14));
        b.setMinHeight(dp(54));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); d.setStroke(dp(1), color == GOLD ? GOLD : 0xff424347); return d;
    }
    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(top); parent.addView(child, p);
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
