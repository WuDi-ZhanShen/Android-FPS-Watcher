package FPS.Watcher;

import static org.junit.Assert.*;

import org.junit.Test;

public class OverlayPositionTest {
    @Test
    public void nearestEdgeAndInsets() {
        OverlayPosition p = new OverlayPosition(1, .2f);
        p.released(459, 15, 920, 800, true);
        assertEquals(7, p.left(7, 1000, 80));
        p.released(461, 15, 920, 800, true);
        assertEquals(927, p.left(7, 1000, 80));
        assertEquals(427, p.left(7, 1000, 580));
    }

    @Test
    public void freeDragScalesWhenRotated() {
        OverlayPosition p = new OverlayPosition(1, .2f);
        p.released(100, 300, 400, 600, false);
        assertEquals(210, p.left(10, 900, 100));
        assertEquals(305, p.top(5, 650, 50, 50));
    }

    @Test
    public void expandingNearBottomDoesNotMoveSavedAnchor() {
        OverlayPosition p = new OverlayPosition(0, 1);
        assertEquals(310, p.top(10, 600, 50, 300));
        assertEquals(560, p.top(10, 600, 50, 50));
    }

    @Test
    public void narrowBoundsDoNotLoseSideOrGoNegative() {
        OverlayPosition p = new OverlayPosition(1, 1);
        p.released(0, 0, 0, 0, true);
        assertEquals(12, p.left(12, 250, 300));
        assertEquals(312, p.left(12, 600, 300));
        assertEquals(5, p.top(5, 150, 50, 300));
    }
}
