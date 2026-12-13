package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** A simple read-only table: header, rows that fit the height (the server is asked for exactly that many), hover and selection. */
final class Table<T> {

    record Col<T>(String titleKey, float weight, Function<T, Component> text, ToIntFunction<T> colour) {
        static <T> Col<T> of(String titleKey, float weight, Function<T, Component> text) { return new Col<>(titleKey, weight, text, r -> Palette.TEXT); }
    }

    static final int ROW_H = 12, HEAD_H = 12;

    final List<Col<T>> cols = new ArrayList<>();
    List<T> rows = List.of();
    int x, y, w, h, selected = -1;
    /** Optional per-row decoration drawn at the start of the first column (e.g. a face); reserves {@code leadWidth} pixels. */
    String emptyKey = "borderlink.bms.empty";
    Decorator<T> lead;
    int leadWidth;

    interface Decorator<T> { void draw(GuiGraphics g, T row, int x, int y, int size); }

    void bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }

    /** How many rows fit. */
    int capacity() { return Math.max(1, (h - HEAD_H) / ROW_H); }

    void set(List<T> rows) {
        this.rows = rows;
        if (selected >= rows.size()) selected = -1;
    }

    T selectedRow() { return selected >= 0 && selected < rows.size() ? rows.get(selected) : null; }

    /** @return the index of the row at the point, or -1 */
    int rowAt(double mx, double my) {
        if (mx < x || mx >= x + w || my < y + HEAD_H) return -1;
        int i = (int) ((my - y - HEAD_H) / ROW_H);
        return i >= 0 && i < rows.size() && i < capacity() ? i : -1;
    }

    boolean click(double mx, double my) {
        int i = rowAt(mx, my);
        if (i < 0) return false;
        selected = i == selected ? -1 : i;
        return true;
    }

    void render(GuiGraphics g, Font font, int mx, int my) {
        g.fill(x, y, x + w, y + h, Palette.MAP_BG);
        g.fill(x, y, x + w, y + HEAD_H, 0xFF1B2430);
        float total = 0;
        for (Col<T> c : cols) total += c.weight();
        int cx = x + 2;
        int[] xs = new int[cols.size() + 1];
        int[] ws = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            xs[i] = cx;
            ws[i] = Math.round((w - 4) * cols.get(i).weight() / total);
            cx += ws[i];
        }
        for (int i = 0; i < cols.size(); i++) {
            int pad = i == 0 ? leadWidth : 0;
            g.drawString(font, Fmt.clip(font, Component.translatable(cols.get(i).titleKey()), ws[i] - 4 - pad), xs[i] + pad, y + 2, Palette.TEXT_DIM, false);
        }
        int hover = rowAt(mx, my);
        for (int r = 0; r < rows.size() && r < capacity(); r++) {
            int ry = y + HEAD_H + r * ROW_H;
            if (r % 2 == 1) g.fill(x, ry, x + w, ry + ROW_H, 0x0CFFFFFF);
            if (r == selected) g.fill(x, ry, x + w, ry + ROW_H, Palette.ROW_SELECTED);
            else if (r == hover) g.fill(x, ry, x + w, ry + ROW_H, Palette.ROW_HOVER);
            T row = rows.get(r);
            for (int i = 0; i < cols.size(); i++) {
                int pad = i == 0 ? leadWidth : 0;
                if (i == 0 && lead != null) lead.draw(g, row, xs[0], ry + 2, 8);
                Component text = cols.get(i).text().apply(row);
                g.drawString(font, Fmt.clip(font, text, ws[i] - 4 - pad), xs[i] + pad, ry + 2, cols.get(i).colour().applyAsInt(row), false);
            }
        }
        if (rows.isEmpty()) g.drawCenteredString(font, Component.translatable(emptyKey), x + w / 2, y + HEAD_H + 14, Palette.TEXT_DIM);
        g.renderOutline(x, y, w, h, Palette.PANEL_EDGE);
    }
}
