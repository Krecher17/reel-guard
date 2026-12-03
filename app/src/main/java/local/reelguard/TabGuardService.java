package local.reelguard;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.util.List;
import java.io.FileDescriptor;
import java.io.PrintWriter;

/** Blocks the main navigation Reels feed; leaves message-opened modal players alone. */
public final class TabGuardService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String INSTAGRAM = "com.instagram.android";
    private static final String TAB_ID = INSTAGRAM + ":id/clips_tab";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::updateOverlay;
    private final Runnable settledRefresh = this::updateOverlay;
    private SharedPreferences prefs;
    private WindowManager windows;
    private View cover;
    private final Rect lastBounds = new Rect();
    private String lastSafeTab = INSTAGRAM + ":id/feed_tab";
    private long lastRedirect;
    private int redirectAttempts;
    private long reelsCandidateSince;
    private int blockedEntries;
    private long navigationGraceUntil;

    @Override protected void onServiceConnected() {
        prefs = getSharedPreferences("guard", MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        updateOverlay();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (prefs == null) return;
        CharSequence pkg = event.getPackageName();
        if (INSTAGRAM.contentEquals(pkg == null ? "" : pkg)) {
            if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                AccessibilityNodeInfo clicked = event.getSource();
                for (int depth = 0; clicked != null && depth < 6; depth++) {
                    String id = clicked.getViewIdResourceName();
                    if (isSafeTab(id)) {
                        lastSafeTab = id;
                        navigationGraceUntil = android.os.SystemClock.uptimeMillis() + 1000;
                        resetCandidate();
                        clicked.recycle(); clicked = null; break;
                    }
                    AccessibilityNodeInfo parent = clicked.getParent();
                    clicked.recycle(); clicked = parent;
                }
                if (clicked != null) clicked.recycle();
            }
            // Coalesce Instagram's frequent updates; no persistent polling or wakelock.
            if (!handler.hasCallbacks(refresh)) handler.postDelayed(refresh, 35);
            // Selection can change only after the swipe animation completes.
            if (!handler.hasCallbacks(settledRefresh)) handler.postDelayed(settledRefresh, 300);
        } else if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            handler.removeCallbacks(refresh);
            updateOverlay();
        }
    }

    private void updateOverlay() {
        if (prefs == null || !prefs.getBoolean("enabled", true)) {
            resetCandidate(); removeCover(); return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        // A touched accessibility overlay can become the active window even though
        // the underlying application retains input focus. Do not remove the cover
        // mid-gesture just because our own overlay is the active accessibility root.
        if (root != null && getPackageName().contentEquals(
                root.getPackageName() == null ? "" : root.getPackageName())) {
            List<AccessibilityWindowInfo> visibleWindows = getWindows();
            for (AccessibilityWindowInfo window : visibleWindows) {
                if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && window.isFocused()) {
                    AccessibilityNodeInfo focusedRoot = window.getRoot();
                    if (focusedRoot != null) { root.recycle(); root = focusedRoot; }
                }
                window.recycle();
            }
        }
        if (root == null || !INSTAGRAM.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())) {
            if (root != null) root.recycle();
            resetCandidate(); removeCover(); return;
        }
        List<AccessibilityNodeInfo> tabs = root.findAccessibilityNodeInfosByViewId(TAB_ID);
        Rect bounds = null;
        boolean reelsSelected = false;
        for (AccessibilityNodeInfo tab : tabs) {
            Rect candidate = new Rect();
            tab.getBoundsInScreen(candidate);
            if (tab.isVisibleToUser() && !candidate.isEmpty()) {
                bounds = candidate;
                reelsSelected |= tab.isSelected();
            }
            tab.recycle();
        }
        if (bounds != null) {
            if (reelsSelected) {
                long now = android.os.SystemClock.uptimeMillis();
                if (reelsCandidateSince == 0) reelsCandidateSince = now;
                // Switching Home -> Messages animates through the Reels page.
                // Only act once selection has remained there beyond the animation.
                long remaining = Math.max(450 - (now - reelsCandidateSince), navigationGraceUntil - now);
                if (remaining > 0) {
                    handler.removeCallbacks(refresh);
                    handler.postDelayed(refresh, remaining + 20);
                } else if (now - lastRedirect > 450 && redirectAttempts < 3) {
                    lastRedirect = now;
                    boolean gesture = redirectAttempts > 0;
                    if (redirectAttempts == 0) blockedEntries++;
                    redirectAttempts++;
                    if (!clickVisibleTab(root, lastSafeTab, gesture)) {
                        clickVisibleTab(root, INSTAGRAM + ":id/feed_tab", gesture);
                    }
                    handler.removeCallbacks(refresh);
                    handler.postDelayed(refresh, 500);
                }
            } else {
                redirectAttempts = 0;
                reelsCandidateSince = 0;
                rememberSafeTab(root);
            }
        }
        root.recycle();
        if (bounds == null) { resetCandidate(); removeCover(); return; }
        if (bounds.equals(lastBounds) && cover != null) return;
        showCover(bounds);
    }

    private void showCover(Rect bounds) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            bounds.width(), bounds.height(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = bounds.left; p.y = bounds.top;
        p.setFitInsetsTypes(0);
        p.setTitle("Reel Guard · Reels tab blocked");
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try {
            if (cover == null) {
                cover = new TabCover();
                windows.addView(cover, p);
            } else windows.updateViewLayout(cover, p);
            lastBounds.set(bounds);
        } catch (RuntimeException e) { removeCover(); }
    }

    private void resetCandidate() {
        reelsCandidateSince = 0;
        redirectAttempts = 0;
    }

    private boolean isSafeTab(String id) {
        if (id == null) return false;
        return id.equals(INSTAGRAM + ":id/feed_tab") || id.equals(INSTAGRAM + ":id/direct_tab")
            || id.equals(INSTAGRAM + ":id/search_tab") || id.equals(INSTAGRAM + ":id/profile_tab");
    }

    private void rememberSafeTab(AccessibilityNodeInfo root) {
        for (String name : new String[] { "feed_tab", "direct_tab", "search_tab", "profile_tab" }) {
            String id = INSTAGRAM + ":id/" + name;
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            for (AccessibilityNodeInfo node : nodes) {
                if (node.isVisibleToUser() && node.isSelected()) lastSafeTab = id;
                node.recycle();
            }
        }
    }

    private boolean clickVisibleTab(AccessibilityNodeInfo root, String id, boolean useGesture) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
        boolean clicked = false;
        for (AccessibilityNodeInfo node : nodes) {
            if (!clicked && node.isVisibleToUser()) {
                if (!useGesture) clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (useGesture || !clicked) {
                    Rect target = new Rect(); node.getBoundsInScreen(target);
                    if (!target.isEmpty()) {
                        Path path = new Path(); path.moveTo(target.exactCenterX(), target.exactCenterY());
                        GestureDescription gesture = new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(path, 0, 70)).build();
                        clicked = dispatchGesture(gesture, null, null);
                    }
                }
            }
            node.recycle();
        }
        return clicked;
    }

    private void removeCover() {
        if (cover != null && windows != null) {
            try { windows.removeViewImmediate(cover); } catch (RuntimeException ignored) { }
        }
        cover = null; lastBounds.setEmpty();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if ("enabled".equals(key)) { handler.removeCallbacks(refresh); updateOverlay(); }
    }
    @Override public void onInterrupt() { removeCover(); }
    @Override protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        writer.println("enabled=" + (prefs != null && prefs.getBoolean("enabled", true)));
        writer.println("coverVisible=" + (cover != null));
        writer.println("lastSafeTab=" + lastSafeTab);
        writer.println("redirectAttempts=" + redirectAttempts);
        writer.println("blockedEntries=" + blockedEntries);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { writer.println("root=none"); return; }
        if (INSTAGRAM.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())) {
            for (String name : new String[] {"feed_tab", "clips_tab", "direct_tab", "search_tab", "profile_tab"}) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(INSTAGRAM + ":id/" + name);
                for (AccessibilityNodeInfo node : nodes) {
                    writer.println(name + " visible=" + node.isVisibleToUser() + " selected=" + node.isSelected());
                    node.recycle();
                }
            }
        } else writer.println("root=other-app");
        root.recycle();
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config); removeCover(); handler.postDelayed(refresh, 120);
    }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        removeCover(); super.onDestroy();
    }

    private final class TabCover extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        TabCover() {
            super(TabGuardService.this);
            setClickable(true); setFocusable(true);
            setContentDescription("Reels tab blocked by Reel Guard");
            setOnClickListener(v -> Toast.makeText(TabGuardService.this,
                "Reels tab blocked. Shared Reels still work in messages.", Toast.LENGTH_SHORT).show());
        }
        @Override protected void onDraw(Canvas canvas) {
            boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
            canvas.drawColor(Color.BLACK);
            float scale = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f - 4 * scale;
            paint.setColor(0xffd8dadd);
            canvas.drawRoundRect(cx - 6 * scale, cy - 7 * scale, cx - 2 * scale, cy + 7 * scale, scale, scale, paint);
            canvas.drawRoundRect(cx + 2 * scale, cy - 7 * scale, cx + 6 * scale, cy + 7 * scale, scale, scale, paint);
            paint.setColor(0xffdab55e);
            paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(9 * scale);
            canvas.drawText("Blocked", cx, cy + 20 * scale, paint);
        }
    }
}
