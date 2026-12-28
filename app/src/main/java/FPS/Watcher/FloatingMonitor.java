package FPS.Watcher;

import static android.view.WindowManager.LayoutParams.*;

import static FPS.Watcher.OverlayPosition.clamp;

import android.animation.ValueAnimator;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** One non-focusable window, with a persistent badge anchor independent of the expanded panel. */
final class FloatingMonitor {
    private final FPSWatchService service;
    private final SharedPreferences prefs;
    private final Ui ui;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final FrameLayout root;
    private final TextView badge, title, mode, record, value;
    private final ImageView icon;
    private final LineChartView chart;
    private final LinearLayout panel;
    private final Rect safe = new Rect();
    private final int slop;
    private ValueAnimator animator;
    private boolean expanded, moved, attached;
    private float downX, downY;
    private final OverlayPosition position;
    private int startX, startY, badgeW, badgeH;
    private final Runnable hideIcon;

    FloatingMonitor(FPSWatchService s, SharedPreferences p) {
        service = s;
        prefs = p;
        Display display =
                s.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Context c =
                s.createDisplayContext(display).createWindowContext(TYPE_APPLICATION_OVERLAY, null);
        wm = c.getSystemService(WindowManager.class);
        ui = new Ui(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        lp =
                new WindowManager.LayoutParams(
                        WRAP_CONTENT,
                        WRAP_CONTENT,
                        TYPE_APPLICATION_OVERLAY,
                        FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_WATCH_OUTSIDE_TOUCH,
                        PixelFormat.TRANSLUCENT);
        lp.setTitle("FPS Monitor");
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        root =
                new FrameLayout(c) {
                    @Override
                    public boolean dispatchTouchEvent(MotionEvent e) {
                        if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE && expanded) {
                            expand(false);
                            return false;
                        }
                        return super.dispatchTouchEvent(e);
                    }
                };
        badge = ui.text(service.fps(), 17, Ui.MINT, true);
        badge.setGravity(Gravity.CENTER);
        // Exclude the badge only: swiping it away from an edge must not trigger Back.
        badge.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) ->
                        v.setSystemGestureExclusionRects(
                                java.util.Collections.singletonList(new Rect(0, 0, r - l, b - t))));
        badge.setSingleLine();
        badge.setOnTouchListener(this::drag);
        badge.setOnClickListener(v -> expand(true));
        root.addView(badge, MATCH_PARENT, MATCH_PARENT);
        icon = new ImageView(c);
        icon.setVisibility(View.GONE);
        root.addView(icon, MATCH_PARENT, MATCH_PARENT);
        hideIcon =
                () -> {
                    icon.setVisibility(View.GONE);
                    badge.setAlpha(1);
                };
        panel = ui.box(false);
        GradientDrawable surface = ui.bg(Ui.PANEL, 18);
        surface.setStroke(ui.dp(1), 0xff38556b);
        panel.setBackground(surface);
        ui.pad(panel, 12, 8);
        panel.setVisibility(View.GONE);
        root.addView(panel, MATCH_PARENT, MATCH_PARENT);
        LinearLayout row = ui.box(true);
        title = ui.text("", 14, Ui.WHITE, true);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setOnTouchListener(this::drag);
        ui.flex(row, title, 44, 0);
        value = ui.text("", 17, Ui.MINT, true);
        row.addView(value);
        ImageView collapse = ui.icon(R.drawable.collapse, Ui.SOFT, "收起", v -> expand(false));
        collapse.setBackground(null);
        row.addView(collapse, ui.dp(44), ui.dp(44));
        ui.add(panel, row, WRAP_CONTENT, 0);
        chart = new LineChartView(c, false);
        panel.addView(chart, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout bar = ui.box(true);
        mode = tool(bar, "锁定", Ui.WHITE, v -> service.toggleMode());
        record = tool(bar, "录制", Ui.MINT, v -> service.toggleRecord());
        tool(bar, "停止", Ui.RED, v -> service.stopSession());
        ui.add(panel, bar, WRAP_CONTENT, 8);
        position =
                new OverlayPosition(p.getFloat("position_x", 1f), p.getFloat("position_y", .23f));
        preferencesChanged();
        render();
        wm.addView(root, lp);
        attached = true;
    }

    private TextView tool(LinearLayout bar, String label, int color, View.OnClickListener click) {
        TextView t = ui.button(label, color, 0xff20394f, click);
        t.setTextSize(13);
        ui.pad(t, 2, 0);
        ui.flex(bar, t, 44, bar.getChildCount() == 0 ? 0 : 6);
        return t;
    }

    private boolean snap() {
        return prefs.getBoolean("snap_edge", true);
    }

    private int yRange() {
        return Math.max(0, safe.height() - badgeH);
    }

    private void update() {
        if (attached) wm.updateViewLayout(root, lp);
    }

    void resized() {
        cancelSnap();
        WindowMetrics metrics = wm.getCurrentWindowMetrics();
        Insets bars =
                metrics.getWindowInsets()
                        .getInsetsIgnoringVisibility(
                                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        Rect bounds = metrics.getBounds();
        safe.set(bars.left, bars.top, bounds.width() - bars.right, bounds.height() - bars.bottom);
        int gap = ui.dp(4);
        safe.inset(gap, gap);
        badgeW = ui.dp(clamp(prefs.getInt("size", 50), 32, 100));
        badgeH = prefs.getBoolean("aspect_change", true) ? badgeW * 2 / 3 : badgeW;
        layout();
    }

    private void layout() {
        lp.width = expanded ? Math.min(ui.dp(344), safe.width()) : badgeW;
        lp.height = expanded ? Math.min(ui.dp(260), safe.height()) : badgeH;
        lp.alpha = expanded ? .98f : Math.max(.25f, prefs.getInt("tran", 94) * .01f);
        lp.x = position.left(safe.left, safe.width(), lp.width);
        lp.y = position.top(safe.top, safe.height(), badgeH, lp.height);
        update();
    }

    void preferencesChanged() {
        if (snap()) position.dock();
        badge.setAutoSizeTextTypeUniformWithConfiguration(
                9,
                Math.max(10, prefs.getInt("text_size", 17)),
                1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        resized();
        style();
    }

    private void style() {
        GradientDrawable bg = ui.bg(Ui.PANEL, prefs.getInt("corner", 12));
        bg.setStroke(ui.dp(1), service.recording() ? Ui.RED : 0x8054e5c1);
        badge.setTextColor(service.recording() ? 0xffffa0a9 : Ui.MINT);
        badge.setBackground(bg);
    }

    private void expand(boolean open) {
        cancelSnap();
        hideIcon.run();
        expanded = open;
        panel.setVisibility(open ? View.VISIBLE : View.GONE);
        badge.setVisibility(open ? View.GONE : View.VISIBLE);
        layout();
        render();
    }

    private void cancelSnap() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private boolean drag(View view, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelSnap();
                moved = false;
                downX = e.getRawX();
                downY = e.getRawY();
                startX = lp.x;
                startY = lp.y;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!moved && Math.hypot(dx, dy) < slop) return true;
                moved = true;
                lp.x = clamp(startX + Math.round(dx), safe.left, safe.right - lp.width);
                lp.y = clamp(startY + Math.round(dy), safe.top, safe.bottom - lp.height);
                update();
                return true;
            case MotionEvent.ACTION_CANCEL:
                layout();
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    view.performClick();
                    return true;
                }
                position.released(
                        lp.x - safe.left,
                        lp.y - safe.top,
                        safe.width() - lp.width,
                        yRange(),
                        snap());
                prefs.edit()
                        .putFloat("position_x", position.x)
                        .putFloat("position_y", position.y)
                        .apply();
                if (snap()) {
                    animator =
                            ValueAnimator.ofInt(
                                    lp.x, position.left(safe.left, safe.width(), lp.width));
                    animator.setInterpolator(new DecelerateInterpolator());
                    animator.setDuration(190);
                    animator.addUpdateListener(
                            a -> {
                                lp.x = (int) a.getAnimatedValue();
                                update();
                            });
                    animator.start();
                }
                return true;
            default:
                return true;
        }
    }

    void showIcon(String pkg) {
        if (expanded) return;
        try {
            icon.setImageDrawable(service.getPackageManager().getApplicationIcon(pkg));
            badge.setAlpha(.15f);
            icon.setVisibility(View.VISIBLE);
            root.removeCallbacks(hideIcon);
            root.postDelayed(hideIcon, 750);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
    }

    void render() {
        String fps = service.fps();
        if (!fps.contentEquals(badge.getText())) badge.setText(fps);
        badge.setContentDescription(service.label + "，" + fps + " FPS，点按展开");
        String action = service.recording() ? "保存录制" : "开始录制";
        if (!action.contentEquals(record.getText())) {
            record.setText(action);
            style();
        }
        if (!expanded) return;
        title.setText(service.label);
        value.setText(fps + " FPS");
        mode.setText(service.following ? "锁定应用" : "恢复跟随");
        chart.show(service.live, "等待采样");
    }

    void dispose() {
        cancelSnap();
        root.removeCallbacks(hideIcon);
        attached = false;
        wm.removeViewImmediate(root);
    }
}
