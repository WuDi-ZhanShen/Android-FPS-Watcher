package FPS.Watcher;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** A time-scaled chart. Live views share the bounded session buffer; reports are immutable. */
public final class LineChartView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path(), area = new Path();
    private final float d;
    private final boolean inspect;
    private final DashPathEffect dash;
    private FpsSeries data = new FpsSeries();
    private int selected = -1;
    private float left, right, downX, downY;
    private long start, span;
    private boolean dragging;
    private String empty = "等待帧率数据";

    public LineChartView(Context context, boolean interactive) {
        super(context);
        inspect = interactive;
        d = getResources().getDisplayMetrics().density;
        dash = new DashPathEffect(new float[] {4 * d, 4 * d}, 0);
        setClickable(inspect);
    }

    void show(FpsSeries series, String emptyText) {
        if (series != data) selected = -1;
        data = series;
        empty = emptyText;
        setContentDescription(
                data.size() == 0 ? empty : "帧率曲线，平均 " + Ui.decimal(data.average()) + " FPS");
        invalidate();
    }

    private void label(Canvas c, String text, float x, float y, Paint.Align align, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(align);
        c.drawText(text, x, y, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        p.setTextSize(11 * d);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        float top = (inspect ? 36 : 10) * d, bottom = getHeight() - 24 * d;
        left = 32 * d;
        right = getWidth() - 6 * d;
        float w = right - left, h = bottom - top;
        if (h <= 0 || w <= 0) return;
        int n = data.size();
        long end = n == 0 ? FpsSeries.WINDOW_MS : Math.max(inspect ? 1000 : 5000, data.last().ms);
        start = inspect ? 0 : Math.max(0, end - FpsSeries.WINDOW_MS);
        span = end - start;
        int rows = h < 115 * d ? 2 : 4;
        float step = data.max <= 60 ? 60 : data.max <= 120 ? 120 : data.max <= 144 ? 144 : 60;
        float ceiling = Math.max(60, (float) Math.ceil(data.max / step) * step);
        for (int i = 0; i <= rows; i++) {
            float y = bottom - h * i / rows;
            p.setColor(0x284f779b);
            p.setStrokeWidth(d);
            c.drawLine(left, y, right, y, p);
            label(
                    c,
                    "" + Math.round(ceiling * i / rows),
                    left - 8 * d,
                    y + 4 * d,
                    Paint.Align.RIGHT,
                    Ui.SOFT);
        }
        int ticks = Math.max(2, Math.min(6, (int) (w / (span < 6000 ? 80 * d : 64 * d))));
        for (int i = 0; i <= ticks; i++) {
            long t = start + span * i / ticks;
            String str = span < 6000 ? Ui.decimal(t / 1000f) + "s" : FpsSeries.time(t, false);
            label(
                    c,
                    str,
                    left + w * i / ticks,
                    bottom + 19 * d,
                    i == 0 ? Paint.Align.LEFT : i == ticks ? Paint.Align.RIGHT : Paint.Align.CENTER,
                    Ui.SOFT);
        }
        if (n == 0) {
            p.setTextSize(13 * d);
            float y = top + h / 2;
            p.setColor(Ui.PANEL);
            c.drawRect(left, y - 14 * d, right, y + 14 * d, p);
            label(c, empty, (left + right) / 2, y + 5 * d, Paint.Align.CENTER, Ui.SOFT);
            return;
        }
        line.rewind();
        area.rewind();
        float x = 0, y = 0, first = 0;
        for (int i = 0; i < n; i++) {
            FpsSeries.Sample s = data.samples.get(i);
            x = left + w * (s.ms - start) / span;
            y = bottom - h * s.fps / ceiling;
            if (i == 0) {
                first = x;
                line.moveTo(x, y);
            } else line.lineTo(x, y);
        }
        area.set(line);
        area.lineTo(x, bottom);
        area.lineTo(first, bottom);
        area.close();
        p.setShader(
                new LinearGradient(
                        0, top, 0, bottom, 0x5354e5c1, 0x0454e5c1, Shader.TileMode.CLAMP));
        c.drawPath(area, p);
        p.setShader(null);
        float avg = bottom - h * data.average() / ceiling;
        p.setStrokeWidth(d);
        p.setColor(0xc9ffbe70);
        p.setPathEffect(dash);
        c.drawLine(left, avg, right, avg, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(Ui.MINT);
        c.drawPath(line, p);
        p.setStyle(Paint.Style.FILL);
        if (selected < 0) {
            c.drawCircle(x, y, 3 * d, p);
            if (inspect) label(c, "拖动查看每个采样点", left, 16 * d, Paint.Align.LEFT, Ui.SOFT);
        } else {
            FpsSeries.Sample s = data.samples.get(selected);
            x = left + w * (s.ms - start) / span;
            y = bottom - h * s.fps / ceiling;
            p.setStrokeWidth(d);
            p.setColor(0x99ffffff);
            c.drawLine(x, top, x, bottom, p);
            p.setColor(Ui.WHITE);
            c.drawCircle(x, y, 5 * d, p);
            p.setColor(Ui.PANEL);
            c.drawCircle(x, y, 2 * d, p);
            String info = FpsSeries.time(s.ms, true) + "    ·    " + Ui.decimal(s.fps) + " FPS";
            p.setTextSize(12 * d);
            float half = p.measureText(info) / 2 + 10 * d;
            float center = Math.max(half, Math.min(x, getWidth() - half));
            p.setColor(Ui.MINT);
            c.drawRoundRect(center - half, 0, center + half, 25 * d, 8 * d, 8 * d, p);
            label(c, info, center, 17 * d, Paint.Align.CENTER, Ui.PANEL);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!inspect || data.size() == 0 || right <= left) return false;
        float x = event.getX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = event.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    if (Math.abs(x - downX)
                                    < ViewConfiguration.get(getContext()).getScaledTouchSlop()
                            || Math.abs(x - downX) < Math.abs(event.getY() - downY)) return true;
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                break;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                break;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return true;
        }
        int index = data.nearest(start + Math.round((x - left) / (right - left) * span));
        selected = !dragging && selected == index ? -1 : index;
        invalidate();
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
