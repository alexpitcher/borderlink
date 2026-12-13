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

    public enum Kind { DOOR, DOOR_WIDE_LEFT, DOOR_WIDE_RIGHT, READER, PARTITION, DISPLAY }

    /** @param mirror false: the reader stands on the right of the lane (looking along the travel direction), true: on the left */
    public record Spec(Variant variant, Layout layout, int depth, boolean mirror) {
        public Spec {
            variant = variant == null ? Variant.STANDARD : variant;
            layout = layout == null ? Layout.CHAMBER : layout;
            depth = Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, depth));
        }

        public static final Spec DEFAULT = new Spec(Variant.STANDARD, Layout.CHAMBER, DEFAULT_DEPTH, false);

        public Spec withDepth(int d) { return new Spec(variant, layout, d, mirror); }
        public Spec nextVariant() { return new Spec(variant.next(), layout, depth, mirror); }
        public Spec nextLayout() { return new Spec(variant, layout.next(), depth, mirror); }
        public Spec flipped() { return new Spec(variant, layout, depth, !mirror); }
        /** Depth cycles 1..MAX and wraps, for a single "change length" control. */
        public Spec cycleDepth() { return withDepth(depth >= MAX_DEPTH ? MIN_DEPTH : depth + 1); }

        public int width() { return variant.width(); }
        /** The reader's door-side property: true when the doors are on the reader's left. */
        public boolean doorsLeft() { return !mirror; }
        public int readerA() { return layout == Layout.CHAMBER ? depth + 1 : 0; }
        public String describe() { return variant + "/" + layout + "/" + depth + (mirror ? "/mirrored" : ""); }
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
            if (a != s.readerA()) out.add(new Piece(Kind.PARTITION, a, 0, 0));
            out.add(new Piece(Kind.PARTITION, a, w + 1, 0));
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
