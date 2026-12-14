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
     * desk where the officer stands, which must be free and floored but receives no block. {@code WALL}/{@code WALL_TOP}: the solid and
     * the glazed panel of the officer's cubicle (one cell each, stacked); {@code CANOPY}: the booth's roof, in the cell above the walls; {@code SIGN}: a roof cell of the counter's front edge that carries the sign band.
     */
    public enum Kind { DOOR, DOOR_WIDE_LEFT, DOOR_WIDE_RIGHT, READER, PARTITION, DISPLAY, DESK, POST, WALL, WALL_TOP, CANOPY, COUNTER, STOP_LINE, SIGN }

    /** A staffed booth's counter is three sections long (the desk and two counters), so the chamber must be at least that long. */
    public static final int STAFFED_MIN_DEPTH = 3;
    /** The counter sections beside the desk, away from the reader. */
    public static final int COUNTER_SECTIONS = 2;

    /** The canopy rests directly on the two-high cubicle walls. */
    public static final int CANOPY_HEIGHT = 2;

    /**
     * @param mirror  false: the reader stands on the right of the lane (looking along the travel direction), true: on the left
     * @param staffed ask for a staffed booth (a desk behind the reader and an officer, ADR 0013); only a standard chamber-layout lane can be staffed
     */
    public record Spec(Variant variant, Layout layout, int depth, boolean mirror, boolean staffed) {

        public Spec(Variant variant, Layout layout, int depth, boolean mirror) { this(variant, layout, depth, mirror, false); }

        public Spec {
            variant = variant == null ? Variant.STANDARD : variant;
            layout = layout == null ? Layout.CHAMBER : layout;
            depth = Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, depth));
            if (staffed && layout == Layout.CHAMBER && variant == Variant.STANDARD) depth = Math.max(STAFFED_MIN_DEPTH, depth);
        }

        public static final Spec DEFAULT = new Spec(Variant.STANDARD, Layout.CHAMBER, DEFAULT_DEPTH, false, false);

        public Spec withDepth(int d) { return new Spec(variant, layout, d, mirror, staffed); }
        public Spec nextVariant() { return new Spec(variant.next(), layout, depth, mirror, staffed); }
        public Spec nextLayout() { return new Spec(variant, layout.next(), depth, mirror, staffed); }
        public Spec flipped() { return new Spec(variant, layout, depth, !mirror, staffed); }
        public Spec toggledStaffed() { return new Spec(variant, layout, depth, mirror, !staffed); }

        /** True when this lane is built with a booth desk: asked for, and of the one kind that can have one. */
        public boolean hasDesk() { return staffed && layout == Layout.CHAMBER && variant == Variant.STANDARD; }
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
            Kind side = Kind.PARTITION;
            if (s.hasDesk() && a == s.depth()) side = Kind.DESK;
            else if (s.hasDesk() && a < s.depth() && a >= s.depth() - COUNTER_SECTIONS) side = Kind.COUNTER;
            if (a != s.readerA()) out.add(new Piece(side, a, 0, 0));
            out.add(new Piece(Kind.PARTITION, a, w + 1, 0));
        }
        if (s.hasDesk()) {
            int d = s.depth(), first = d - COUNTER_SECTIONS - 1, last = d + 1;
            out.add(new Piece(Kind.POST, d, -1, 0));
            // The officer's cabin: two cells deep behind the counter, a steel-and-glass room the length of the counter. Back wall along
            // k = -3 and an end wall at each end, two cells high (frosted below, clear above); a flat roof over all of it, and a sign band
            // along the roof's front edge, over the counter.
            for (int a = first; a <= last; a++) {
                out.add(new Piece(Kind.WALL, a, -3, 0));
                out.add(new Piece(Kind.WALL_TOP, a, -3, 1));
            }
            for (int a : new int[]{first, last}) for (int k = -2; k <= -1; k++) {
                out.add(new Piece(Kind.WALL, a, k, 0));
                out.add(new Piece(Kind.WALL_TOP, a, k, 1));
            }
            for (int a = first; a <= last; a++) for (int k = -3; k <= 0; k++) {
                boolean sign = k == 0 && a >= d - COUNTER_SECTIONS && a <= d;
                out.add(new Piece(sign ? Kind.SIGN : Kind.CANOPY, a, k, CANOPY_HEIGHT));
            }
            // the waiting line, painted on the approach
            for (int k = 1; k <= w; k++) out.add(new Piece(Kind.STOP_LINE, -1, k, 0));
        }
        out.add(new Piece(Kind.DISPLAY, 0, 1, DISPLAY_HEIGHT));
        return out;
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
