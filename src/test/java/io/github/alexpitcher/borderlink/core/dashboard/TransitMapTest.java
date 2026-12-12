package io.github.alexpitcher.borderlink.core.dashboard;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Names;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Polyline;
import java.util.List;
import org.junit.jupiter.api.Test;

class TransitMapTest {
    @Test
    void straightLineCollapsesToItsEnds() {
        double[] xs = new double[50], zs = new double[50];
        for (int i = 0; i < 50; i++) { xs[i] = i; zs[i] = 2 * i; }
        Polyline p = new Polyline(xs, zs).simplified(0.5);
        assertEquals(2, p.size());
        assertEquals(0, p.x(0));
        assertEquals(49, p.x(1));
    }

    @Test
    void aCornerSurvivesSimplification() {
        double[] xs = {0, 10, 20, 20, 20}, zs = {0, 0, 0, 10, 20};
        Polyline p = new Polyline(xs, zs).simplified(0.5);
        assertEquals(3, p.size());
        assertEquals(20, p.x(1));
        assertEquals(0, p.z(1));
    }

    @Test
    void aGentleCurveKeepsEnoughPointsToStayWithinTolerance() {
        int n = 100;
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) { xs[i] = i; zs[i] = 30 * Math.sin(i / 100.0 * Math.PI); }
        Polyline s = new Polyline(xs, zs).simplified(1.0);
        assertTrue(s.size() > 3 && s.size() < n);
        for (int i = 0; i < n; i++) {
            double best = Double.MAX_VALUE;
            for (int j = 0; j + 1 < s.size(); j++) best = Math.min(best, Polyline.distanceToSegment(xs[i], zs[i], s.x(j), s.z(j), s.x(j + 1), s.z(j + 1)));
            assertTrue(best <= 1.0 + 1e-9, "point " + i + " is " + best + " from the simplified line");
        }
    }

    @Test
    void boundsCoverEveryPoint() {
        var b = new Polyline(new double[]{-3.5, 4.2, 9}, new double[]{7, -2.1, 0}).bounds();
        assertEquals(-4, b.minX());
        assertEquals(9, b.maxX());
        assertEquals(-3, b.minZ());
        assertEquals(7, b.maxZ());
    }

    @Test
    void mismatchedArraysAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Polyline(new double[2], new double[3]));
    }

    @Test
    void mtrMultilingualNamesPickOneLanguage() {
        assertEquals("Central", Names.first("Central|中央"));
        assertEquals("Solo", Names.first("Solo"));
        assertEquals("", Names.first(null));
        assertEquals("中央", Names.forLanguage("Central|中央", List.of("zh")));
        assertEquals("Central", Names.forLanguage("Central|中央", List.of("fr", "en")));
        assertEquals("Central", Names.forLanguage("Central|中央", List.of("de")));
        assertEquals("Plain", Names.forLanguage("Plain", List.of("zh")));
    }
}
