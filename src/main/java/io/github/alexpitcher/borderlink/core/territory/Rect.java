package io.github.alexpitcher.borderlink.core.territory;

/**
 * An axis-aligned rectangle of whole blocks on the X/Z plane. Bounds are inclusive on every side, so a 1x1 rectangle
 * is a single block column. Always normalised ({@code min <= max}).
 */
public record Rect(int minX, int minZ, int maxX, int maxZ) {

    /** Worlds cannot be larger than this in either axis (vanilla world border limit). */
    public static final int WORLD_LIMIT = 29_999_999;

    public Rect {
        if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("rect not normalised: " + minX + "," + minZ + " .. " + maxX + "," + maxZ);
    }

    /** Builds a rectangle from any two opposite corners. */
    public static Rect ofCorners(int x1, int z1, int x2, int z2) {
        return new Rect(Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
    }

    public long width() { return (long) maxX - minX + 1; }

    public long depth() { return (long) maxZ - minZ + 1; }

    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public boolean overlaps(Rect o) {
        return minX <= o.maxX && maxX >= o.minX && minZ <= o.maxZ && maxZ >= o.minZ;
    }

    public Rect translate(int dx, int dz) {
        return new Rect(minX + dx, minZ + dz, maxX + dx, maxZ + dz);
    }
}
