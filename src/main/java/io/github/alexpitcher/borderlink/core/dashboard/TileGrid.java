package io.github.alexpitcher.borderlink.core.dashboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The world divided into square cells for distant railway data. The client asks for a cell by its grid coordinates, never for
 * an arbitrary centre or radius, so the server alone decides how much one request can cost.
 */
public final class TileGrid {

    public static final int CELL = 1024;
    /** A cell's whole square lies within this many blocks of its centre (half the diagonal, rounded up). */
    public static final int RADIUS = 725;
    /** The grid is limited to what the world can hold. */
    public static final int MAX_CELL = 30_000_000 / CELL + 1;

    private TileGrid() {}

    public static int cellOf(double blockCoordinate) { return (int) Math.floor(blockCoordinate / CELL); }

    public static boolean valid(int cx, int cz) { return cx >= -MAX_CELL && cx <= MAX_CELL && cz >= -MAX_CELL && cz <= MAX_CELL; }

    public static int centre(int cell) { return cell * CELL + CELL / 2; }

    public static long key(int cx, int cz) { return ((long) cx << 32) | (cz & 0xFFFFFFFFL); }

    /**
     * The cells that touch a rectangle, nearest to {@code (nearX, nearZ)} first; an empty list when more than {@code max} cells
     * would be needed (the view is too wide to be worth loading in detail).
     */
    public static List<int[]> covering(double minX, double minZ, double maxX, double maxZ, double nearX, double nearZ, int max) {
        int x0 = cellOf(minX), x1 = cellOf(maxX), z0 = cellOf(minZ), z1 = cellOf(maxZ);
        long count = (long) (x1 - x0 + 1) * (z1 - z0 + 1);
        if (count > max || count <= 0) return List.of();
        List<int[]> out = new ArrayList<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (valid(x, z)) out.add(new int[]{x, z});
        out.sort(Comparator.comparingDouble(c -> Math.hypot(centre(c[0]) - nearX, centre(c[1]) - nearZ)));
        return out;
    }
}
