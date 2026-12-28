package FPS.Watcher;

/**
 * Persist fractions of usable travel, not pixels; the panel and badge can have different widths.
 */
final class OverlayPosition {
    float x, y;

    OverlayPosition(float x, float y) {
        this.x = Math.min(1, Math.max(0, x));
        this.y = Math.min(1, Math.max(0, y));
    }

    void dock() {
        x = x < .5f ? 0f : 1f;
    }

    void released(int dx, int dy, int travelX, int travelY, boolean snap) {
        if (travelX > 0) x = clamp(dx, 0, travelX) / (float) travelX;
        if (travelY > 0) y = clamp(dy, 0, travelY) / (float) travelY;
        if (snap) dock();
    }

    int left(int inset, int width, int windowWidth) {
        return inset + Math.round(x * Math.max(0, width - windowWidth));
    }

    int top(int inset, int height, int badgeHeight, int windowHeight) {
        return inset + clamp(Math.round(y * (height - badgeHeight)), 0, height - windowHeight);
    }

    static int clamp(int value, int lo, int hi) {
        return Math.max(lo, Math.min(value, hi));
    }
}
