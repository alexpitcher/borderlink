package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DraftMap.Conflict;
import io.github.alexpitcher.borderlink.core.dashboard.DraftMap.ConflictKind;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shown when someone else saved while an administrator had unsaved edits and some of those edits no longer fit. Every such
 * edit is listed with both versions; the administrator keeps theirs (applied over the new map, if it is allowed there) or
 * takes the server's. Nothing is dropped without being listed.
 */
final class ConflictScreen extends Screen {

    private static final int ROW_H = 46;

    private final Screen parent;
    private final DashboardModel model;
    private final Runnable onChanged;
    private String error = "";
    private int px, py, pw, ph;
    private double scroll;
    private final List<Button> rowButtons = new ArrayList<>();

    ConflictScreen(Screen parent, DashboardModel model, Runnable onChanged) {
        super(Component.translatable("borderlink.dash.conflict.title"));
        this.parent = parent;
        this.model = model;
        this.onChanged = onChanged;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 440);
        ph = Math.min(height - 16, 250);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.conflict.later"), b -> onClose()).bounds(px + pw - 100, py + ph - 24, 90, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.conflict.all_theirs"), b -> { for (Conflict c : model.conflicts()) model.useTheirs(c.id()); finishIfDone(); })
                .bounds(px + 10, py + ph - 24, 120, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.conflict.all_mine"), b -> { keepAll(); })
                .bounds(px + 134, py + ph - 24, 120, 18).build());
    }

    private void keepAll() {
        error = "";
        for (Conflict c : model.conflicts()) {
            var bad = model.keepMine(c.id());
            if (bad.isPresent()) error = Component.translatable("borderlink.dash.err." + bad.get().rejection().name().toLowerCase(Locale.ROOT), bad.get().detail()).getString();
        }
        finishIfDone();
    }

    private void finishIfDone() {
        onChanged.run();
        if (model.conflicts().isEmpty()) minecraft.setScreen(parent);
    }

    private int top() { return py + 30; }

    private int bottom() { return py + ph - 30; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0 || my < top() || my >= bottom()) return false;
        List<Conflict> cs = model.conflicts();
        int y = top() - (int) scroll;
        for (Conflict c : cs) {
            int by = y + ROW_H - 18;
            if (my >= by && my < by + 14) {
                if (mx >= px + pw - 10 - 150 && mx < px + pw - 10 - 76) { error = ""; var bad = model.keepMine(c.id());
                    if (bad.isPresent()) error = Component.translatable("borderlink.dash.err." + bad.get().rejection().name().toLowerCase(Locale.ROOT), bad.get().detail()).getString();
                    finishIfDone(); return true; }
                if (mx >= px + pw - 10 - 72 && mx < px + pw - 10) { error = ""; model.useTheirs(c.id()); finishIfDone(); return true; }
            }
            y += ROW_H;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double max = Math.max(0, model.conflicts().size() * ROW_H - (bottom() - top()));
        scroll = Math.max(0, Math.min(max, scroll - delta * 20));
        return true;
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }

    private static String size(Rect r) { return r == null ? "—" : r.width() + "×" + r.depth() + " @ " + r.minX() + ", " + r.minZ(); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        parent.render(g, -1, -1, delta);
        g.flush();          // the parent's text is batched separately from its fills; send it now so it cannot draw over this screen
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);   // text is depth-tested above fills drawn at the same depth, so lift this whole screen over its parent
        g.fill(0, 0, width, height, 0xAA000000);
        g.fill(px, py, px + pw, py + ph, Palette.PANEL);
        g.renderOutline(px, py, pw, ph, Palette.PANEL_EDGE);
        g.drawString(font, title, px + 10, py + 8, Palette.TEXT, true);
        g.drawString(font, Component.translatable("borderlink.dash.conflict.explain"), px + 10, py + 19, Palette.TEXT_DIM, false);
        List<Conflict> cs = model.conflicts();
        g.enableScissor(px + 1, top(), px + pw - 1, bottom());
        int y = top() - (int) scroll;
        for (Conflict c : cs) {
            g.fill(px + 8, y, px + pw - 8, y + ROW_H - 3, 0xFF1B2229);
            int colour = model.country(c.countryId()).map(i -> Palette.opaque(i.colour())).orElse(0xFF888888);
            g.fill(px + 8, y, px + 11, y + ROW_H - 3, colour);
            String who = model.country(c.countryId()).map(i -> i.name()).orElse(c.countryId());
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("borderlink.dash.conflict.kind." + c.kind().name().toLowerCase(Locale.ROOT), who).getString(), pw - 36), px + 16, y + 4, Palette.TEXT, false);
            g.drawString(font, Component.translatable("borderlink.dash.conflict.mine", c.kind() == ConflictKind.I_REMOVED ? Component.translatable("borderlink.dash.conflict.removed").getString() : size(c.mine())), px + 16, y + 15, Palette.ACCENT, false);
            g.drawString(font, Component.translatable("borderlink.dash.conflict.theirs", c.theirs() == null ? (c.isNew() ? Component.translatable("borderlink.dash.conflict.blocked").getString() : Component.translatable("borderlink.dash.conflict.removed").getString()) : size(c.theirs())), px + 16, y + 25, Palette.TEXT_DIM, false);
            int by = y + ROW_H - 18;
            drawButton(g, px + pw - 10 - 150, by, 74, Component.translatable("borderlink.dash.conflict.keep_mine"), mx, my, Palette.OK);
            drawButton(g, px + pw - 10 - 72, by, 72, Component.translatable("borderlink.dash.conflict.use_theirs"), mx, my, Palette.TEXT);
            y += ROW_H;
        }
        g.disableScissor();
        if (!error.isEmpty()) g.drawString(font, font.plainSubstrByWidth(error, pw - 20), px + 10, py + ph - 38, Palette.BAD, false);
        super.render(g, mx, my, delta);
        g.pose().popPose();
    }

    private void drawButton(GuiGraphics g, int x, int y, int w, Component text, int mx, int my, int colour) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14 && my >= top() && my < bottom();
        g.fill(x, y, x + w, y + 14, hover ? 0xFF3A4654 : 0xFF2B333D);
        g.drawCenteredString(font, text, x + w / 2, y + 3, colour);
    }
}
