package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** The labelled coordinate grid, in block X/Z. The only layer that is always meaningful, with or without terrain or MTR. */
final class GridLayer implements MapLayer {
    @Override public String id() { return "grid"; }
    @Override public String nameKey() { return "borderlink.dash.layer.grid"; }
    @Override public int swatch() { return 0xFF8C96A3; }
    @Override public boolean defaultOn() { return true; }

    @Override
    public void render(GuiGraphics g, MapView view, String dimension) {
        Font font = Minecraft.getInstance().font;
        long step = view.gridStep(48);
        int x0 = view.viewX(), y0 = view.viewY(), x1 = x0 + view.viewWidth(), y1 = y0 + view.viewHeight();
        long minX = (long) Math.floor(view.toWorldX(x0) / step) * step, maxX = (long) Math.ceil(view.toWorldX(x1) / step) * step;
        long minZ = (long) Math.floor(view.toWorldZ(y0) / step) * step, maxZ = (long) Math.ceil(view.toWorldZ(y1) / step) * step;
        int guard = 0;
        for (long wx = minX; wx <= maxX && guard++ < 400; wx += step) {
            int sx = (int) Math.round(view.toScreenX(wx));
            g.fill(sx, y0, sx + 1, y1, wx == 0 ? Palette.GRID_MAJOR : Palette.GRID);
            g.drawString(font, Long.toString(wx), sx + 2, y0 + 2, Palette.TEXT_DIM, false);
        }
        guard = 0;
        for (long wz = minZ; wz <= maxZ && guard++ < 400; wz += step) {
            int sy = (int) Math.round(view.toScreenY(wz));
            g.fill(x0, sy, x1, sy + 1, wz == 0 ? Palette.GRID_MAJOR : Palette.GRID);
            g.drawString(font, Long.toString(wz), x0 + 2, sy + 2, Palette.TEXT_DIM, false);
        }
    }
}
