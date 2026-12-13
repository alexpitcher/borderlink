package io.github.alexpitcher.borderlink.client.booklet;

import io.github.alexpitcher.borderlink.core.booklet.Booklet;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * The passport booklet: a cover-coloured frame and three pages, Identity, Visas and Travel. Text uses the player's Minecraft language through
 * ordinary translation keys (English fallback). It only displays what the server sent; nothing here decides validity.
 */
final class BookletScreen extends Screen {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);
    private static final int W = 300, H = 196, PAPER = 0xFFF1EBDD, INK = 0xFF1E2430, MUTED = 0xFF6A6F7A, RULE = 0xFFC9BFA8;

    private final Booklet.Snapshot s;
    private int page;                   // 0 identity, 1 visas, 2 travel
    private int scroll;

    BookletScreen(Booklet.Snapshot snapshot) {
        super(Component.translatable("borderlink.booklet.title"));
        this.s = snapshot;
    }

    void showPage(int p) { page = Math.max(0, Math.min(2, p)); scroll = 0; }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    @Override
    protected void init() {
        String[] keys = {"identity", "visas", "travel"};
        for (int i = 0; i < 3; i++) {
            final int p = i;
            addRenderableWidget(Button.builder(Component.translatable("borderlink.booklet.tab." + keys[i]), b -> { page = p; scroll = 0; })
                    .bounds(left() + 14 + i * 92, top() + H - 24, 88, 16).build());
        }
    }

    private static String day(long ms) { return ms == BorderEvent.UNKNOWN_TIME ? "?" : DAY.format(Instant.ofEpochMilli(ms)); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int x = left(), y = top();
        Look nat = s.identity().nationality();
        int cover = 0xFF000000 | nat.colour();
        g.fill(x - 4, y - 4, x + W + 4, y + H + 4, cover);                  // cover edge in the national colour
        g.fill(x, y, x + W, y + H, PAPER);
        g.fill(x + W / 2 - 1, y, x + W / 2 + 1, y + 0, RULE);
        g.drawString(font, title, x + 14, y + 10, INK, false);
        FlagGui.draw(g, nat.flag(), x + W - 14 - 30, y + 8, 30, 20);
        g.fill(x + 14, y + 30, x + W - 14, y + 31, RULE);
        switch (page) {
            case 0 -> identity(g, x, y);
            case 1 -> visas(g, x, y);
            default -> travel(g, x, y);
        }
        super.render(g, mx, my, pt);
    }

    private void identity(GuiGraphics g, int x, int y) {
        var id = s.identity();
        var mc = Minecraft.getInstance();
        if (mc.player != null) net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, mc.player.getSkinTextureLocation(), x + 18, y + 42, 56);
        int tx = x + 90, ty = y + 42;
        g.drawString(font, id.holderName(), tx, ty, INK, false);
        row(g, tx, ty + 16, "borderlink.booklet.nationality", id.nationality().name());
        row(g, tx, ty + 30, "borderlink.booklet.serial", id.serial());
        row(g, tx, ty + 44, "borderlink.booklet.issued", Component.translatable("borderlink.booklet.day", id.issuedDay()).getString());
        row(g, tx, ty + 58, "borderlink.booklet.expires", Component.translatable("borderlink.booklet.day", id.expiresDay()).getString());
        int col = switch (id.status()) { case ACTIVE -> 0xFF1F7A45; case EXPIRED -> 0xFFB7791F; default -> 0xFFB02A2A; };
        Component st = Component.translatable("borderlink.booklet.status." + id.status().name().toLowerCase(java.util.Locale.ROOT));
        int sw = font.width(st) + 12;
        g.fill(tx, ty + 80, tx + sw, ty + 94, col);
        g.drawString(font, st, tx + 6, ty + 83, 0xFFFFFFFF, false);
        if (id.status() == Booklet.DocStatus.ACTIVE) {
            long left = Math.max(0, id.expiresDay() - id.nowDay());
            g.drawString(font, Component.translatable("borderlink.booklet.days_left", left), tx + sw + 8, ty + 83, MUTED, false);
        }
    }

    private void row(GuiGraphics g, int x, int y, String key, String value) {
        g.drawString(font, Component.translatable(key), x, y, MUTED, false);
        g.drawString(font, value, x + 74, y, INK, false);
    }

    private void visas(GuiGraphics g, int x, int y) {
        if (s.visas().isEmpty()) { g.drawString(font, Component.translatable("borderlink.booklet.no_visas"), x + 18, y + 44, MUTED, false); return; }
        int rows = 5, max = Math.max(0, s.visas().size() - rows);
        scroll = Math.min(scroll, max);
        for (int i = 0; i < rows && i + scroll < s.visas().size(); i++) {
            var v = s.visas().get(i + scroll);
            int ry = y + 38 + i * 24;
            FlagGui.draw(g, v.issuer().flag(), x + 16, ry + 2, 24, 16);
            g.drawString(font, Component.translatable("borderlink.booklet.kind." + v.kind()).append(" - " + v.issuer().name()), x + 48, ry, INK, false);
            String entries = v.remaining() < 0 ? Component.translatable("borderlink.booklet.unlimited").getString()
                    : Component.translatable("borderlink.booklet.entries_left", v.remaining()).getString();
            int col = v.status().equals("active") ? 0xFF1F7A45 : v.status().equals("not_yet_valid") ? 0xFFB7791F : 0xFFB02A2A;
            g.drawString(font, Component.translatable("borderlink.booklet.auth." + v.status()), x + 48, ry + 11, col, false);
            g.drawString(font, day(v.validFrom()) + " > " + day(v.validUntil()) + "  " + entries, x + 48 + font.width(Component.translatable("borderlink.booklet.auth." + v.status())) + 8, ry + 11, MUTED, false);
        }
        if (max > 0) g.drawString(font, (scroll + 1) + "/" + (max + 1), x + W - 44, y + 36, MUTED, false);
    }

    private void travel(GuiGraphics g, int x, int y) {
        var st = s.stats();
        g.drawString(font, Component.translatable("borderlink.booklet.stats", st.entries(), st.departures(), st.countries()), x + 18, y + 36, MUTED, false);
        if (s.stamps().isEmpty()) { g.drawString(font, Component.translatable("borderlink.booklet.no_stamps"), x + 18, y + 56, MUTED, false); return; }
        int rows = 5, max = Math.max(0, s.stamps().size() - rows);
        scroll = Math.min(scroll, max);
        for (int i = 0; i < rows && i + scroll < s.stamps().size(); i++) {
            var sm = s.stamps().get(i + scroll);
            int ry = y + 50 + i * 24;
            g.fill(x + 14, ry - 2, x + W - 14, ry + 20, (i & 1) == 0 ? 0x14000000 : 0x00000000);
            FlagGui.draw(g, sm.country().flag(), x + 18, ry + 2, 24, 16);
            Component what = Component.translatable(sm.entry() ? "borderlink.booklet.entry" : "borderlink.booklet.departure");
            g.drawString(font, what.copy().append(" - " + sm.country().name()), x + 50, ry, sm.entry() ? 0xFF1F7A45 : 0xFF2B5C9E, false);
            String when = sm.epochMillis() == BorderEvent.UNKNOWN_TIME ? Component.translatable("borderlink.booklet.date_unknown").getString() : STAMP.format(Instant.ofEpochMilli(sm.epochMillis()));
            g.drawString(font, sm.checkpoint() + "  " + when, x + 50, ry + 10, MUTED, false);
        }
        if (max > 0) g.drawString(font, (scroll + 1) + "/" + (max + 1), x + W - 44, y + 36, MUTED, false);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Math.max(0, scroll - (int) Math.signum(delta));
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
