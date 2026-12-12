package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * A searchable grid of cards: "Add a country" lists the country presets, and "which country is on the other side?" lists the
 * countries. Picking a card closes the picker and reports its id; Escape just returns to the dashboard.
 */
final class PickerScreen extends Screen {

    record Card(String id, Component title, Component subtitle, Flag flag, int colour, boolean enabled) {}

    private static final int CARD_W = 200, CARD_H = 42, GAP = 6;

    private final Screen parent;
    private final Component subtitle;
    private final List<Card> cards;
    private final Component emptyText;
    private final Consumer<String> onPick;
    private EditBox search;
    private double scroll;
    private int px, py, pw, ph;

    PickerScreen(Screen parent, Component title, Component subtitle, List<Card> cards, Component emptyText, Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.subtitle = subtitle;
        this.cards = cards;
        this.emptyText = emptyText;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 24, 520);
        ph = Math.min(height - 24, 300);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        search = new EditBox(font, px + 10, py + 38, pw - 20, 16, Component.translatable("borderlink.dash.search"));
        search.setHint(Component.translatable("borderlink.dash.search").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setResponder(s -> scroll = 0);
        addRenderableWidget(search);
        setInitialFocus(search);
    }

    private List<Card> visible() {
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return cards;
        List<Card> out = new ArrayList<>();
        for (Card c : cards) if (c.title().getString().toLowerCase(Locale.ROOT).contains(q) || c.subtitle().getString().toLowerCase(Locale.ROOT).contains(q)) out.add(c);
        return out;
    }

    private int columns() { return Math.max(1, (pw - 20 + GAP) / (CARD_W + GAP)); }

    private int gridTop() { return py + 60; }

    private int gridBottom() { return py + ph - 8; }

    private int[] cardRect(int index) {
        int cols = columns();
        int gridW = cols * CARD_W + (cols - 1) * GAP;
        int x = px + (pw - gridW) / 2 + (index % cols) * (CARD_W + GAP);
        int y = gridTop() + (index / cols) * (CARD_H + GAP) - (int) scroll;
        return new int[]{x, y, CARD_W, CARD_H};
    }

    private double maxScroll(int count) {
        int rows = (count + columns() - 1) / columns();
        return Math.max(0, rows * (CARD_H + GAP) - (gridBottom() - gridTop()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        parent.render(g, -1, -1, pt);
        g.flush();          // the parent's text is batched separately from its fills; send it now so it cannot draw over this screen
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);   // text is depth-tested above fills drawn at the same depth, so lift this whole screen over its parent
        g.fill(0, 0, width, height, 0x99000000);
        g.fill(px, py, px + pw, py + ph, Palette.PANEL);
        g.renderOutline(px, py, pw, ph, Palette.PANEL_EDGE);
        g.drawString(font, title, px + 10, py + 8, Palette.TEXT, true);
        g.drawString(font, subtitle, px + 10, py + 22, Palette.TEXT_DIM, false);
        super.render(g, mx, my, pt);

        List<Card> shown = visible();
        scroll = Math.max(0, Math.min(scroll, maxScroll(shown.size())));
        g.enableScissor(px, gridTop(), px + pw, gridBottom());
        for (int i = 0; i < shown.size(); i++) {
            Card c = shown.get(i);
            int[] r = cardRect(i);
            if (r[1] + r[3] < gridTop() || r[1] > gridBottom()) continue;
            boolean hover = c.enabled() && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] && my >= gridTop() && my < gridBottom();
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? 0xFF26303B : 0xFF1B2229);
            g.renderOutline(r[0], r[1], r[2], r[3], hover ? Palette.ACCENT : Palette.PANEL_EDGE);
            FlagRenderer.draw(g, c.flag(), r[0] + 8, r[1] + 10, 30, 20);
            int tint = c.enabled() ? Palette.TEXT : Palette.TEXT_DIM;
            g.drawString(font, font.plainSubstrByWidth(c.title().getString(), r[2] - 52), r[0] + 46, r[1] + 6, tint, false);
            int ly = r[1] + 17;
            for (var line : font.split(c.subtitle(), r[2] - 52)) {          // wrap rather than cut: the where and the why both matter
                if (ly > r[1] + r[3] - 9) break;
                g.drawString(font, line, r[0] + 46, ly, Palette.TEXT_DIM, false);
                ly += 10;
            }
        }
        g.disableScissor();
        if (shown.isEmpty()) g.drawCenteredString(font, emptyText, px + pw / 2, gridTop() + 20, Palette.TEXT_DIM);
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0 || my < gridTop() || my >= gridBottom()) return false;
        List<Card> shown = visible();
        for (int i = 0; i < shown.size(); i++) {
            int[] r = cardRect(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                if (shown.get(i).enabled()) pick(shown.get(i));
                return true;
            }
        }
        return false;
    }

    private void pick(Card c) {
        minecraft.setScreen(parent);
        onPick.accept(c.id());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Math.max(0, Math.min(maxScroll(visible().size()), scroll - delta * 24));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            for (Card c : visible()) if (c.enabled()) { pick(c); return true; }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
