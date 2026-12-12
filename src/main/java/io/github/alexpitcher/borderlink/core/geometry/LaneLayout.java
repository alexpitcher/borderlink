package io.github.alexpitcher.borderlink.core.geometry;

/**
 * Geometry of one gate lane, in block coordinates, independent of Minecraft types.
 *
 * <pre>
 *   approach -> [entry door cell] [chamber cell 1..n] [exit door cell] -> exit side
 *               (travel direction = (dx, dz))
 * </pre>
 *
 * The lane is {@code width} cells wide (1 standard, 2 accessible). The entry cell is the lane cell with the lowest
 * lateral coordinate (lateral axis: +Z for X-travel, +X for Z-travel); extra width extends toward +lateral.
 * Door cells and chamber cells share the lane's floor Y.
 */
public record LaneLayout(int dx, int dz, int entryX, int entryY, int entryZ, int chamberLength, int width) {

    public static final int MIN_WIDTH = 1;
    /** Accessible lanes are 2 cells wide in the prototype; 3 is allowed for future wider variants. */
    public static final int MAX_WIDTH = 3;

    /** Standard single-cell-wide lane. */
    public LaneLayout(int dx, int dz, int entryX, int entryY, int entryZ, int chamberLength) {
        this(dx, dz, entryX, entryY, entryZ, chamberLength, 1);
    }

    public static final int MIN_CHAMBER = 1;
    public static final int MAX_CHAMBER = 6;
    /** How far beyond the exit door "crossed" is detected, in cells. */
    public static final int EXIT_SIDE_DEPTH = 4;
    /** Lateral half-width of the exit-side detection area, in cells beyond the lane's own cell. */
    public static final int EXIT_SIDE_SPREAD = 1;
    private static final double HEIGHT = 3.0;

    public LaneLayout {
        if (Math.abs(dx) + Math.abs(dz) != 1) throw new IllegalArgumentException("direction must be a unit axis vector");
        if (chamberLength < MIN_CHAMBER || chamberLength > MAX_CHAMBER) {
            throw new IllegalArgumentException("chamberLength out of range: " + chamberLength);
        }
        if (width < MIN_WIDTH || width > MAX_WIDTH) throw new IllegalArgumentException("width out of range: " + width);
    }

    public int exitX() { return entryX + dx * (chamberLength + 1); }

    public int exitZ() { return entryZ + dz * (chamberLength + 1); }

    /** The one-cell footprint of the door at lane index {@code i} (0 = entry). */
    private Box cell(int i) {
        return rotate(i, i + 1, 0, width);
    }

    /** Build a world box from lane-relative ranges: along-lane [a0,a1), lateral [l0,l1) in cell units. */
    private Box rotate(double a0, double a1, double l0, double l1) {
        double x0, x1, z0, z1;
        if (dx != 0) {
            x0 = dx > 0 ? entryX + a0 : entryX + 1 - a1;
            x1 = dx > 0 ? entryX + a1 : entryX + 1 - a0;
            z0 = entryZ + l0;
            z1 = entryZ + l1;
        } else {
            z0 = dz > 0 ? entryZ + a0 : entryZ + 1 - a1;
            z1 = dz > 0 ? entryZ + a1 : entryZ + 1 - a0;
            x0 = entryX + l0;
            x1 = entryX + l1;
        }
        return new Box(x0, entryY - 0.5, z0, x1, entryY + HEIGHT, z1);
    }

    public Box entryCell() { return cell(0); }

    public Box exitCell() { return cell(chamberLength + 1); }

    /** Chamber cells 1..n, between the doors. */
    public Box chamber() {
        return rotate(1, chamberLength + 1, 0, width);
    }

    /** Area beyond the exit door where a passenger counts as having crossed. */
    public Box exitSide() {
        return rotate(chamberLength + 2, chamberLength + 2 + EXIT_SIDE_DEPTH, -EXIT_SIDE_SPREAD, width + EXIT_SIDE_SPREAD);
    }

    /** Classify a passenger's feet position. */
    public Zone zoneOf(double x, double y, double z) {
        if (chamber().contains(x, y, z)) return Zone.CHAMBER;
        if (exitSide().contains(x, y, z)) return Zone.EXIT_SIDE;
        return Zone.OTHER;
    }
}
