package io.github.alexpitcher.borderlink.core.model;

import java.util.List;

/**
 * Rasterises a {@link Flag} to opaque 0xRRGGBB pixels so any renderer (a block's cloth, a screen, a document) draws the same flag
 * from the same pattern data, for the bundled presets and for any custom country alike. Pure Java; the pixel layout is
 * {@code out[y * width + x]}, top row first, hoist (left) edge first. The proportions mirror the screen drawing in {@code DisplayPlane}.
 */
public final class FlagRaster {

    private FlagRaster() {}

    public static int[] raster(Flag flag, int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("flag raster must be at least 1x1");
        int[] out = new int[width * height];
        List<Integer> c = flag.colours();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) out[y * width + x] = colourAt(flag, c, (x + 0.5) / width, (y + 0.5) / height, width, height);
        }
        return out;
    }

    /** Colour at the normalised position (u, v in 0..1) for a flag drawn with the given aspect (height / width scale). */
    static int colourAt(Flag flag, List<Integer> c, double u, double v, int w, int h) {
        double hh = h; // work in "height units" so stripe widths keep the screen drawing's proportions
        double x = u * w, y = v * h;
        switch (flag.pattern()) {
            case HORIZONTAL: return c.get(Math.min(c.size() - 1, (int) (v * c.size())));
            case VERTICAL: return c.get(Math.min(c.size() - 1, (int) (u * c.size())));
            case CANTON: return Flag.emblemAt(u, v) ? c.get(1) : c.get(0);
            case UNION: {
                int col = c.get(0);
                double dd = y - hh * x / w, de = y - (hh - hh * x / w);
                double broad = Math.max(1.0, hh / 4), narrow = Math.max(0.5, hh / 8);
                if (Math.abs(dd) < broad / 2 || Math.abs(de) < broad / 2) col = c.get(1);
                if (Math.abs(dd) < narrow / 2 || Math.abs(de) < narrow / 2) col = c.get(2);
                double t1 = Math.max(1.5, hh / 3), t2 = Math.max(0.6, hh / 5);
                if (Math.abs(y - hh / 2) < t1 / 2 || Math.abs(x - w / 2.0) < t1 / 2) col = c.get(1);
                if (Math.abs(y - hh / 2) < t2 / 2 || Math.abs(x - w / 2.0) < t2 / 2) col = c.get(2);
                return col;
            }
            default: { // CROSS: off-centre (Nordic-style), field / cross / optional narrower inner cross
                int col = c.get(0);
                double cx = w * 3.0 / 8, t = Math.max(1.2, hh / 4);
                if (Math.abs(y - hh / 2) < t / 2 || Math.abs(x - cx) < t / 2) col = c.get(1);
                if (c.size() > 2) {
                    double t2 = Math.max(0.6, t / 2);
                    if (Math.abs(y - hh / 2) < t2 / 2 || Math.abs(x - cx) < t2 / 2) col = c.get(2);
                }
                return col;
            }
        }
    }
}
