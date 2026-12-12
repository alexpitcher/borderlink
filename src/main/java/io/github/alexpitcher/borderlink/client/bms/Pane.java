package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import net.minecraft.client.gui.GuiGraphics;

/** One tab of the BMS screen. Panes keep their state across window resizes; {@link #init} only rebuilds the widgets. */
abstract class Pane {

    final BmsScreen s;
    int x, y, w, h;

    Pane(BmsScreen s) { this.s = s; }

    /** Lay out inside the rectangle and create widgets through {@link BmsScreen#add}. */
    void init(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }

    /** The tab was shown: ask the server for what it needs. */
    abstract void onOpen();

    /** @return true if the response belonged to this pane */
    abstract boolean onResponse(BmsResponse r);

    abstract void render(GuiGraphics g, int mx, int my);

    boolean mouseClicked(double mx, double my, int button) { return false; }

    void tick() {}

    /** The table this pane shows, if any (used to click rows the way a player does, e.g. from the dev showcase). */
    Table<?> table() { return null; }
}
