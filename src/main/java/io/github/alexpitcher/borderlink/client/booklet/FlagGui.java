package io.github.alexpitcher.borderlink.client.booklet;

import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Draws a {@link Flag} (the same plain description the in-world displays use) in a GUI rectangle, with a thin dark outline so pale flags stay visible. */
final class FlagGui {

    private FlagGui() {}

    static void draw(GuiGraphics g, Flag flag, int x, int y, int w, int h) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF1B1B1F);
        List<Integer> c = flag.colours();
        switch (flag.pattern()) {
            case HORIZONTAL -> { for (int i = 0; i < c.size(); i++) g.fill(x, y + h * i / c.size(), x + w, y + h * (i + 1) / c.size(), 0xFF000000 | c.get(i)); }
            case VERTICAL -> { for (int i = 0; i < c.size(); i++) g.fill(x + w * i / c.size(), y, x + w * (i + 1) / c.size(), y + h, 0xFF000000 | c.get(i)); }
            case UNION -> {
                g.fill(x, y, x + w, y + h, 0xFF000000 | c.get(0));
                for (int i = 0; i < w; i++) {                                      // both diagonals, one column at a time (broad stripe, then the narrow one)
                    int d = Math.round((float) i * h / w), t = Math.max(1, h / 5), n = Math.max(1, h / 10);
                    for (int[] s : new int[][]{{t, 1}, {n, 2}}) {
                        int col = 0xFF000000 | c.get(s[1]);
                        g.fill(x + i, Math.max(y, y + d - s[0] / 2), x + i + 1, Math.min(y + h, y + d + (s[0] + 1) / 2), col);
                        g.fill(x + i, Math.max(y, y + h - d - s[0] / 2), x + i + 1, Math.min(y + h, y + h - d + (s[0] + 1) / 2), col);
                    }
                }
                cross(g, x, y, w, h, x + w / 2, y + h / 2, Math.max(2, h / 3), 0xFF000000 | c.get(1));
                cross(g, x, y, w, h, x + w / 2, y + h / 2, Math.max(1, h / 5), 0xFF000000 | c.get(2));
            }
            default -> {
                g.fill(x, y, x + w, y + h, 0xFF000000 | c.get(0));
                int cx = x + w * 3 / 8, cy = y + h / 2, t = Math.max(2, h / 4);
                cross(g, x, y, w, h, cx, cy, t, 0xFF000000 | c.get(1));
                if (c.size() > 2) cross(g, x, y, w, h, cx, cy, Math.max(1, t / 2), 0xFF000000 | c.get(2));
            }
        }
    }

    private static void cross(GuiGraphics g, int x, int y, int w, int h, int cx, int cy, int t, int argb) {
        g.fill(x, cy - t / 2, x + w, cy - t / 2 + t, argb);
        g.fill(cx - t / 2, y, cx - t / 2 + t, y + h, argb);
    }
}
