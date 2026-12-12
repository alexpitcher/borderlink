package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;

/**
 * One in-progress mouse drag on the map: drawing a new rectangle, moving one, or resizing it by an edge or corner. It turns
 * the cursor's block position into the rectangle that would result, so the editor can preview it (and colour it red when
 * the server would refuse it). Pure; the rectangle is always normalised, and dragging an edge past the opposite one flips it.
 */
public final class Drag {

    public enum Kind { DRAW, MOVE, RESIZE }

    private final Kind kind;
    private final Rect original;     // null when drawing
    private final int anchorX, anchorZ;
    private final Handle handle;

    private Drag(Kind kind, Rect original, int anchorX, int anchorZ, Handle handle) {
        this.kind = kind;
        this.original = original;
        this.anchorX = anchorX;
        this.anchorZ = anchorZ;
        this.handle = handle;
    }

    public static Drag draw(int startX, int startZ) { return new Drag(Kind.DRAW, null, startX, startZ, Handle.NONE); }

    public static Drag move(Rect original, int grabX, int grabZ) { return new Drag(Kind.MOVE, original, grabX, grabZ, Handle.BODY); }

    public static Drag resize(Rect original, Handle handle) {
        if (!handle.resizes()) throw new IllegalArgumentException("not a resize handle: " + handle);
        return new Drag(Kind.RESIZE, original, 0, 0, handle);
    }

    public Kind kind() { return kind; }

    /** The rectangle if the button were released with the cursor over block ({@code curX}, {@code curZ}). */
    public Rect rectAt(int curX, int curZ) {
        switch (kind) {
            case DRAW:
                return Rect.ofCorners(anchorX, anchorZ, curX, curZ);
            case MOVE:
                // The camera keeps the cursor within ~30.5M blocks, far from int overflow; the world-limit check is the server's job.
                return original.translate(curX - anchorX, curZ - anchorZ);
            default: {
                int x1 = original.minX(), x2 = original.maxX(), z1 = original.minZ(), z2 = original.maxZ();
                if (handle.touchesWest()) x1 = curX;
                if (handle.touchesEast()) x2 = curX;
                if (handle.touchesNorth()) z1 = curZ;
                if (handle.touchesSouth()) z2 = curZ;
                return Rect.ofCorners(x1, z1, x2, z2);
            }
        }
    }

    /**
     * Which grip of {@code r} is at the pixel, with {@code tolerancePx} of reach. Corners beat edges beat the body. For small
     * rectangles the reach shrinks so the body stays grabbable.
     */
    public static Handle hit(MapView v, Rect r, double sx, double sy, double tolerancePx) {
        double left = v.toScreenX(r.minX()), right = v.toScreenX(r.maxX() + 1.0);
        double top = v.toScreenY(r.minZ()), bottom = v.toScreenY(r.maxZ() + 1.0);
        double tol = Math.min(tolerancePx, Math.min(right - left, bottom - top) / 3.0);
        tol = Math.max(tol, 1.5);
        if (sx < left - tol || sx > right + tol || sy < top - tol || sy > bottom + tol) return Handle.NONE;
        boolean w = Math.abs(sx - left) <= tol, e = Math.abs(sx - right) <= tol;
        boolean n = Math.abs(sy - top) <= tol, s = Math.abs(sy - bottom) <= tol;
        if (n && w) return Handle.NW;
        if (n && e) return Handle.NE;
        if (s && w) return Handle.SW;
        if (s && e) return Handle.SE;
        if (w) return Handle.W;
        if (e) return Handle.E;
        if (n) return Handle.N;
        if (s) return Handle.S;
        return sx > left && sx < right && sy > top && sy < bottom ? Handle.BODY : Handle.NONE;
    }
}
