package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MapViewTest {

    private static MapView view() {
        MapView v = new MapView();
        v.setViewport(100, 50, 400, 300);
        v.centreOn(1000, -2000);
        v.setScale(2);
        return v;
    }

    @Test
    void worldAndScreenRoundTrip() {
        MapView v = view();
        assertEquals(300, v.toScreenX(1000), 1e-9);          // viewport centre
        assertEquals(200, v.toScreenY(-2000), 1e-9);
        for (double wx : new double[]{-30_000_000, -1, 0, 0.5, 1000, 29_999_999}) {
            assertEquals(wx, v.toWorldX(v.toScreenX(wx)), 1e-6);
            assertEquals(wx, v.toWorldZ(v.toScreenY(wx)), 1e-6);
        }
    }

    @Test
    void southIsDownAndEastIsRight() {
        MapView v = view();
        assertTrue(v.toScreenX(1001) > v.toScreenX(1000));
        assertTrue(v.toScreenY(-1999) > v.toScreenY(-2000));
    }

    @Test
    void blockUnderPixelUsesFloorSoNegativeCoordinatesAreExact() {
        MapView v = new MapView();
        v.setViewport(0, 0, 200, 200);
        v.centreOn(0, 0);
        v.setScale(10);
        // pixel 100 is world 0.0 exactly; one pixel left of it is world -0.1 which is block -1, not block 0
        assertEquals(0, v.blockX(100));
        assertEquals(-1, v.blockX(99));
        assertEquals(0, v.blockX(109));
        assertEquals(1, v.blockX(110));
    }

    @Test
    void zoomKeepsTheWorldPointUnderTheCursorFixed() {
        MapView v = view();
        double sx = 170, sy = 90;
        double wx = v.toWorldX(sx), wz = v.toWorldZ(sy);
        for (double f : new double[]{1.5, 1.5, 0.5, 3, 0.1}) {
            v.zoomAt(sx, sy, f);
            assertEquals(wx, v.toWorldX(sx), 1e-6, "x drifted at factor " + f);
            assertEquals(wz, v.toWorldZ(sy), 1e-6, "z drifted at factor " + f);
        }
    }

    @Test
    void zoomIsClampedAndStaysStableAtTheLimits() {
        MapView v = view();
        for (int i = 0; i < 100; i++) v.zoomAt(300, 200, 2);
        assertEquals(MapView.MAX_SCALE, v.scale());
        for (int i = 0; i < 100; i++) v.zoomAt(300, 200, 0.5);
        assertEquals(MapView.MIN_SCALE, v.scale());
        assertTrue(Double.isFinite(v.centreX()) && Double.isFinite(v.centreZ()));
    }

    @Test
    void panMovesTheMapWithTheCursor() {
        MapView v = view();
        double before = v.toScreenX(1234);
        v.panPixels(30, -10);
        assertEquals(before + 30, v.toScreenX(1234), 1e-9);
    }

    @Test
    void cameraNeverLeavesTheWorld() {
        MapView v = view();
        v.centreOn(1e12, -1e12);
        assertEquals(Rect.WORLD_LIMIT, v.centreX());
        assertEquals(-Rect.WORLD_LIMIT, v.centreZ());
        v.panPixels(-1e15, 1e15);
        assertTrue(Math.abs(v.centreX()) <= Rect.WORLD_LIMIT);
    }

    @Test
    void fitFramesTheRectangleInsideTheViewport() {
        MapView v = view();
        Rect r = new Rect(-500, 100, 1499, 899);
        v.fit(r, 20);
        assertTrue(v.toScreenX(r.minX()) >= v.viewX() + 19.9 && v.toScreenX(r.maxX() + 1) <= v.viewX() + v.viewWidth() - 19.9);
        assertTrue(v.toScreenY(r.minZ()) >= v.viewY() + 19.9 && v.toScreenY(r.maxZ() + 1) <= v.viewY() + v.viewHeight() - 19.9);
    }

    @Test
    void gridStepsAreRoundNumbersAtLeastTheMinimumSpacing() {
        MapView v = view();
        for (double scale : new double[]{MapView.MIN_SCALE, 0.01, 0.3, 1, 2, 7.5, 32}) {
            v.setScale(scale);
            long step = v.gridStep(48);
            assertTrue(step * v.scale() >= 48 - 1e-9, "too tight at " + scale + ": " + step);
            assertTrue(step * v.scale() < 48 * 5.0 + 1, "too loose at " + scale + ": " + step);
            long m = step; while (m % 10 == 0) m /= 10;
            assertTrue(m == 1 || m == 2 || m == 5, "not 1/2/5 x 10^n: " + step);
        }
    }

    @Test
    void viewportContainsOnlyItsOwnPixels() {
        MapView v = view();
        assertTrue(v.inViewport(100, 50));
        assertFalse(v.inViewport(500, 50));
        assertFalse(v.inViewport(99.9, 60));
    }
}
