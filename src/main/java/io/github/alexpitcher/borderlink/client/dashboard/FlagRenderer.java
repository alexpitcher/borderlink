package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Draws a {@link Flag} as flat rectangles. Pure fills, so it needs no texture and works at any size. */
final class FlagRenderer {

    private FlagRenderer() {}

    static void draw(GuiGraphics g, Flag flag, int x, int y, int w, int h) {
        List<Integer> c = flag.colours();
        switch (flag.pattern()) {
            case HORIZONTAL:
                for (int i = 0; i < c.size(); i++) g.fill(x, y + h * i / c.size(), x + w, y + h * (i + 1) / c.size(), 0xFF000000 | c.get(i));
                break;
            case VERTICAL:
                for (int i = 0; i < c.size(); i++) g.fill(x + w * i / c.size(), y, x + w * (i + 1) / c.size(), y + h, 0xFF000000 | c.get(i));
                break;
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

    private static void cross(GuiGraphics g, int x, int y, int w, int h, int cx, int cy, int t, int colour) {
        g.fill(x, cy - t / 2, x + w, cy - t / 2 + t, colour);
        g.fill(cx - t / 2, y, cx - t / 2 + t, y + h, colour);
    }
}
