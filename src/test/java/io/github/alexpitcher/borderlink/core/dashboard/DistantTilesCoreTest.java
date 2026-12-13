package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.*;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DistantTilesCoreTest {

    static Polyline line(double x0, double z0, double x1, double z1) { return new Polyline(new double[]{x0, x1}, new double[]{z0, z1}); }

    // ---- grid

    @Test void cellsAreFlooredSoNegativeCoordinatesLandInTheRightCell() {
        assertEquals(0, TileGrid.cellOf(0));
        assertEquals(0, TileGrid.cellOf(1023.9));
        assertEquals(1, TileGrid.cellOf(1024));
        assertEquals(-1, TileGrid.cellOf(-0.1));
        assertEquals(-1, TileGrid.cellOf(-1024));
        assertEquals(-2, TileGrid.cellOf(-1024.1));
        assertEquals(512, TileGrid.centre(0));
        assertNotEquals(TileGrid.key(1, 2), TileGrid.key(2, 1));
        assertNotEquals(TileGrid.key(-1, 0), TileGrid.key(0, -1));
    }

    @Test void theRadiusReachesEveryCornerOfACell() {
        double corner = Math.hypot(TileGrid.CELL / 2.0, TileGrid.CELL / 2.0);
        assertTrue(TileGrid.RADIUS >= corner, "radius " + TileGrid.RADIUS + " must cover the corner at " + corner);
    }

    @Test void coveringListsNearestFirstAndRefusesAViewThatIsTooWide() {
        var cells = TileGrid.covering(900, 100, 1200, 200, 1150, 150, 4);
        assertEquals(2, cells.size());
        assertArrayEquals(new int[]{1, 0}, cells.get(0), "the cell holding the centre first");
        assertTrue(TileGrid.covering(0, 0, 10_000, 10_000, 0, 0, 4).isEmpty());
        assertEquals(1, TileGrid.covering(10, 10, 20, 20, 15, 15, 4).size());
    }

    @Test void gridCoordinatesBeyondTheWorldAreInvalid() {
        assertTrue(TileGrid.valid(0, 0));
        assertFalse(TileGrid.valid(TileGrid.MAX_CELL + 1, 0));
        assertFalse(TileGrid.valid(Integer.MIN_VALUE, 0));
    }

    // ---- limiter

    @Test void oneRequestAtATimeWithAGapAndAStuckRequestExpires() {
        var l = new TileLimiter(1000, 20_000);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(l.tryAcquire(a, 0));
        assertFalse(l.tryAcquire(a, 500), "still busy");
        assertTrue(l.tryAcquire(b, 500), "another player is independent");
        l.done(a);
        assertFalse(l.tryAcquire(a, 900), "gap not yet over");
        assertTrue(l.tryAcquire(a, 1000));
        assertFalse(l.tryAcquire(a, 10_000), "busy, answer not back");
        assertTrue(l.tryAcquire(a, 21_001), "no answer ever came: the slot is freed");
        l.forget(a);
        assertTrue(l.tryAcquire(a, 21_002));
    }

    // ---- merge

    static TransitMap map(long routeId, int pathSegments, Station s, Rail r) {
        var segs = new java.util.ArrayList<Polyline>();
        var acc = new java.util.ArrayList<Accuracy>();
        for (int i = 0; i < pathSegments; i++) { segs.add(line(0, 0, 1, 1)); acc.add(Accuracy.EXACT); }
        return new TransitMap(1, s == null ? List.of() : List.of(s), pathSegments == 0 ? List.of() : List.of(new Route(routeId, "R", 0xFF0000, segs, acc, List.of())), r == null ? List.of() : List.of(r));
    }

    @Test void mergingNeverDuplicatesAndPrefersNearbyDataForTheSameStation() {
        var s1 = new Station(1, "Near", 1, new Rect(0, 0, 5, 5), "d");
        var s1far = new Station(1, "Far", 2, new Rect(0, 0, 9, 9), "d");
        var s2 = new Station(2, "Distant", 3, new Rect(3000, 0, 3010, 10), "d");
        var rail = new Rail(Kind.RAIL, line(0, 0, 100, 0));
        var nearby = map(7, 1, s1, rail);
        var tile = new TransitMap(1, List.of(s1far, s2), nearby.routes(), List.of(rail, new Rail(Kind.RAIL, line(3000, 0, 3100, 0))));
        var merged = TransitMerge.merge(nearby, List.of(tile, tile), 5);
        assertEquals(2, merged.stations().size());
        assertEquals("Near", merged.stations().stream().filter(s -> s.id() == 1).findFirst().orElseThrow().name());
        assertEquals(2, merged.rails().size(), "the identical rail is not drawn twice, the distant one is added");
        assertEquals(1, merged.routes().size());
        assertEquals(5, merged.revision());
    }

    @Test void aTileMayCompleteARouteTheNearbyDataOnlyPartlyKnows() {
        var nearby = map(7, 1, null, null);
        var tile = map(7, 3, null, null);
        assertEquals(3, TransitMerge.merge(nearby, List.of(tile), 1).routes().get(0).path().size());
        assertEquals(3, TransitMerge.merge(tile, List.of(nearby), 1).routes().get(0).path().size());
    }

    @Test void mergingWithNoTilesKeepsEverythingAndAnEmptyRailDoesNotCrash() {
        var nearby = map(7, 1, new Station(1, "A", 1, new Rect(0, 0, 1, 1), "d"), new Rail(Kind.RAIL, line(0, 0, 4, 0)));
        var m = TransitMerge.merge(nearby, List.of(), 3);
        assertEquals(1, m.stations().size());
        assertEquals(1, m.rails().size());
        var hostile = new TransitMap(0, List.of(), List.of(), List.of(new Rail(Kind.RAIL, new Polyline(new double[0], new double[0]))));
        assertEquals(2, TransitMerge.merge(nearby, List.of(hostile), 1).rails().size());
    }
}
