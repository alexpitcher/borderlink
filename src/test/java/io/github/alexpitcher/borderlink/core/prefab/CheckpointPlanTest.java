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
    void aStaffedPlanBuildsALongCounterWithACubicleAndCanopyAndReservesThePost() {
        for (int d = 1; d <= 6; d++) for (boolean m : new boolean[]{false, true}) {
            Spec staffed = new Spec(Variant.STANDARD, Layout.CHAMBER, d, m, true);
            assertTrue(staffed.hasDesk());
            assertTrue(staffed.depth() >= CheckpointPlan.STAFFED_MIN_DEPTH, "the chamber is as long as the counter: " + staffed.describe());
            Spec plain = new Spec(Variant.STANDARD, Layout.CHAMBER, staffed.depth(), m, false);
            List<Piece> ps = CheckpointPlan.pieces(staffed);
            assertEquals(1, count(ps, Kind.DESK), staffed.describe());
            assertEquals(CheckpointPlan.COUNTER_SECTIONS, count(ps, Kind.COUNTER), staffed.describe());
            assertEquals(1, count(ps, Kind.POST), staffed.describe());
            assertEquals(count(CheckpointPlan.pieces(plain), Kind.PARTITION) - 1 - CheckpointPlan.COUNTER_SECTIONS, count(ps, Kind.PARTITION), "the counter takes partitions' places");
            Piece reader = ps.stream().filter(p -> p.kind() == Kind.READER).findFirst().orElseThrow();
            Piece desk = ps.stream().filter(p -> p.kind() == Kind.DESK).findFirst().orElseThrow();
            Piece post = ps.stream().filter(p -> p.kind() == Kind.POST).findFirst().orElseThrow();
            assertEquals(reader.a() - 1, desk.a(), "the desk is one cell behind the reader, against the direction of travel");
            assertEquals(reader.k(), desk.k(), "in the reader's own column");
            assertEquals(desk.a(), post.a());
            assertEquals(desk.k() - 1, post.k(), "the officer stands behind the desk, away from the chamber");
            // the counter sections continue the desk away from the reader, in the same column and contiguous
            List<Integer> counters = ps.stream().filter(p -> p.kind() == Kind.COUNTER).map(Piece::a).sorted().toList();
            assertEquals(List.of(desk.a() - 2, desk.a() - 1), counters, staffed.describe());
            // the cubicle runs along the whole counter: back wall and an end wall at each end, two cells high; a canopy over all of it
            int cols = CheckpointPlan.COUNTER_SECTIONS + 3;   // counters + desk + the end beyond the reader + the far end
            assertEquals(cols + 4, count(ps, Kind.WALL), "a back wall and two end walls two cells deep: " + staffed.describe());
            assertEquals(cols + 4, count(ps, Kind.WALL_TOP), staffed.describe());
            assertEquals(4L * cols - 3, count(ps, Kind.CANOPY), "a roof four cells deep, minus the sign cells: " + staffed.describe());
            assertEquals(3, count(ps, Kind.SIGN), "the sign band is three segments, over the counter: " + staffed.describe());
            assertTrue(ps.stream().filter(p -> p.kind() == Kind.SIGN).allMatch(p -> p.k() == 0 && p.dy() == CheckpointPlan.CANOPY_HEIGHT && p.a() >= desk.a() - 2 && p.a() <= desk.a()), "signs sit on the roof's front row over the counter");
            assertEquals(staffed.width(), count(ps, Kind.STOP_LINE), staffed.describe());
            for (Piece p : ps) {
                if (p.kind() == Kind.WALL) assertEquals(0, p.dy());
                if (p.kind() == Kind.WALL_TOP) assertEquals(1, p.dy());
                if (p.kind() == Kind.CANOPY) assertEquals(CheckpointPlan.CANOPY_HEIGHT, p.dy());
                if (p.kind() == Kind.WALL || p.kind() == Kind.WALL_TOP) assertTrue(p.k() < 0, "walls stand around the post, outside the lane: " + p);
            }
            assertTrue(ps.stream().noneMatch(p -> (p.kind() == Kind.WALL || p.kind() == Kind.WALL_TOP) && p.a() == post.a() && p.k() == post.k()), "the post itself stays free");
            Set<String> cells = new HashSet<>();
            for (Piece p : ps) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), staffed.describe() + " duplicates " + p);
            for (Piece p : CheckpointPlan.chamber(staffed)) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), staffed.describe() + " chamber overlaps " + p);
        }
    }

    @Test
    void onlyAStandardChamberLaneCanBeStaffed() {
        for (Variant v : Variant.values()) for (Layout l : Layout.values()) {
            Spec s = new Spec(v, l, 3, false, true);
            boolean can = v == Variant.STANDARD && l == Layout.CHAMBER;
            assertEquals(can, s.hasDesk(), s.describe());
            assertEquals(can ? 1 : 0, count(CheckpointPlan.pieces(s), Kind.DESK), s.describe());
            assertEquals(can ? 1 : 0, count(CheckpointPlan.pieces(s), Kind.POST), s.describe());
            assertEquals(can ? 2 : 0, count(CheckpointPlan.pieces(s), Kind.COUNTER), s.describe());
            if (!can) assertEquals(3, s.depth(), "an unstaffable lane keeps the depth it was given");
        }
        assertTrue(!Spec.DEFAULT.toggledStaffed().toggledStaffed().staffed());
        assertEquals(CheckpointPlan.STAFFED_MIN_DEPTH, Spec.DEFAULT.withDepth(1).toggledStaffed().depth(), "asking for a staffed booth lengthens the chamber to the counter");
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
