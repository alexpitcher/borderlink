package io.github.alexpitcher.borderlink.core.geometry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class LaneLayoutTest {

    /** All four horizontal travel directions: +X, -X, +Z, -Z. */
    static List<int[]> directions() {
        return List.of(new int[] {1, 0}, new int[] {-1, 0}, new int[] {0, 1}, new int[] {0, -1});
    }

    /** World-space centre of lane cell i (0 = entry) for a given layout. */
    private static double[] centre(LaneLayout l, int i) {
        return new double[] {l.entryX() + 0.5 + l.dx() * i, l.entryZ() + 0.5 + l.dz() * i};
    }

    @ParameterizedTest
    @MethodSource("directions")
    void zonesFollowTheLaneInEveryDirection(int[] dir) {
        LaneLayout l = new LaneLayout(dir[0], dir[1], 10, 64, -20, 2);
        double y = 64.0;
        // Door cells are neither chamber nor exit side; chamber cells 1..2; exit side beyond cell 3.
        assertEquals(Zone.OTHER, zone(l, 0, y));
        assertEquals(Zone.CHAMBER, zone(l, 1, y));
        assertEquals(Zone.CHAMBER, zone(l, 2, y));
        assertEquals(Zone.OTHER, zone(l, 3, y), "exit door cell");
        assertEquals(Zone.EXIT_SIDE, zone(l, 4, y));
        assertEquals(Zone.EXIT_SIDE, zone(l, 4 + LaneLayout.EXIT_SIDE_DEPTH - 1, y));
        assertEquals(Zone.OTHER, zone(l, 4 + LaneLayout.EXIT_SIDE_DEPTH, y), "too far beyond");
        assertEquals(Zone.OTHER, zone(l, -1, y), "approach side");
    }

    private static Zone zone(LaneLayout l, int i, double y) {
        double[] c = centre(l, i);
        return l.zoneOf(c[0], y, c[1]);
    }

    @ParameterizedTest
    @MethodSource("directions")
    void exitDoorPositionMatchesChamberLength(int[] dir) {
        LaneLayout l = new LaneLayout(dir[0], dir[1], 3, 70, 3, 4);
        assertEquals(3 + dir[0] * 5, l.exitX());
        assertEquals(3 + dir[1] * 5, l.exitZ());
    }

    @ParameterizedTest
    @MethodSource("directions")
    void doorCellsAreExactlyOneBlock(int[] dir) {
        LaneLayout l = new LaneLayout(dir[0], dir[1], 0, 64, 0, 2);
        for (Box b : List.of(l.entryCell(), l.exitCell())) {
            assertEquals(1.0, b.maxX() - b.minX(), 1e-9);
            assertEquals(1.0, b.maxZ() - b.minZ(), 1e-9);
        }
        assertFalse(l.entryCell().intersects(l.chamber()), "door cell and chamber must not overlap");
        assertFalse(l.exitCell().intersects(l.chamber()));
        Box c = l.chamber();
        assertEquals(2.0, Math.max(c.maxX() - c.minX(), c.maxZ() - c.minZ()), 1e-9);
    }

    @ParameterizedTest
    @MethodSource("directions")
    void chamberHeightCoversJumpingPlayers(int[] dir) {
        LaneLayout l = new LaneLayout(dir[0], dir[1], 0, 64, 0, 1);
        double[] c = centre(l, 1);
        assertEquals(Zone.CHAMBER, l.zoneOf(c[0], 64 + 1.25, c[1]));
        assertEquals(Zone.OTHER, l.zoneOf(c[0], 70, c[1]));
        assertEquals(Zone.OTHER, l.zoneOf(c[0], 60, c[1]));
    }

    @org.junit.jupiter.api.Test
    void invalidLayoutsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new LaneLayout(1, 1, 0, 0, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> new LaneLayout(0, 0, 0, 0, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> new LaneLayout(1, 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new LaneLayout(1, 0, 0, 0, 0, LaneLayout.MAX_CHAMBER + 1));
    }
}
