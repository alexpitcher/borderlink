package io.github.alexpitcher.borderlink.core.prefab;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape of a complete checkpoint lane, as pure geometry in <em>lane coordinates</em>, so the preview on a client, the placement
 * on the server and the tests all agree on one definition. Minecraft-free.
 *
 * <pre>
 *   a   along the direction of travel: 0 is the entry door line, depth + 1 the exit door line
 *   k   across the lane: 0 is the reader's column, 1..w the door cells (w = 1 standard, 2 accessible), w + 1 the outer wall
 *   dy  height above the floor
 * </pre>
 *
 * A staffed booth stands on the reader's side of the lane, k = -4 .. 0, with its front on the entry door line (a = 0) facing the
 * passengers who walk up to it; the lane runs beside it:
 *
 * <pre>
 *   k=-4 -3  -2  -1   0   1 (lane)        a
 *     |[C] [C] [D] [R]  [door]            0   front row: four counter sections (the reader's is one); the passenger stands at a = -1
 *     | .   .  [P]   .| .                 1   P: the officer's post; | is a wall on the cell edge
 *     | .   .   .    .| .                 2
 *     |_W___W___W____W| [door]            3   the back wall on the inner edge of row 3; the exit door line is level with it
 *   walls: solid below, framed frosted glass above; across the front, above the counter's screens, the live sign band; a roof over the footprint
 * </pre>
 *
 * {@link #toWorld} turns lane coordinates into world offsets for a facing and a side. Nothing here is stored: a placed prefab is
 * ordinary blocks that the lane assembler reads like any hand-built lane.
 */
public final class CheckpointPlan {

    private CheckpointPlan() {}

    public static final int MIN_DEPTH = 1;
    public static final int MAX_DEPTH = 6;
    public static final int DEFAULT_DEPTH = 2;
    /** Display height above the floor: clear of a person and the 1.5 block doors. */
    public static final int DISPLAY_HEIGHT = 3;

    public enum Variant {
        STANDARD(1), ACCESSIBLE(2);

        private final int width;
        Variant(int width) { this.width = width; }
        /** Door cells per door line. */
        public int width() { return width; }
        public Variant next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /** CHAMBER: the reader stands at the exit line (the current layout); LEGACY: beside the entry line (the original layout). */
    public enum Layout {
        CHAMBER, LEGACY;
        public Layout next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /**
     * {@code DESK}: the booth desk of a staffed lane (it takes the side-wall cell behind the reader); {@code POST}: the cell behind the
     * desk where the officer stands, which must be free and floored but receives no block. {@code WALL}/{@code WALL_TOP}: the frosted panel and the clear
     * glazed panels above it of the officer's cabin (one cell each, stacked); {@code FASCIA}: the live sign band across the front, above the counter's screens and the gate beside them; {@code WAIT_MARK}/{@code GATE_ARROW}: floor marks for where to stand at the counter and where to walk on; {@code GATE_POST}: the column on the gate's far side that carries the sign band; {@code CANOPY}: the booth's roof, in the cell above the walls
     */
    public enum Kind { DOOR, DOOR_WIDE_LEFT, DOOR_WIDE_RIGHT, READER, PARTITION, DISPLAY, DESK, POST, WALL, WALL_TOP, CANOPY, COUNTER, STOP_LINE, FASCIA, WAIT_MARK, GATE_ARROW, GATE_POST }

    /** A staffed booth is four cells deep (the counter row, two interior cells and the back wall): a chamber of two cells runs exactly alongside it. */
    public static final int STAFFED_MIN_DEPTH = 2;
    /** The counter sections beside the desk, away from the reader. */
    public static final int COUNTER_SECTIONS = 2;
    /** The booth's back wall stands at this distance along the lane from its front (the entry door line). */
    public static final int BOOTH_BACK = 3;
    /** The far side wall of the booth, across the lane from the reader: the desk and the counter sections lie between it and the reader. */
    public static final int BOOTH_FAR = -(COUNTER_SECTIONS + 2);
    /** Where the officer stands: behind the desk. */
    public static final int POST_A = 1;

    /** The cabin is three blocks high (frosted below, clear above); the canopy rests directly on its walls. */
    public static final int CABIN_HEIGHT = 3;
    public static final int CANOPY_HEIGHT = CABIN_HEIGHT;

    /**
     * @param mirror  false: the reader stands on the right of the lane (looking along the travel direction), true: on the left
     * @param staffed ask for a staffed booth (a cabin with a desk beside the reader and an officer, ADR 0013); only a standard entry-layout lane can be staffed
     */
    public record Spec(Variant variant, Layout layout, int depth, boolean mirror, boolean staffed) {

        public Spec(Variant variant, Layout layout, int depth, boolean mirror) { this(variant, layout, depth, mirror, false); }

        public Spec {
            variant = variant == null ? Variant.STANDARD : variant;
            layout = layout == null ? Layout.CHAMBER : layout;
            depth = Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, depth));
            staffed = staffed && variant == Variant.STANDARD;
            if (staffed) {   // the booth stands beside the entry and fronts the approach, so the reader is at the entry
                layout = Layout.LEGACY;
                depth = Math.max(STAFFED_MIN_DEPTH, depth);
            }
        }

        public static final Spec DEFAULT = new Spec(Variant.STANDARD, Layout.CHAMBER, DEFAULT_DEPTH, false, false);

        public Spec withDepth(int d) { return new Spec(variant, layout, d, mirror, staffed); }
        public Spec nextVariant() { return staffed ? this : new Spec(variant.next(), layout, depth, mirror); }
        public Spec nextLayout() { return staffed ? this : new Spec(variant, layout.next(), depth, mirror); }
        public Spec flipped() { return new Spec(variant, layout, depth, !mirror, staffed); }
        public Spec withStaffed(boolean booth) {
            if (booth == staffed) return this;
            return new Spec(Variant.STANDARD, Layout.CHAMBER, depth, mirror, booth);
        }

        /** True when this lane is built with a booth desk: asked for, and of the one kind that can have one. */
        public boolean hasDesk() { return staffed; }
        /** Depth cycles 1..MAX and wraps, for a single "change length" control. */
        public Spec cycleDepth() { return withDepth(depth >= MAX_DEPTH ? MIN_DEPTH : depth + 1); }

        public int width() { return variant.width(); }
        /** The reader's door-side property: true when the doors are on the reader's left. */
        public boolean doorsLeft() { return !mirror; }
        public int readerA() { return layout == Layout.CHAMBER ? depth + 1 : 0; }
        public String describe() { return variant + "/" + layout + "/" + depth + (mirror ? "/mirrored" : "") + (hasDesk() ? "/staffed" : ""); }
    }

    /** One block to place. {@code a}, {@code k}, {@code dy} are lane coordinates. */
    public record Piece(Kind kind, int a, int k, int dy) {}

    public static List<Piece> pieces(Spec s) {
        List<Piece> out = new ArrayList<>();
        int w = s.width();
        for (int a : new int[]{0, s.depth() + 1}) {
            for (int k = 1; k <= w; k++) out.add(new Piece(doorKind(s, k), a, k, 0));
        }
        out.add(new Piece(Kind.READER, s.readerA(), 0, 0));
        for (int a = 0; a <= s.depth() + 1; a++) {
            // a staffed booth's own walls are the lane's near side as far as it reaches
            if (a != s.readerA() && !(s.hasDesk() && a <= BOOTH_BACK)) out.add(new Piece(Kind.PARTITION, a, 0, 0));
            out.add(new Piece(Kind.PARTITION, a, w + 1, 0));
        }
        if (s.hasDesk()) booth(out, w);
        else out.add(new Piece(Kind.DISPLAY, 0, 1, DISPLAY_HEIGHT));   // a staffed booth's own sign band runs over its gate instead
        return out;
    }

    /** The booth: front row, officer's post, walls, glazing, sign band and roof, in lane coordinates (see the class comment). */
    private static void booth(List<Piece> out, int w) {
        out.add(new Piece(Kind.DESK, 0, -1, 0));
        for (int i = 1; i <= COUNTER_SECTIONS; i++) out.add(new Piece(Kind.COUNTER, 0, -1 - i, 0));
        out.add(new Piece(Kind.POST, POST_A, -1, 0));
        // the cabin's footprint is a = 0..BOOTH_BACK, k = BOOTH_FAR + 1..0 (the reader's column included); every wall stands on that outline:
        // the lane side (k = 0) up to the back, the back (a = BOOTH_BACK) across the whole width, the far side (k = BOOTH_FAR, on its inner edge)
        for (int a = 1; a < BOOTH_BACK; a++) wallColumn(out, a, 0);
        for (int k = BOOTH_FAR + 1; k <= 0; k++) wallColumn(out, BOOTH_BACK, k);
        for (int a = 0; a < BOOTH_BACK; a++) wallColumn(out, a, BOOTH_FAR);
        // above the reader's counter section, the lane side is glazed up to the sign band
        out.add(new Piece(Kind.WALL_TOP, 0, 0, 1));
        // the front: the counter's own screens glaze it up to the sign band, which runs across the whole front and on over the gate, so booth and
        // gate read as one unit: one sign, one roof, the lane's open/closed state over the gate itself
        for (int k = BOOTH_FAR + 1; k <= w; k++) out.add(new Piece(Kind.FASCIA, 0, k, CABIN_HEIGHT - 1));
        // a flat roof over the cabin and the gate's first cells
        for (int a = 0; a < BOOTH_BACK; a++) for (int k = BOOTH_FAR + 1; k <= w; k++) out.add(new Piece(Kind.CANOPY, a, k, CANOPY_HEIGHT));
        // floor: the waiting line across booth and gate, where to stand at the counter, and the way on into the gate
        for (int k = BOOTH_FAR + 1; k <= w; k++) out.add(new Piece(Kind.STOP_LINE, STOP_LINE_A, k, 0));
        out.add(new Piece(Kind.WAIT_MARK, -1, -1, 0));
        for (int k = 1; k <= w; k++) out.add(new Piece(Kind.GATE_ARROW, -1, k, 0));
        // the band's far end over the gate stands on a slim column, rising from the gate's own side wall
        for (int dy = 1; dy < CABIN_HEIGHT; dy++) out.add(new Piece(Kind.GATE_POST, 0, w + 1, dy));
    }

    /** Where the passengers wait: one cell back from the cell they stand in at the counter. */
    public static final int STOP_LINE_A = -2;

    /** One wall column of the booth: a frosted panel below and clear glass above, up to the roof. */
    private static void wallColumn(List<Piece> out, int a, int k) {
        out.add(new Piece(Kind.WALL, a, k, 0));
        for (int dy = 1; dy < CABIN_HEIGHT; dy++) out.add(new Piece(Kind.WALL_TOP, a, k, dy));
    }

    /**
     * A wide pair's halves: {@code LEFT} is the half on the left of the direction of travel. Door cell k = 1 lies next to the reader,
     * so with the doors on the reader's left (reader on the right of the lane) k = 1 is the lane's right-hand half.
     */
    private static Kind doorKind(Spec s, int k) {
        if (s.width() == 1) return Kind.DOOR;
        boolean k1IsRightHalf = s.doorsLeft();
        boolean right = (k == 1) == k1IsRightHalf;
        return right ? Kind.DOOR_WIDE_RIGHT : Kind.DOOR_WIDE_LEFT;
    }

    /** The cells a passenger stands in: the chamber between the door lines, two blocks high. */
    public static List<Piece> chamber(Spec s) {
        List<Piece> out = new ArrayList<>();
        for (int a = 1; a <= s.depth(); a++) for (int k = 1; k <= s.width(); k++) out.add(new Piece(Kind.DOOR, a, k, 0));
        return out;
    }

    /**
     * World offset of a lane coordinate from the anchor (the entry line's cell next to the reader's column, k = 1), as {dx, dy, dz}.
     * {@code fx, fz} is the unit direction of travel; the lateral direction runs from the reader towards the doors.
     */
    public static int[] toWorld(Spec s, int fx, int fz, Piece p) {
        // clockwise (right of travel) of (fx, fz) is (-fz, fx); the doors lie to the reader's left when doorsLeft, i.e. counter-clockwise.
        int lx = s.doorsLeft() ? fz : -fz;
        int lz = s.doorsLeft() ? -fx : fx;
        int k = p.k() - 1;
        return new int[]{fx * p.a() + lx * k, p.dy(), fz * p.a() + lz * k};
    }
}
