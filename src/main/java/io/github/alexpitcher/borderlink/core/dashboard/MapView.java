package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;

/**
 * The camera of the territory map: converts between world blocks (X east, Z south, as in the game) and screen pixels,
 * pans and zooms about the cursor. Pure arithmetic with no Minecraft types, so every behaviour is unit-tested.
 */
public final class MapView {

    /** Pixels per block. At the minimum a 200,000-block region (the largest allowed) still fits a normal screen. */
    public static final double MIN_SCALE = 1.0 / 1024.0;
    public static final double MAX_SCALE = 32.0;

    private double centreX;
    private double centreZ;
    private double scale = 2.0;
    private int vx, vy, vw = 100, vh = 100;

    public void setViewport(int x, int y, int width, int height) {
        this.vx = x;
        this.vy = y;
        this.vw = Math.max(1, width);
        this.vh = Math.max(1, height);
    }

    public int viewX() { return vx; }
    public int viewY() { return vy; }
    public int viewWidth() { return vw; }
    public int viewHeight() { return vh; }
    public double scale() { return scale; }
    public double centreX() { return centreX; }
    public double centreZ() { return centreZ; }

    public boolean inViewport(double sx, double sy) {
        return sx >= vx && sx < vx + vw && sy >= vy && sy < vy + vh;
    }

    public void centreOn(double x, double z) {
        centreX = clamp(x);
        centreZ = clamp(z);
    }

    public void setScale(double s) { scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)); }

    public double toScreenX(double worldX) { return vx + vw / 2.0 + (worldX - centreX) * scale; }

    public double toScreenY(double worldZ) { return vy + vh / 2.0 + (worldZ - centreZ) * scale; }

    public double toWorldX(double sx) { return centreX + (sx - vx - vw / 2.0) / scale; }

    public double toWorldZ(double sy) { return centreZ + (sy - vy - vh / 2.0) / scale; }

    /** The block column under a screen pixel. */
    public int blockX(double sx) { return (int) Math.floor(toWorldX(sx)); }

    public int blockZ(double sy) { return (int) Math.floor(toWorldZ(sy)); }

    /** Zoom by {@code factor} keeping the world point under ({@code sx},{@code sy}) fixed on screen. */
    public void zoomAt(double sx, double sy, double factor) {
        double wx = toWorldX(sx), wz = toWorldZ(sy);
        setScale(scale * factor);
        centreX = clamp(wx - (sx - vx - vw / 2.0) / scale);
        centreZ = clamp(wz - (sy - vy - vh / 2.0) / scale);
    }

    /** Drag the map by a pixel delta (the map follows the cursor). */
    public void panPixels(double dx, double dy) {
        centreX = clamp(centreX - dx / scale);
        centreZ = clamp(centreZ - dy / scale);
    }

    /** Frame {@code r} with {@code marginPx} of space around it. */
    public void fit(Rect r, int marginPx) {
        double w = Math.max(1, r.width()), d = Math.max(1, r.depth());
        double sx = Math.max(1, vw - 2.0 * marginPx) / w, sz = Math.max(1, vh - 2.0 * marginPx) / d;
        setScale(Math.min(sx, sz));
        centreOn((r.minX() + r.maxX() + 1) / 2.0, (r.minZ() + r.maxZ() + 1) / 2.0);
    }

    /**
     * Spacing, in blocks, of the major grid lines: the smallest 1/2/5 x 10^n that is at least {@code minPixels} apart on
     * screen, so labels never crowd and the numbers stay round at every zoom level.
     */
    public long gridStep(int minPixels) {
        double wanted = minPixels / scale;
        long step = 1;
        while (step < wanted) {
            if (step * 2 >= wanted) return step * 2;
            if (step * 5 >= wanted) return step * 5;
            step *= 10;
        }
        return step;
    }

    private static double clamp(double v) {
        return Math.max(-Rect.WORLD_LIMIT, Math.min(Rect.WORLD_LIMIT, v));
    }
}
