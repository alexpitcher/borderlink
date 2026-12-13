package io.github.alexpitcher.borderlink.core.gate;

import java.util.ArrayList;
import java.util.List;

/**
 * Which lane an overhead indicator belongs to, decided purely from geometry: the lane (and only that lane) whose cells stand
 * directly below the display. Nothing is stored, so copying, pasting or moving blocks always re-evaluates it, and a display that
 * is not clearly above exactly one lane says so instead of binding to a neighbour.
 *
 * <p>A lane is a {@link Candidate}: its floor level, direction of travel and the (x, z) columns of its door lines and chamber.
 * The display is a position plus the direction its screen faces. Minecraft-free.
 */
public final class OverheadLink {

    private OverheadLink() {}

    /** How far above the lane floor a display may hang and still be that lane's: a station ceiling, not a different storey. */
    public static final int MAX_ABOVE_FLOOR = 8;
    /** At least this far above the floor (clear of the 1.5 block doors and a person's head). */
    public static final int MIN_ABOVE_FLOOR = 2;

    public record Column(int x, int z) {}

    /** @param id opaque identity of the controller; @param dx,dz direction of travel (unit axis vector) */
    public record Candidate(String id, int floorY, int dx, int dz, List<Column> columns) {
        public Candidate { columns = List.copyOf(columns); }

        boolean covers(int x, int y, int z) {
            int h = y - floorY;
            if (h < MIN_ABOVE_FLOOR || h > MAX_ABOVE_FLOOR) return false;
            for (Column c : columns) if (c.x == x && c.z == z) return true;
            return false;
        }
    }

    public enum Kind { LINKED, UNLINKED, AMBIGUOUS, REAR }

    public record Result(Kind kind, String id, String reason) {
        public OverheadState state(OverheadState whenLinked) {
            return switch (kind) {
                case LINKED -> whenLinked;
                case UNLINKED -> OverheadState.UNLINKED;
                case AMBIGUOUS -> OverheadState.AMBIGUOUS;
                case REAR -> OverheadState.NO_ENTRY;
            };
        }
    }

    /**
     * @param viewDx,viewDz the horizontal direction the display's screen faces; it must face the lane's approach, i.e. opposite to
     *                      the direction of travel. A display whose screen faces the exit side (along the direction of travel) is {@link Kind#REAR}:
     *                      it says "no entry" to anyone walking the lane backwards, whatever the lane's state. A display facing across the lane is
     *                      {@link Kind#AMBIGUOUS}: it cannot be read by the people it is for, and guessing would show a green arrow to the wrong side.
     */
    public static Result resolve(int x, int y, int z, int viewDx, int viewDz, List<Candidate> candidates) {
        List<Candidate> hits = new ArrayList<>();
        for (Candidate c : candidates) if (c.covers(x, y, z)) hits.add(c);
        if (hits.isEmpty()) return new Result(Kind.UNLINKED, "", "no lane below");
        if (hits.size() > 1) return new Result(Kind.AMBIGUOUS, "", hits.size() + " lanes below");
        Candidate only = hits.get(0);
        if (viewDx == only.dx && viewDz == only.dz) return new Result(Kind.REAR, only.id, "faces the exit side: no entry");
        if (viewDx != -only.dx || viewDz != -only.dz) return new Result(Kind.AMBIGUOUS, "", "faces the wrong way for this lane");
        return new Result(Kind.LINKED, only.id, "");
    }

    /**
     * The placement contract of the two-block panel: the sign is anchored on one block but its body is 30 units wide, so half a block
     * hangs over each neighbouring column. Two signs overlap when they hang at the same height, in the same row of the same
     * travel axis, exactly one column apart. Two columns apart they clear each other by 2 units. This is a placement rule only: it never
     * changes which lane a sign links to (that stays "the lane directly below the anchor block").
     *
     * @param adx,adz,bdx,bdz the directions of travel (unit axis vectors) of the two signs
     */
    public static boolean panelsOverlap(int ax, int ay, int az, int adx, int adz, int bx, int by, int bz, int bdx, int bdz) {
        return panelsOverlap(ax, ay, az, adx, adz, 2, bx, by, bz, bdx, bdz, 2);
    }

    /** Half the body width in 1/16 units of a panel spanning {@code span} columns (14, 30, 46 wide: a 1-unit gap each side of the span). */
    public static int halfWidthUnits(int span) { return 8 * span - 1; }

    /** As above for panels of any span (1 to 3 columns): they overlap when their bodies would touch or cross. */
    public static boolean panelsOverlap(int ax, int ay, int az, int adx, int adz, int aSpan, int bx, int by, int bz, int bdx, int bdz, int bSpan) {
        if (ay != by) return false;
        boolean alongX = adx != 0;                 // travel along x: the panel spans z (lateral), the row is the x coordinate
        if (alongX != (bdx != 0)) return false;    // perpendicular panels are not handled here
        int rowA = alongX ? ax : az, rowB = alongX ? bx : bz;
        int latA = alongX ? az : ax, latB = alongX ? bz : bx;
        return rowA == rowB && latA != latB && 16 * Math.abs(latA - latB) < halfWidthUnits(aSpan) + halfWidthUnits(bSpan);
    }
}
