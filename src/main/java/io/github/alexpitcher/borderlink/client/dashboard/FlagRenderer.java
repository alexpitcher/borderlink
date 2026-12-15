package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Draws a {@link Flag} as flat rectangles. Pure fills, so it needs no texture and works at any size. */
public final class FlagRenderer {

    private FlagRenderer() {}

    public static void draw(GuiGraphics g, Flag flag, int x, int y, int w, int h) {
        List<Integer> c = flag.colours();
        switch (flag.pattern()) {
            case HORIZONTAL:
                for (int i = 0; i < c.size(); i++) g.fill(x, y + h * i / c.size(), x + w, y + h * (i + 1) / c.size(), 0xFF000000 | c.get(i));
                break;
            case VERTICAL:
                for (int i = 0; i < c.size(); i++) g.fill(x + w * i / c.size(), y, x + w * (i + 1) / c.size(), y + h, 0xFF000000 | c.get(i));
                break;
            case CANTON: {
                g.fill(x, y, x + w, y + h, 0xFF000000 | c.get(0));
                int n = Flag.EMBLEM.length;
                for (int r = 0; r < n; r++) for (int k = 0; k < n; k++) if (Flag.EMBLEM[r].charAt(k) == '#') {
                    int x0 = x + (int) Math.round(w * (Flag.EMBLEM_X + Flag.EMBLEM_W * k / n)), x1 = x + (int) Math.round(w * (Flag.EMBLEM_X + Flag.EMBLEM_W * (k + 1) / n));
                    int y0 = y + (int) Math.round(h * (Flag.EMBLEM_Y + Flag.EMBLEM_H * r / n)), y1 = y + (int) Math.round(h * (Flag.EMBLEM_Y + Flag.EMBLEM_H * (r + 1) / n));
                    if (x1 > x0 && y1 > y0) g.fill(x0, y0, x1, y1, 0xFF000000 | c.get(1));
                }
                break;
            }
            case UNION: {
                int f = 0xFF000000 | c.get(0), broad = 0xFF000000 | c.get(1), narrow = 0xFF000000 | c.get(2);
                g.fill(x, y, x + w, y + h, f);
                diagonals(g, x, y, w, h, Math.max(2, h / 4), broad);
                diagonals(g, x, y, w, h, Math.max(1, h / 8), narrow);
                int cx = x + w / 2, cy = y + h / 2;
                cross(g, x, y, w, h, cx, cy, Math.max(3, h / 3), broad);
                cross(g, x, y, w, h, cx, cy, Math.max(1, h / 5), narrow);
                break;
            }
            default: { // CROSS: field, cross, optional narrower inner cross
                g.fill(x, y, x + w, y + h, 0xFF000000 | c.get(0));
                int cx = x + w * 3 / 8, cy = y + h / 2;
                int t = Math.max(2, h / 4);
                cross(g, x, y, w, h, cx, cy, t, 0xFF000000 | c.get(1));
                if (c.size() > 2) cross(g, x, y, w, h, cx, cy, Math.max(1, t / 2), 0xFF000000 | c.get(2));
            }
        }
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, 0xAA000000);
    }

    /** Both diagonals as one-pixel columns, so a saltire needs no texture and stays crisp at any size. */
    private static void diagonals(GuiGraphics g, int x, int y, int w, int h, int t, int colour) {
        for (int i = 0; i < w; i++) {
            int d = i * h / w;
            g.fill(x + i, Math.max(y, y + d - t / 2), x + i + 1, Math.min(y + h, y + d - t / 2 + t), colour);
            int e = h - 1 - d;
            g.fill(x + i, Math.max(y, y + e - t / 2), x + i + 1, Math.min(y + h, y + e - t / 2 + t), colour);
        }
    }

    private static void cross(GuiGraphics g, int x, int y, int w, int h, int cx, int cy, int t, int colour) {
        g.fill(x, cy - t / 2, x + w, cy - t / 2 + t, colour);
        g.fill(cx - t / 2, y, cx - t / 2 + t, y + h, colour);
    }
}
