package FPS.Watcher;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Shared layout primitives for the dashboard, records and overlay. */
final class Ui {
    static final int PANEL = 0xff102338,
            MINT = 0xff54e5c1,
            SOFT = 0xffa7bed3,
            BLUE = 0xff225ce2,
            RED = 0xffff687d,
            WHITE = Color.WHITE;
    final Context c;
    final boolean dark, wide;
    final int paper, surface, ink, muted, faint, accent, tint, danger;

    Ui(Context context) {
        c = context;
        wide = c.getResources().getConfiguration().screenWidthDp >= 840;
        dark =
                (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;
        paper = dark ? 0xff0a131e : 0xfff1f5fa;
        surface = dark ? 0xff192839 : WHITE;
        ink = dark ? 0xffedf6ff : 0xff12233b;
        muted = dark ? 0xffadc0d6 : 0xff586c85;
        faint = dark ? 0xff293a4c : 0xffe6edf5;
        accent = dark ? 0xff94b9ff : BLUE;
        tint = dark ? 0xff243c5b : 0xffe6efff;
        danger = dark ? 0xffff98a3 : 0xffba3046;
    }

    int dp(float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radius));
        d.setColor(color);
        return d;
    }

    void pad(View v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    LinearLayout box(boolean horizontal) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card(int color) {
        LinearLayout v = box(false);
        v.setBackground(bg(color, 22));
        pad(v, 18, 16);
        return v;
    }

    TextView text(String label, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        return t;
    }

    void add(LinearLayout parent, View v, int height, int gap) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(MATCH_PARENT, height < 0 ? height : dp(height));
        lp.topMargin = dp(gap);
        parent.addView(v, lp);
    }

    void flex(LinearLayout row, View v, int height, int gap) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, height < 0 ? height : dp(height), 1);
        lp.setMarginStart(dp(gap));
        row.addView(v, lp);
    }

    void action(View view, int color, int radius, View.OnClickListener click) {
        view.setBackground(
                new RippleDrawable(ColorStateList.valueOf(0x3379a3ff), bg(color, radius), null));
        view.setOnClickListener(click);
        view.setFocusable(true);
    }

    TextView button(String title, int foreground, int background, View.OnClickListener click) {
        TextView t = text(title, 15, foreground, true);
        t.setGravity(Gravity.CENTER);
        action(t, background, 15, click);
        pad(t, 10, 0);
        t.setMinHeight(dp(44));
        return t;
    }

    ImageView icon(int res, int color, String title, View.OnClickListener click) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setContentDescription(title);
        if (click != null) action(v, surface, 15, click);
        pad(v, 11, 11);
        return v;
    }

    LinearLayout screen(Activity a, boolean scroll) {
        return screen(a, scroll, 700);
    }

    LinearLayout screen(Activity a, boolean scroll, int maxWidth) {
        Window w = a.getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(paper);
        root.setOnApplyWindowInsetsListener(
                (v, wi) -> {
                    Insets i =
                            wi.getInsets(
                                    WindowInsets.Type.systemBars()
                                            | WindowInsets.Type.displayCutout());
                    v.setPadding(i.left, i.top, i.right, i.bottom);
                    View child = root.getChildAt(0);
                    ViewGroup.LayoutParams params = child.getLayoutParams();
                    int available =
                            w.getWindowManager().getCurrentWindowMetrics().getBounds().width()
                                    - i.left
                                    - i.right;
                    int fit = Math.min(dp(maxWidth), available);
                    if (fit > 0 && fit != params.width) {
                        params.width = fit;
                        child.setLayoutParams(params);
                    }
                    return wi;
                });
        LinearLayout page = box(false);
        page.setGravity(Gravity.TOP);
        int inset = c.getResources().getConfiguration().screenWidthDp < 400 ? 16 : 24;
        page.setPadding(dp(inset), dp(18), dp(inset), dp(28));
        View content = page;
        if (scroll) {
            ScrollView sc = new ScrollView(a);
            sc.setVerticalScrollBarEnabled(false);
            sc.addView(page, MATCH_PARENT, WRAP_CONTENT);
            content = sc;
        }
        int width =
                Math.min(
                        dp(maxWidth),
                        w.getWindowManager().getCurrentWindowMetrics().getBounds().width());
        root.addView(
                content,
                new FrameLayout.LayoutParams(width, MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        a.setContentView(root);
        int bars =
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        w.getInsetsController().setSystemBarsAppearance(dark ? 0 : bars, bars);
        return page;
    }

    // On wide screens keep controls and chart in the same viewport.
    LinearLayout[] columns(LinearLayout page, float leftWeight) {
        if (!wide) return new LinearLayout[] {page, page};
        LinearLayout row = box(true), left = box(false), right = box(false);
        row.setGravity(Gravity.TOP);
        row.setBaselineAligned(false);
        row.addView(left, new LinearLayout.LayoutParams(0, WRAP_CONTENT, leftWeight));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        lp.setMarginStart(dp(24));
        row.addView(right, lp);
        add(page, row, WRAP_CONTENT, 0);
        return new LinearLayout[] {left, right};
    }

    LinearLayout header(Activity a, LinearLayout page, String title) {
        LinearLayout row = box(true);
        row.addView(icon(R.drawable.nav_back, ink, "返回", v -> a.finish()), dp(44), dp(44));
        flex(row, text(title, 23, ink, true), WRAP_CONTENT, 14);
        add(page, row, WRAP_CONTENT, 0);
        return row;
    }

    void stats(LinearLayout parent, FpsSeries data) {
        LinearLayout row = box(true);
        float[] numbers = {data.average(), data.min, data.max};
        String[] labels = {"平均帧率", "最低帧率", "最高帧率"};
        for (int i = 0; i < 3; i++) {
            LinearLayout col = box(false);
            col.addView(text(labels[i], 12, SOFT, false));
            add(
                    col,
                    text(data.size() == 0 ? "—" : decimal(numbers[i]), 22, WHITE, true),
                    WRAP_CONTENT,
                    4);
            flex(row, col, WRAP_CONTENT, 0);
        }
        add(parent, row, WRAP_CONTENT, 12);
    }

    static String decimal(float n) {
        return String.format(java.util.Locale.ROOT, "%.1f", n);
    }
}
