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
    void aStaffedPlanBuildsAFrontFacingCabinBesideTheLaneAndReservesThePost() {
        for (int d = 1; d <= 6; d++) for (boolean m : new boolean[]{false, true}) {
            Spec staffed = new Spec(Variant.STANDARD, Layout.CHAMBER, d, m, true);
            assertTrue(staffed.hasDesk());
            assertEquals(Layout.LEGACY, staffed.layout(), "the booth fronts the approach, so the reader is at the entry: " + staffed.describe());
            assertTrue(staffed.depth() >= CheckpointPlan.STAFFED_MIN_DEPTH, staffed.describe());
            List<Piece> ps = CheckpointPlan.pieces(staffed);
            Piece reader = ps.stream().filter(p -> p.kind() == Kind.READER).findFirst().orElseThrow();
            Piece desk = ps.stream().filter(p -> p.kind() == Kind.DESK).findFirst().orElseThrow();
            Piece post = ps.stream().filter(p -> p.kind() == Kind.POST).findFirst().orElseThrow();
            assertEquals(1, count(ps, Kind.DESK), staffed.describe());
            assertEquals(CheckpointPlan.COUNTER_SECTIONS, count(ps, Kind.COUNTER), staffed.describe());
            assertEquals(1, count(ps, Kind.POST), staffed.describe());
            // the front row: the reader at the corner on the entry line, the desk beside it away from the lane, the counters after that
            assertEquals(0, reader.a());
            assertEquals(reader.a(), desk.a(), "the desk is in the front row, on the entry line");
            assertEquals(reader.k() - 1, desk.k(), "next to the reader, away from the lane");
            assertEquals(CheckpointPlan.POST_A, post.a(), "the officer stands behind the desk");
            assertEquals(desk.k(), post.k());
            List<Integer> counters = ps.stream().filter(p -> p.kind() == Kind.COUNTER).map(Piece::k).sorted().toList();
            assertEquals(List.of(desk.k() - 2, desk.k() - 1), counters, "the counter sections continue the desk away from the reader: " + staffed.describe());
            assertTrue(ps.stream().filter(p -> p.kind() == Kind.COUNTER).allMatch(p -> p.a() == 0));
            // the cabin: three walls three cells high (solid below, glazed above), the sign band across the front, a roof over the footprint
            long columns = 2 + 4 + 3;   // lane side, back, far side
            long upper = CheckpointPlan.CABIN_HEIGHT - 1;
            assertEquals(columns, count(ps, Kind.WALL), staffed.describe());
            assertEquals(upper * columns + 1, count(ps, Kind.WALL_TOP), "glass above every wall column, and on the lane side above the reader's counter: " + staffed.describe());
            assertEquals(4 + staffed.width(), count(ps, Kind.FASCIA), "the sign band spans the booth and its gate: " + staffed.describe());
            assertEquals(0, count(ps, Kind.DISPLAY), "the band is the lane's sign: " + staffed.describe());
            assertEquals(1, count(ps, Kind.WAIT_MARK), staffed.describe());
            assertEquals(staffed.width(), count(ps, Kind.GATE_ARROW), staffed.describe());
            assertEquals(CheckpointPlan.CABIN_HEIGHT - 1, count(ps, Kind.GATE_POST), "a column carries the band's end over the gate: " + staffed.describe());
            assertTrue(ps.stream().filter(p -> p.kind() == Kind.FASCIA).allMatch(p -> p.a() == 0 && p.dy() == CheckpointPlan.CABIN_HEIGHT - 1), staffed.describe());
            assertEquals(3L * (4 + staffed.width()), count(ps, Kind.CANOPY), "a roof over the cabin and the gate's first cells: " + staffed.describe());
            assertEquals(4 + staffed.width(), count(ps, Kind.STOP_LINE), "the waiting line spans booth and gate: " + staffed.describe());
            assertTrue(ps.stream().filter(p -> p.kind() == Kind.STOP_LINE).allMatch(p -> p.a() < -1), "the line is behind the cell the passenger stands in");
            for (Piece p : ps) {
                if (p.kind() == Kind.WALL) assertEquals(0, p.dy());
                if (p.kind() == Kind.WALL_TOP) assertTrue(p.dy() >= 1 && p.dy() < CheckpointPlan.CABIN_HEIGHT, "glass above the frosted panel, below the roof");
                if (p.kind() == Kind.CANOPY) assertEquals(CheckpointPlan.CANOPY_HEIGHT, p.dy());
            }
            assertTrue(ps.stream().noneMatch(p -> (p.kind() == Kind.WALL || p.kind() == Kind.WALL_TOP) && p.a() == post.a() && p.k() == post.k()), "the post itself stays free");
            // the cabin's lane-side wall is the lane's near side as far as it goes: partitions only continue it
            long near = ps.stream().filter(p -> p.kind() == Kind.PARTITION && p.k() == 0).count();
            assertEquals(Math.max(0, staffed.depth() + 1 - CheckpointPlan.BOOTH_BACK), near, staffed.describe());
            Set<String> cells = new HashSet<>();
            for (Piece p : ps) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), staffed.describe() + " duplicates " + p);
            for (Piece p : CheckpointPlan.chamber(staffed)) assertTrue(cells.add(p.a() + "," + p.k() + "," + p.dy()), staffed.describe() + " chamber overlaps " + p);
        }
    }

    @Test
    void onlyAStandardLaneCanBeStaffed() {
        for (Variant v : Variant.values()) for (Layout l : Layout.values()) {
            Spec s = new Spec(v, l, 3, false, true);
            boolean can = v == Variant.STANDARD;
            assertEquals(can, s.hasDesk(), s.describe());
            assertEquals(can ? 1 : 0, count(CheckpointPlan.pieces(s), Kind.DESK), s.describe());
            assertEquals(can ? 1 : 0, count(CheckpointPlan.pieces(s), Kind.POST), s.describe());
            assertEquals(can ? 2 : 0, count(CheckpointPlan.pieces(s), Kind.COUNTER), s.describe());
            if (!can) assertEquals(3, s.depth(), "an unstaffable lane keeps the depth it was given");
            if (!can) assertEquals(l, s.layout(), "and its layout");
        }
    }

    @Test
    void eitherModeCanBeSelectedDirectlyFromEveryGate() {
        for (Spec gate : everySpec()) {
            assertEquals(gate, gate.withStaffed(false));
            Spec booth = gate.withStaffed(true);
            int depth = Math.max(CheckpointPlan.STAFFED_MIN_DEPTH, gate.depth());
            assertEquals(new Spec(Variant.STANDARD, Layout.LEGACY, depth, gate.mirror(), true), booth);
            assertEquals(booth, booth.withStaffed(true), "a repeated selection must not toggle the booth off");
            assertEquals(booth, booth.nextVariant());
            assertEquals(booth, booth.nextLayout());
            Spec back = booth.withStaffed(false);
            assertEquals(new Spec(Variant.STANDARD, Layout.CHAMBER, depth, gate.mirror()), back);
            assertEquals(0, count(CheckpointPlan.pieces(back), Kind.DESK));
            assertEquals(Variant.ACCESSIBLE, back.nextVariant().variant());
            assertEquals(Layout.LEGACY, back.nextLayout().layout());
        }
    }

    @Test
    void oldAccessibleBuilderWithStaffedFlagDoesNotUnexpectedlyAddABoothWhenNarrowed() {
        Spec old = new Spec(Variant.ACCESSIBLE, Layout.LEGACY, 1, true, true);
        assertEquals(new Spec(Variant.STANDARD, Layout.LEGACY, 1, true), old.nextVariant());
        assertTrue(old.withStaffed(true).hasDesk());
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
