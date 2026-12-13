package io.github.alexpitcher.borderlink.core.prefab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Layout;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Piece;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Variant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CheckpointPlanTest {

    private static final int[][] FACINGS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    private static List<Spec> everySpec() {
        List<Spec> all = new java.util.ArrayList<>();
        for (Variant v : Variant.values()) for (Layout l : Layout.values()) for (int d = 1; d <= 6; d++) for (boolean m : new boolean[]{false, true}) all.add(new Spec(v, l, d, m));
        return all;
    }

    private static long count(List<Piece> ps, Kind k) { return ps.stream().filter(p -> p.kind() == k).count(); }

    @Test
    void specsAreClamped() {
        assertEquals(CheckpointPlan.MAX_DEPTH, new Spec(null, null, 99, false).depth());
        assertEquals(CheckpointPlan.MIN_DEPTH, new Spec(null, null, -4, false).depth());
        assertEquals(Spec.DEFAULT.variant(), new Spec(null, null, 2, false).variant());
        assertEquals(1, Spec.DEFAULT.withDepth(1).cycleDepth().depth() - 1);
        assertEquals(CheckpointPlan.MIN_DEPTH, Spec.DEFAULT.withDepth(CheckpointPlan.MAX_DEPTH).cycleDepth().depth());
    }

    @Test
    void everyVariantHasTheRightPieces() {
        for (Spec s : everySpec()) {
            List<Piece> ps = CheckpointPlan.pieces(s);
            int w = s.width();
            long doors = count(ps, Kind.DOOR) + count(ps, Kind.DOOR_WIDE_LEFT) + count(ps, Kind.DOOR_WIDE_RIGHT);
            assertEquals(2L * w, doors, s.describe());
            assertEquals(1, count(ps, Kind.READER), s.describe());
            assertEquals(1, count(ps, Kind.DISPLAY), s.describe());
            // both side walls the whole length, minus the reader's own cell
            assertEquals(2L * (s.depth() + 2) - 1, count(ps, Kind.PARTITION), s.describe());
            if (w == 2) { assertEquals(2, count(ps, Kind.DOOR_WIDE_LEFT), s.describe()); assertEquals(2, count(ps, Kind.DOOR_WIDE_RIGHT), s.describe()); }
        }
    }

    @Test
    void noTwoPiecesShareACell() {
        for (Spec s : everySpec()) {
            Set<String> cells = new HashSet<>();
            for (Piece p : CheckpointPlan.pieces(s)) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), s.describe() + " duplicates " + p);
            for (Piece p : CheckpointPlan.chamber(s)) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), s.describe() + " chamber overlaps " + p);
        }
    }

    @Test
    void theReaderStandsBesideTheRightDoorLine() {
        for (Spec s : everySpec()) {
            Piece reader = CheckpointPlan.pieces(s).stream().filter(p -> p.kind() == Kind.READER).findFirst().orElseThrow();
            assertEquals(0, reader.k(), s.describe());
            assertEquals(s.layout() == Layout.CHAMBER ? s.depth() + 1 : 0, reader.a(), s.describe());
        }
    }

    @Test
    void widePairHalvesAreOneLeftAndOneRightWithTheRightOuterEnds() {
        for (Spec s : everySpec()) {
            if (s.width() != 2) continue;
            for (int[] f : FACINGS) {
                for (int a : new int[]{0, s.depth() + 1}) {
                    Piece k1 = CheckpointPlan.pieces(s).stream().filter(p -> p.a() == a && p.k() == 1 && p.kind() != Kind.PARTITION && p.kind() != Kind.DISPLAY).findFirst().orElseThrow();
                    Piece k2 = CheckpointPlan.pieces(s).stream().filter(p -> p.a() == a && p.k() == 2 && p.kind() != Kind.PARTITION).findFirst().orElseThrow();
                    // LEFT is on the left of the direction of travel: its world offset must be counter-clockwise of the RIGHT half's.
                    int[] o1 = CheckpointPlan.toWorld(s, f[0], f[1], k1), o2 = CheckpointPlan.toWorld(s, f[0], f[1], k2);
                    int dx = o2[0] - o1[0], dz = o2[2] - o1[2];           // from k=1 towards k=2
                    boolean towardsLeftOfTravel = dx == f[1] && dz == -f[0];  // counter-clockwise of (fx, fz) is (fz, -fx)
                    Kind leftHalf = towardsLeftOfTravel ? k2.kind() : k1.kind();
                    Kind rightHalf = towardsLeftOfTravel ? k1.kind() : k2.kind();
                    assertEquals(Kind.DOOR_WIDE_LEFT, leftHalf, s.describe());
                    assertEquals(Kind.DOOR_WIDE_RIGHT, rightHalf, s.describe());
                }
            }
        }
    }

    @Test
    void theReaderIsOnTheStatedSideOfTheLane() {
        for (Spec s : everySpec()) {
            for (int[] f : FACINGS) {
                Piece door = new Piece(Kind.DOOR, 0, 1, 0), reader = new Piece(Kind.READER, 0, 0, 0);
                int[] od = CheckpointPlan.toWorld(s, f[0], f[1], door), or = CheckpointPlan.toWorld(s, f[0], f[1], reader);
                int dx = or[0] - od[0], dz = or[2] - od[2];                    // from the door towards the reader
                boolean readerOnRight = dx == -f[1] && dz == f[0];             // clockwise of (fx, fz) is (-fz, fx)
                assertEquals(!s.mirror(), readerOnRight, s.describe());
                assertEquals(1, Math.abs(dx) + Math.abs(dz));
            }
        }
    }

    @Test
    void lanesRunAlongTheDirectionOfTravel() {
        for (int[] f : FACINGS) {
            Spec s = Spec.DEFAULT.withDepth(3);
            int[] entry = CheckpointPlan.toWorld(s, f[0], f[1], new Piece(Kind.DOOR, 0, 1, 0));
            int[] exit = CheckpointPlan.toWorld(s, f[0], f[1], new Piece(Kind.DOOR, 4, 1, 0));
            assertEquals(4 * f[0], exit[0] - entry[0]);
            assertEquals(4 * f[1], exit[2] - entry[2]);
        }
    }

    @Test
    void theIndicatorHangsAboveTheFirstDoorColumn() {
        Piece d = CheckpointPlan.pieces(Spec.DEFAULT).stream().filter(p -> p.kind() == Kind.DISPLAY).findFirst().orElseThrow();
        assertEquals(CheckpointPlan.DISPLAY_HEIGHT, d.dy());
        assertEquals(1, d.k());
    }
}
