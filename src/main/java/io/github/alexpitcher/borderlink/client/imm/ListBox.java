package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** A scrolling list of one-line rows with hover/selection, an empty-state message and a scroll bar. Draws and hit-tests only; holds no authority. */
final class ListBox<T> {

    static final int ROW_H = 12;

    final List<T> rows = new ArrayList<>();
    int x, y, w, h, selected = -1, scroll;
    Function<T, Component> text = r -> Component.literal(String.valueOf(r));
    ToIntFunction<T> colour = r -> Palette.TEXT;
    Component empty = Component.empty();
    Component title;

    ListBox<T> title(Component t) { title = t; return this; }

    void bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; clamp(); }

    private int top() { return title == null ? 0 : 12; }

    int capacity() { return Math.max(1, (h - top()) / ROW_H); }

    void set(List<T> next) {
        rows.clear();
        rows.addAll(next);
        if (selected >= rows.size()) selected = rows.isEmpty() ? -1 : rows.size() - 1;
        clamp();
    }

    private void clamp() { scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - capacity()))); }

    T selectedRow() { return selected >= 0 && selected < rows.size() ? rows.get(selected) : null; }

    boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    /** @return true if a row was clicked (and is now selected) */
    boolean click(double mx, double my) {
        if (!contains(mx, my) || my < y + top()) return false;
        int i = scroll + (int) ((my - y - top()) / ROW_H);
        if (i < 0 || i >= rows.size()) return false;
        selected = i;
        return true;
    }

    boolean wheel(double mx, double my, double delta) {
        if (!contains(mx, my)) return false;
        scroll -= (int) Math.signum(delta);
        clamp();
        return true;
    }

    void render(GuiGraphics g, Font font, int mx, int my) {
        g.fill(x, y, x + w, y + h, Palette.MAP_BG);
        if (title != null) {
            g.fill(x, y, x + w, y + top(), 0xFF1B2430);
            g.drawString(font, Fmt.clip(font, title, w - 6), x + 3, y + 2, Palette.TEXT_DIM, false);
        }
        int cap = capacity();
        for (int r = 0; r < cap && scroll + r < rows.size(); r++) {
            int i = scroll + r, ry = y + top() + r * ROW_H;
            if (i == selected) g.fill(x, ry, x + w, ry + ROW_H, Palette.ROW_SELECTED);
            else if (contains(mx, my) && my >= ry && my < ry + ROW_H) g.fill(x, ry, x + w, ry + ROW_H, Palette.ROW_HOVER);
            else if (i % 2 == 1) g.fill(x, ry, x + w, ry + ROW_H, 0x0CFFFFFF);
            g.drawString(font, Fmt.clip(font, text.apply(rows.get(i)), w - 10), x + 3, ry + 2, colour.applyAsInt(rows.get(i)), false);
        }
        if (rows.isEmpty()) g.drawCenteredString(font, Fmt.clip(font, empty, w - 8), x + w / 2, y + top() + 10, Palette.TEXT_DIM);
        if (rows.size() > cap) {
            int barH = Math.max(8, (h - top()) * cap / rows.size()), barY = y + top() + (h - top() - barH) * scroll / Math.max(1, rows.size() - cap);
            g.fill(x + w - 3, barY, x + w - 1, barY + barH, 0x66FFFFFF);
        }
        g.renderOutline(x, y, w, h, Palette.PANEL_EDGE);
    }
}
