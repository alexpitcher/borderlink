package io.github.alexpitcher.borderlink.client.pass;

import io.github.alexpitcher.borderlink.client.TerminalText;
import io.github.alexpitcher.borderlink.client.dashboard.FlagRenderer;
import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The passport booklet: opened by right-clicking a passport. It looks like a document, not a dashboard: a cover-coloured binding with
 * visible page edges, two cream pages, edge tabs, the issuing country's colours and flag, the holder's own skin as the portrait.
 * Everything shown is the server's answer for the player's own passport; nothing is read from the item. Drawn in a fixed logical
 * space at one logical pixel per GUI pixel, so the player's GUI scale sets its size; it is only shrunk when the window is too small to hold it whole.
 */
public final class PassportScreen extends Screen {

    static final int BW = 372, BH = 226;                     // logical size of the whole book
    static final int PAGE_X = 10, PAGE_Y = 10, PW = 168, PH = 190, GUTTER = 8;
    private static final int PAPER = 0xFFF3EAD3, PAPER_EDGE = 0xFFD9CCA9, INK = 0xFF2B2418, INK_DIM = 0xFF7A6D55;

    private enum Tab { IDENTITY, VISAS, TRAVEL, STATS, SETTINGS }

    private record Hot(int x, int y, int w, int h, Runnable action, String tip, String id) {
        Hot(int x, int y, int w, int h, Runnable action, String tip) { this(x, y, w, h, action, tip, ""); }
    }

    /** For the dev showcase and tests: press the control with this id as last drawn ({@code tab:<name>}, {@code stamp:<n>}, a translation key). */
    public boolean press(String id) {
        for (Hot h : hot) if (h.id.equals(id)) { h.action.run(); return true; }
        return false;
    }

    private static String idOf(Component c) { return c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : ""; }

    public boolean hasReceipt() { return receipt != null; }

    public String tabName() { return tab.name(); }

    private CompoundTag view;
    private CompoundTag receipt;
    private Tab tab = Tab.IDENTITY;
    private int authPage, visitedPage;
    private Component status = Component.empty();
    private int statusColour = INK_DIM;
    private long statusUntil;
    private final List<Hot> hot = new ArrayList<>();
    private float scale = 1;
    private int ox, oy;
    private String tip;

    PassportScreen(CompoundTag view) {
        super(Component.translatable("borderlink.pass.book.title"));
        this.view = view;
    }

    // ------------------------------------------------------------------ data

    void onView(CompoundTag v) {
        String type = v.getString("type");
        if (type.equals("book")) { view = v; receipt = null; }
        else if (type.equals("travel")) view.put("travel", v.getCompound("travel"));
        else if (type.equals("receipt")) receipt = v.getCompound("stamp");
    }

    void onAck(CompoundTag t) {
        status = Component.translatable(t.getString("key"), PassUi.args(t, "args"));
        statusColour = t.getBoolean("ok") ? PassUi.OK : PassUi.BAD;
        statusUntil = System.currentTimeMillis() + 6000;
    }

    private CompoundTag passport() { return view.getCompound("passport"); }

    private CompoundTag country() { return passport().getCompound("country"); }

    private UUID passportId() { return passport().getUUID("id"); }

    private CompoundTag args() { CompoundTag t = new CompoundTag(); t.putUUID("passport", passportId()); return t; }

    private int cover() {
        CompoundTag c = country();
        return PassUi.argb(c.contains("cover_colour") ? c.getInt("cover_colour") : c.getInt("colour"));
    }

    // ------------------------------------------------------------------ language: the document is printed in its issuer's language, the player's own language beside it

    private String issuerLang() {
        var l = country().getList("langs", Tag.TAG_STRING);
        String first = l.isEmpty() ? "en" : l.getString(0).toLowerCase(Locale.ROOT);
        return switch (first) { case "en" -> "en_us"; case "fr" -> "fr_fr"; case "de" -> "de_de"; default -> first + "_" + first; };
    }

    /** Label printed as "Issuer-language / your language" (just one when they are the same). */
    private Component doc(String key) {
        String mine = Minecraft.getInstance().options.languageCode.toLowerCase(Locale.ROOT);
        String theirs = TerminalText.INSTANCE.translate(issuerLang(), key, List.of());
        String yours = Component.translatable(key).getString();
        return Component.literal(issuerLang().equals(mine) || theirs.equals(yours) ? yours : theirs + " / " + yours);
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        scale = io.github.alexpitcher.borderlink.client.ScreenLayout.guiFitScale(width, height, BW, BH, 0.96f, 0.94f);
        ox = Math.round((width - BW * scale) / 2f);
        oy = Math.round((height - BH * scale) / 2f);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() { PassClient.send("close", new CompoundTag()); PassClient.finished(this); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 263) { flip(-1); return true; }   // left
        if (key == 262) { flip(1); return true; }    // right
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) { flip(delta > 0 ? -1 : 1); return true; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        double lx = (mx - ox) / scale, ly = (my - oy) / scale;
        for (int i = hot.size() - 1; i >= 0; i--) {
            Hot h = hot.get(i);
            if (lx >= h.x && lx < h.x + h.w && ly >= h.y && ly < h.y + h.h) { h.action.run(); return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void flip(int d) {
        switch (tab) {
            case VISAS -> authPage = Math.max(0, Math.min(maxAuthPage(), authPage + d));
            case TRAVEL -> travelPage(d);
            case STATS -> visitedPage = Math.max(0, Math.min(maxVisitedPage(), visitedPage + d));
            default -> { }
        }
    }

    private int maxAuthPage() { return Math.max(0, (view.getList("auths", Tag.TAG_COMPOUND).size() - 1) / 8); }

    private int maxVisitedPage() { return Math.max(0, (view.getCompound("stats").getList("visited", Tag.TAG_COMPOUND).size() - 1) / 9); }

    private void travelPage(int d) {
        CompoundTag t = view.getCompound("travel");
        int per = 6, off = t.getInt("offset") + d * per;
        if (off < 0 || off >= Math.max(1, t.getInt("total"))) return;
        requestTravel(off, t.getInt("filter"));
    }

    private void requestTravel(int offset, int filter) {
        CompoundTag a = args();
        a.putInt("offset", offset);
        a.putInt("filter", filter);
        PassClient.send("travel", a);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        hot.clear();
        tip = null;
        int lmx = (int) ((mx - ox) / scale), lmy = (int) ((my - oy) / scale);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0);
        pose.scale(scale, scale, 1);
        drawBook(g, lmx, lmy);
        pose.popPose();
        if (tip != null) g.renderTooltip(font, Component.literal(tip), mx, my);
    }

    private void drawBook(GuiGraphics g, int mx, int my) {
        int cover = cover(), dark = PassUi.mix(cover, 0xFF000000, 0.35f), light = PassUi.mix(cover, 0xFFFFFFFF, 0.25f);
        // cover and its shadow
        g.fill(4, 6, BW, BH + 2, 0x55000000);
        PassUi.panel(g, 0, 0, BW - 14, BH, cover, dark);
        g.fill(2, 2, BW - 16, 3, light);
        // page edges: several offset sheets show under the open pages
        for (int i = 3; i >= 1; i--) g.fill(PAGE_X + i, PAGE_Y + i, PAGE_X + 2 * PW + GUTTER + i, PAGE_Y + PH + i, i % 2 == 0 ? PAPER_EDGE : 0xFFE6DAB9);
        g.fill(PAGE_X, PAGE_Y, PAGE_X + PW, PAGE_Y + PH, PAPER);
        g.fill(PAGE_X + PW + GUTTER, PAGE_Y, PAGE_X + 2 * PW + GUTTER, PAGE_Y + PH, PAPER);
        // the gutter: the fold, shaded
        int gx = PAGE_X + PW;
        for (int i = 0; i < GUTTER; i++) g.fill(gx + i, PAGE_Y, gx + i + 1, PAGE_Y + PH, PassUi.mix(PAPER, 0xFF8A7A55, 0.35f * (1 - Math.abs(i - GUTTER / 2f) / (GUTTER / 2f))));
        tabs(g, mx, my, cover, dark);
        CompoundTag p = passport();
        String st = p.getString("status");
        switch (tab) {
            case IDENTITY -> identity(g, mx, my, p, st);
            case VISAS -> visas(g, mx, my);
            case TRAVEL -> travel(g, mx, my);
            case STATS -> stats(g, mx, my);
            case SETTINGS -> settings(g, mx, my);
        }
        if (System.currentTimeMillis() < statusUntil) {
            int w = font.width(status) + 12;
            PassUi.panel(g, PAGE_X + PW + GUTTER + (PW - w) / 2, PAGE_Y + PH - 18, w, 14, 0xFFFFFFF0, statusColour);
            g.drawString(font, status, PAGE_X + PW + GUTTER + (PW - w) / 2 + 6, PAGE_Y + PH - 14, statusColour, false);
        }
        // the embossed code on the spine area
        g.drawString(font, PassUi.clip(font, Component.literal(country().getString("code") + " · " + p.getString("serial")), 140), 12, BH - 12, PassUi.ink(cover) & 0x99FFFFFF | 0x99000000, false);
    }

    private void tabs(GuiGraphics g, int mx, int my, int cover, int dark) {
        Tab[] all = Tab.values();
        int x = BW - 16, y = 22;
        for (Tab t : all) {
            boolean sel = t == tab;
            int w = sel ? 24 : 20, h = 36;
            int fill = sel ? PAPER : PassUi.mix(cover, 0xFFFFFFFF, 0.15f);
            PassUi.panel(g, x, y, w, h, fill, dark);
            Component label = Component.translatable("borderlink.pass.tab." + t.name().toLowerCase(Locale.ROOT));
            // the label would have to run sideways, so a tab carries a pictogram and the name as its tooltip
            TabIcons.draw(g, t.name().toLowerCase(Locale.ROOT), x + (w - TabIcons.SIZE) / 2, y + (h - TabIcons.SIZE) / 2, sel ? INK : PassUi.ink(fill));
            hot.add(new Hot(x, y, w, h, () -> { tab = t; receipt = null; }, label.getString(), "tab:" + t.name().toLowerCase(Locale.ROOT)));
            if (mx >= x && mx < x + w && my >= y && my < y + h) tip = label.getString();
            y += h + 4;
        }
    }

    private void text(GuiGraphics g, Component c, int x, int y, int colour) { g.drawString(font, c, x, y, colour, false); }

    /** A small caption (the bilingual field names are long): shrunk to fit its width, never past it. */
    private void label(GuiGraphics g, Component c, int x, int y, int w, int colour) {
        int tw = font.width(c);
        if (tw <= w) { g.drawString(font, c, x, y, colour, false); return; }
        float s = Math.max(0.5f, (float) w / tw);
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - s) * 4, 0);
        g.pose().scale(s, s, 1);
        g.drawString(font, PassUi.clip(font, c, (int) (w / s)), 0, 0, colour, false);
        g.pose().popPose();
    }

    private void clipped(GuiGraphics g, Component c, int x, int y, int w, int colour) { g.drawString(font, PassUi.clip(font, c, w), x, y, colour, false); }

    private void wrapped(GuiGraphics g, Component c, int x, int y, int w, int colour, int maxLines) {
        int n = 0;
        for (var line : PassUi.wrap(font, c, w)) {
            if (n++ >= maxLines) break;
            g.drawString(font, line, x, y, colour, false);
            y += 9;
        }
    }

    private void header(GuiGraphics g, int px, Component title) {
        int cover = cover();
        FlagRenderer.draw(g, flag(), px + 8, PAGE_Y + 8, 22, 14);
        g.drawString(font, PassUi.clip(font, title, PW - 44), px + 36, PAGE_Y + 8, INK, false);
        String subtitle = country().contains("issuer_title") && !country().getString("issuer_title").isEmpty()
                ? country().getString("issuer_title") : country().getString("name");
        g.drawString(font, PassUi.clip(font, Component.literal(subtitle), PW - 44), px + 36, PAGE_Y + 17, cover == 0 ? INK_DIM : PassUi.mix(cover, 0xFF000000, 0.3f), false);
        g.fill(px + 8, PAGE_Y + 28, px + PW - 8, PAGE_Y + 29, cover);
    }

    private Flag flag() {
        try {
            int[] c = country().getIntArray("flag");
            List<Integer> l = new ArrayList<>();
            for (int v : c) l.add(v & 0xFFFFFF);
            return new Flag(Flag.Pattern.valueOf(country().getString("pattern")), l);
        } catch (RuntimeException e) {
            return Flag.solid(country().getInt("colour") & 0xFFFFFF);
        }
    }

    private Component button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, Component label, boolean active, Runnable action) {
        boolean over = active && mx >= x && mx < x + w && my >= y && my < y + h;
        int fill = !active ? 0xFFE4DAC0 : over ? PassUi.mix(cover(), 0xFFFFFFFF, 0.2f) : cover();
        PassUi.panel(g, x, y, w, h, fill, PassUi.mix(cover(), 0xFF000000, 0.4f));
        int ink = active ? PassUi.ink(fill) : INK_DIM;
        g.drawString(font, PassUi.clip(font, label, w - 6), x + (w - Math.min(w - 6, font.width(label))) / 2, y + (h - 8) / 2 + 1, ink, false);
        if (active) hot.add(new Hot(x, y, w, h, action, null, idOf(label)));
        return label;
    }

    private void chip(GuiGraphics g, int x, int y, Component label, int colour) {
        int w = font.width(label) + 8;
        PassUi.panel(g, x, y, w, 12, PassUi.mix(colour, 0xFFFFFFFF, 0.82f), colour);
        g.drawString(font, label, x + 4, y + 2, colour, false);
    }

    // ---- identity

    private void identity(GuiGraphics g, int mx, int my, CompoundTag p, String st) {
        int lx = PAGE_X, rx = PAGE_X + PW + GUTTER;
        header(g, lx, doc("borderlink.pass.f.passport"));
        // portrait: the holder's own skin
        int fx = lx + 12, fy = PAGE_Y + 40;
        PassUi.panel(g, fx - 3, fy - 3, 62, 62, 0xFFFBF6E7, INK_DIM);
        var player = Minecraft.getInstance().player;
        if (player != null) net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, player.getSkinTextureLocation(), fx, fy, 56);
        // identity block beside it
        int bx = lx + 80;
        label(g, doc("borderlink.pass.f.holder"), bx, fy - 1, PW - 88, INK_DIM);
        clipped(g, Component.literal(p.getString("holder")), bx, fy + 9, PW - 88, INK);
        label(g, doc("borderlink.pass.f.nationality"), bx, fy + 24, PW - 88, INK_DIM);
        clipped(g, Component.literal(country().getString("demonym")), bx, fy + 34, PW - 88, INK);
        label(g, doc("borderlink.pass.f.number"), bx, fy + 49, PW - 88, INK_DIM);
        clipped(g, Component.literal(p.getString("serial")), bx, fy + 59, PW - 88, INK);
        // machine-readable-style lines: printed from the same fields, purely decorative
        String mrz1 = ("P<" + country().getString("code") + p.getString("holder").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "<") + "<<<<<<<<<<<<<<<<<<<<<<<<<").substring(0, 28);
        String mrz2 = (p.getString("serial").replaceAll("[^A-Za-z0-9]", "<").toUpperCase(Locale.ROOT) + "<<<<<<<<<<<<<<<<<<<<<<<<<<<<<").substring(0, 28);
        PassUi.panel(g, lx + 8, PAGE_Y + PH - 40, PW - 16, 26, 0xFFFBF6E7, PAPER_EDGE);
        g.pose().pushPose();
        g.pose().translate(lx + 12, PAGE_Y + PH - 36, 0);
        g.pose().scale(0.7f, 0.7f, 1);
        g.drawString(font, mrz1, 0, 0, INK_DIM, false);
        g.drawString(font, mrz2, 0, 12, INK_DIM, false);
        g.pose().popPose();
        // the verdict, as a stamp across the page
        verdict(g, lx + PW / 2, PAGE_Y + 118, st);

        // right page
        header(g, rx, doc("borderlink.pass.f.document"));
        int y = PAGE_Y + 36;
        y = field(g, rx, y, doc("borderlink.pass.f.authority"), Component.literal(country().getString("name")));
        y = field(g, rx, y, doc("borderlink.pass.f.issued"), dayText(p.getLong("issued_tick")));
        y = field(g, rx, y, doc("borderlink.pass.f.expires"), dayText(p.getLong("expires_tick")));
        long left = p.getLong("days_left");
        Component state = switch (st) {
            case "valid" -> Component.translatable("borderlink.pass.days_left", left);
            case "expired" -> Component.translatable("borderlink.pass.expired_ago", Math.abs(left));
            case "replaced" -> Component.translatable(p.getString("end_reason").equals("lost") ? "borderlink.pass.end.lost" : p.getString("end_reason").equals("renewed") ? "borderlink.pass.end.renewed" : "borderlink.pass.end.reissued");
            default -> Component.translatable("borderlink.pass.end.revoked");
        };
        y = field(g, rx, y, doc("borderlink.pass.f.status"), Component.empty().append(PassUi.statusText(st)).append(" · ").append(state));
        if (p.contains("successor")) y = field(g, rx, y, Component.translatable("borderlink.pass.f.successor"), Component.literal(p.getString("successor")));
        if (p.contains("predecessor")) y = field(g, rx, y, Component.translatable("borderlink.pass.f.predecessor"), Component.literal(p.getString("predecessor")));
        if (st.equals("valid")) {
            wrappedSmall(g, Component.translatable("borderlink.pass.clock_note"), rx + 8, PAGE_Y + PH - 34, PW - 16, INK_DIM, 5);
        } else {
            // the reason this booklet no longer travels matters more than the clock note, and the page has room for one of them
            wrappedSmall(g, Component.translatable(switch (st) {
                case "expired" -> "borderlink.pass.hint.expired";
                case "replaced" -> "borderlink.pass.hint.replaced";
                default -> "borderlink.pass.hint.revoked";
            }), rx + 8, y - 2, PW - 16, st.equals("revoked") ? PassUi.BAD : PassUi.WARN, 5);
        }
    }

    private int field(GuiGraphics g, int px, int y, Component label, Component value) {
        label(g, label, px + 8, y, PW - 16, INK_DIM);
        clipped(g, value, px + 8, y + 9, PW - 16, INK);
        return y + 25;
    }

    private Component dayText(long tick) { return Component.translatable("borderlink.pass.day", Math.floorDiv(tick, 24_000L)); }

    private void verdict(GuiGraphics g, int cx, int cy, String st) {
        int colour = PassUi.statusColour(st);
        Component label = PassUi.statusText(st);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-9));
        pose.scale(1.6f, 1.6f, 1);
        int w = font.width(label) + 10;
        int c = (0xCC << 24) | (colour & 0xFFFFFF);
        g.fill(-w / 2, -7, w / 2, -6, c); g.fill(-w / 2, 7, w / 2, 8, c);
        g.fill(-w / 2, -7, -w / 2 + 1, 8, c); g.fill(w / 2 - 1, -7, w / 2, 8, c);
        g.drawString(font, label, -w / 2 + 5, -4, c, false);
        pose.popPose();
    }

    // ---- visas

    private void visas(GuiGraphics g, int mx, int my) {
        header(g, PAGE_X, Component.translatable("borderlink.pass.visas.title"));
        header(g, PAGE_X + PW + GUTTER, Component.translatable("borderlink.pass.visas.title"));
        ListTag auths = view.getList("auths", Tag.TAG_COMPOUND);
        if (auths.isEmpty()) {
            wrapped(g, Component.translatable("borderlink.pass.visas.empty"), PAGE_X + 12, PAGE_Y + 40, PW - 24, INK_DIM, 6);
            return;
        }
        for (int i = 0; i < 8; i++) {
            int idx = authPage * 8 + i;
            if (idx >= auths.size()) break;
            CompoundTag a = auths.getCompound(idx);
            int px = PAGE_X + (i < 4 ? 0 : PW + GUTTER), y = PAGE_Y + 34 + (i % 4) * 38;
            String state = a.getString("state");
            int col = PassUi.statusColour(state);
            PassUi.panel(g, px + 8, y, PW - 16, 35, 0xFFFBF6E7, PAPER_EDGE);
            g.fill(px + 8, y + 1, px + 11, y + 34, col);
            clipped(g, Component.empty().append(PassUi.kind(a.getString("kind"))).append(" · ").append(Component.literal(a.getString("issuer_name"))), px + 15, y + 3, PW - 40, INK);
            int entries = a.getInt("entries");
            Component ent = entries == 0 ? Component.translatable("borderlink.imm.entries_unlimited") : Component.translatable("borderlink.pass.entries_left", a.getInt("remaining"), entries);
            clipped(g, Component.translatable("borderlink.pass.valid_until", PassUi.utcDate(a.getLong("until"))), px + 15, y + 13, PW - 24, INK_DIM);
            clipped(g, Component.empty().append(ent).append(" · ").append(Component.translatable("borderlink.imm.stay_days", a.getInt("stay_days"))), px + 15, y + 22, PW - 24, INK_DIM);
            Component chipText = PassUi.statusText(state);
            chip(g, px + PW - 16 - font.width(chipText) - 8, y + 2, chipText, col);
        }
        pager(g, mx, my, authPage + 1, maxAuthPage() + 1, () -> flip(-1), () -> flip(1));
    }

    // ---- travel

    private void travel(GuiGraphics g, int mx, int my) {
        CompoundTag t = view.getCompound("travel");
        int lx = PAGE_X, rx = PAGE_X + PW + GUTTER;
        header(g, lx, Component.translatable("borderlink.pass.travel.title"));
        header(g, rx, Component.translatable("borderlink.pass.travel.stamps"));
        int filter = t.getInt("filter");
        String[] names = {"all", "entries", "departures", "stays"};
        Component[] labels = new Component[names.length];
        int chipsWidth = 2 * (names.length - 1);
        for (int f = 0; f < names.length; f++) { labels[f] = Component.translatable("borderlink.pass.filter." + names[f]); chipsWidth += font.width(labels[f]) + 8; }
        float fit = Math.min(1f, (PW - 12f) / chipsWidth);     // a longer language shrinks the chips rather than running off the page
        float chipX = lx + 6;
        for (int f = 0; f < names.length; f++) {
            int ff = f, w = Math.round((font.width(labels[f]) + 8) * fit), x = Math.round(chipX);
            boolean sel = filter == f;
            PassUi.panel(g, x, PAGE_Y + 34, w, 12, sel ? cover() : 0xFFFBF6E7, sel ? PassUi.mix(cover(), 0xFF000000, 0.4f) : PAPER_EDGE);
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x + 4 * fit, PAGE_Y + 36, 0);
            pose.scale(fit, fit, 1);
            g.drawString(font, labels[f], 0, 0, sel ? PassUi.ink(cover()) : INK, false);
            pose.popPose();
            hot.add(new Hot(x, PAGE_Y + 34, w, 12, () -> requestTravel(0, ff), null, "filter:" + names[ff]));
            chipX += w + 2;
        }
        ListTag rows = t.getList("rows", Tag.TAG_COMPOUND);
        if (rows.isEmpty()) {
            wrapped(g, Component.translatable(t.getInt("total") == 0 ? "borderlink.pass.travel.empty" : "borderlink.pass.travel.none_here"), lx + 12, PAGE_Y + 54, PW - 24, INK_DIM, 7);
            wrapped(g, Component.translatable("borderlink.pass.travel.rules"), lx + 12, PAGE_Y + PH - 50, PW - 24, INK_DIM, 5);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag s = rows.getCompound(i);
            int px = i < 3 ? lx : rx, y = (i < 3 ? PAGE_Y + 50 : PAGE_Y + 34) + (i % 3) * 52;
            if (filter == 3) { stay(g, s, px, y, mx, my, i); continue; }
            boolean over = mx >= px + 6 && mx < px + PW - 6 && my >= y && my < y + 50;
            StampArt.draw(g, font, s, px + 8, y, over);
            int tx = px + 8 + StampArt.W + 5, tw = PW - 8 - StampArt.W - 8 - 5;
            wrappedSmall(g, Component.literal(s.getString("to_name").isEmpty() ? s.getString("authority_name") : s.getString("to_name")), tx, y + 2, tw, INK);
            wrappedSmall(g, s.getLong("at") < 0 ? Component.translatable("borderlink.pass.time_unknown") : PassUi.utc(s.getLong("at")), tx, y + 20, tw, INK_DIM);
            wrappedSmall(g, Component.translatable("borderlink.pass.tap_receipt"), tx, y + 38, tw, INK_DIM);
            UUID id = s.getUUID("id");
            hot.add(new Hot(px + 6, y, PW - 12, 50, () -> { CompoundTag a = args(); a.putUUID("event", id); PassClient.send("receipt", a); }, null, "stamp:" + i));
        }
        int total = t.getInt("total"), off = t.getInt("offset");
        int page = off / 6 + 1, pages = Math.max(1, (total + 5) / 6);
        pager(g, mx, my, page, pages, () -> travelPage(-1), () -> travelPage(1));
        if (receipt != null) receipt(g, mx, my);
    }

    /** One stay: where, how it was paired, and the entry and exit clearances it is made of (a missing side says so; nothing is invented). Tap for a receipt. */
    private void stay(GuiGraphics g, CompoundTag row, int px, int y, int mx, int my, int i) {
        CompoundTag in = row.contains("entry") ? row.getCompound("entry") : null, out = row.contains("exit") ? row.getCompound("exit") : null;
        boolean over = mx >= px + 6 && mx < px + PW - 6 && my >= y && my < y + 50;
        String basis = row.getString("basis");
        int accent = in != null ? in.getInt("authority_colour") : out.getInt("authority_colour");
        PassUi.panel(g, px + 8, y, PW - 16, 50, over ? 0xFFFFFDF2 : 0xFFFBF6E7, PAPER_EDGE);
        g.fill(px + 8, y + 1, px + 11, y + 49, 0xFF000000 | accent);
        String where = in != null ? (in.getString("to_name").isEmpty() ? in.getString("authority_name") : in.getString("to_name")) : out.getString("from_name");
        Component chipText = basis.equals("NONE") ? null : Component.translatable("borderlink.pass.stay.basis." + basis.toLowerCase(java.util.Locale.ROOT));
        clipped(g, Component.literal(where), px + 15, y + 3, PW - 28 - (chipText == null ? 0 : font.width(chipText) + 14), INK);
        if (chipText != null) chip(g, px + PW - 16 - font.width(chipText) - 8, y + 2, chipText, accent | 0xFF000000);
        wrappedSmall(g, side("borderlink.pass.stay.in", "borderlink.pass.stay.no_entry", in), px + 15, y + 16, PW - 28, in == null ? INK_DIM : INK, 2);
        wrappedSmall(g, side("borderlink.pass.stay.out", "borderlink.pass.stay.no_exit", out), px + 15, y + 31, PW - 28, out == null ? INK_DIM : INK, 2);
        UUID id = (in != null ? in : out).getUUID("id");
        hot.add(new Hot(px + 6, y, PW - 12, 50, () -> { CompoundTag a = args(); a.putUUID("event", id); PassClient.send("receipt", a); }, null, "stay:" + i));
    }

    private Component side(String label, String missing, CompoundTag e) {
        if (e == null) return Component.translatable(label).append(" ").append(Component.translatable(missing));
        Component when = e.getLong("at") < 0 ? Component.translatable("borderlink.pass.time_unknown") : Component.literal(PassUi.utcDate(e.getLong("at")));
        return Component.translatable(label).append(" ").append(when).append(" · ").append(Component.literal(e.getString("checkpoint")));
    }

    private void wrappedSmall(GuiGraphics g, Component c, int x, int y, int w, int colour) { wrappedSmall(g, c, x, y, w, colour, 3); }

    private void wrappedSmall(GuiGraphics g, Component c, int x, int y, int w, int colour, int maxLines) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(0.75f, 0.75f, 1);
        int yy = 0;
        for (var line : PassUi.wrap(font, c, (int) (w / 0.75f))) {
            if (yy >= 9 * maxLines) break;
            g.drawString(font, line, 0, yy, colour, false);
            yy += 9;
        }
        pose.popPose();
    }

    private void receipt(GuiGraphics g, int mx, int my) {
        int x = PAGE_X + PW + GUTTER + 6, y = PAGE_Y + 30, w = PW - 12, h = PH - 40;
        PassUi.panel(g, x, y, w, h, 0xFFFFFDF2, cover());
        g.drawString(font, Component.translatable("borderlink.pass.receipt.title"), x + 8, y + 7, INK, false);
        g.fill(x + 8, y + 18, x + w - 8, y + 19, cover());
        int yy = y + 24;
        CompoundTag s = receipt;
        boolean entry = s.getString("clearance").equals("ENTRY");
        yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.kind"), Component.translatable(entry ? "borderlink.stamp.entry" : "borderlink.stamp.departure"));
        yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.authority"), Component.literal(s.getString("authority_name")));
        if (!s.getString("checkpoint").isEmpty()) yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.checkpoint"), Component.literal(s.getString("checkpoint")));
        if (!s.getString("from_name").isEmpty()) yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.from"), Component.literal(s.getString("from_name")));
        if (!s.getString("to_name").isEmpty()) yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.to"), Component.literal(s.getString("to_name")));
        yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.time"), PassUi.utc(s.getLong("at")));
        if (!s.getString("serial").isEmpty()) yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.passport"), Component.literal(s.getString("serial")));
        if (s.getLong("stay_until") > 0) yy = line(g, x, yy, w, Component.translatable("borderlink.pass.receipt.stay_until"), PassUi.utc(s.getLong("stay_until")));
        g.pose().pushPose();
        g.pose().translate(x + 8, y + h - 24, 0);
        g.pose().scale(0.7f, 0.7f, 1);
        g.drawString(font, Component.translatable("borderlink.pass.receipt.ref", s.getUUID("id").toString().substring(0, 8)), 0, 0, INK_DIM, false);
        g.pose().popPose();
        button(g, mx, my, x + w - 58, y + h - 18, 52, 13, Component.translatable("borderlink.pass.close"), true, () -> receipt = null);
        button(g, mx, my, x + w - 116, y + h - 18, 54, 13, Component.translatable("borderlink.pass.print"), true, () -> { CompoundTag a = args(); a.putUUID("event", s.getUUID("id")); PassClient.send("print_receipt", a); });
    }

    private int line(GuiGraphics g, int x, int y, int w, Component label, Component value) {
        g.pose().pushPose();
        g.pose().translate(x + 8, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        // label and value on one row so eight fields (a stay adds "stay allowed until") clear the footer buttons
        int labelW = 62;
        g.drawString(font, PassUi.clip(font, label, labelW - 2), 0, 0, INK_DIM, false);
        g.drawString(font, PassUi.clip(font, value, (int) ((w - 16) / 0.75f) - labelW), labelW, 0, INK, false);
        g.pose().popPose();
        return y + 12;
    }

    // ---- statistics

    private void stats(GuiGraphics g, int mx, int my) {
        CompoundTag s = view.getCompound("stats");
        int lx = PAGE_X, rx = PAGE_X + PW + GUTTER;
        header(g, lx, Component.translatable("borderlink.pass.stats.title"));
        header(g, rx, Component.translatable("borderlink.pass.stats.countries"));
        int y = PAGE_Y + 36;
        y = bigNumber(g, lx, y, s.getInt("entries"), Component.translatable("borderlink.pass.stats.entries"));
        y = bigNumber(g, lx, y, s.getInt("departures"), Component.translatable("borderlink.pass.stats.departures"));
        y = bigNumber(g, lx, y, s.getList("visited", Tag.TAG_COMPOUND).size(), Component.translatable("borderlink.pass.stats.visited"));
        if (s.getInt("unclassified") > 0) wrapped(g, Component.translatable("borderlink.pass.stats.unclassified", s.getInt("unclassified")), lx + 8, y, PW - 16, INK_DIM, 3);
        wrapped(g, Component.translatable("borderlink.pass.stats.rules"), lx + 8, PAGE_Y + PH - 40, PW - 16, INK_DIM, 4);
        ListTag v = s.getList("visited", Tag.TAG_COMPOUND);
        if (v.isEmpty()) { wrapped(g, Component.translatable("borderlink.pass.stats.none"), rx + 12, PAGE_Y + 40, PW - 24, INK_DIM, 5); return; }
        for (int i = 0; i < 9; i++) {
            int idx = visitedPage * 9 + i;
            if (idx >= v.size()) break;
            CompoundTag e = v.getCompound(idx);
            int yy = PAGE_Y + 34 + i * 17;
            clipped(g, Component.literal(e.getString("name")), rx + 10, yy, PW - 70, INK);
            Component right = Component.translatable("borderlink.pass.stats.times", e.getInt("entries"));
            g.drawString(font, right, rx + PW - 10 - font.width(right), yy, INK_DIM, false);
            if (e.getLong("last") > 0) { g.pose().pushPose(); g.pose().translate(rx + 10, yy + 8, 0); g.pose().scale(0.7f, 0.7f, 1); g.drawString(font, Component.translatable("borderlink.pass.stats.last", PassUi.utcDate(e.getLong("last"))), 0, 0, INK_DIM, false); g.pose().popPose(); }
        }
        pager(g, mx, my, visitedPage + 1, maxVisitedPage() + 1, () -> flip(-1), () -> flip(1));
    }

    private int bigNumber(GuiGraphics g, int px, int y, int n, Component label) {
        g.pose().pushPose();
        g.pose().translate(px + 10, y, 0);
        g.pose().scale(2f, 2f, 1);
        g.drawString(font, Integer.toString(n), 0, 0, cover(), false);
        g.pose().popPose();
        g.drawString(font, label, px + 14 + 2 * font.width(Integer.toString(n)) + 6, y + 5, INK, false);
        return y + 24;
    }

    // ---- settings

    private void settings(GuiGraphics g, int mx, int my) {
        int lx = PAGE_X, rx = PAGE_X + PW + GUTTER;
        header(g, lx, Component.translatable("borderlink.pass.settings.title"));
        header(g, rx, Component.translatable("borderlink.pass.settings.documents"));
        CompoundTag prefs = view.getCompound("prefs");
        boolean on = prefs.getBoolean("enabled");
        int lead = prefs.getInt("lead_days");
        wrapped(g, Component.translatable("borderlink.pass.settings.reminders"), lx + 8, PAGE_Y + 36, PW - 16, INK, 3);
        button(g, mx, my, lx + 8, PAGE_Y + 66, PW - 16, 16, Component.translatable(on ? "borderlink.pass.settings.on" : "borderlink.pass.settings.off"), true, () -> { CompoundTag a = args(); a.putBoolean("enabled", !on); PassClient.send("prefs", a); });
        text(g, Component.translatable("borderlink.pass.settings.lead", lead), lx + 8, PAGE_Y + 90, INK);
        button(g, mx, my, lx + 8, PAGE_Y + 102, 24, 14, Component.literal("−"), on && lead > 1, () -> { CompoundTag a = args(); a.putInt("lead_days", Math.max(1, lead - 10)); PassClient.send("prefs", a); });
        button(g, mx, my, lx + 36, PAGE_Y + 102, 24, 14, Component.literal("+"), on && lead < 120, () -> { CompoundTag a = args(); a.putInt("lead_days", Math.min(120, lead + 10)); PassClient.send("prefs", a); });
        wrapped(g, Component.translatable("borderlink.pass.settings.private"), lx + 8, PAGE_Y + 128, PW - 16, INK_DIM, 5);
        // the holder's documents, this one first
        int y = PAGE_Y + 34;
        CompoundTag p = passport();
        docRow(g, mx, my, rx, y, p.getString("serial"), country().getString("name"), p.getString("status"), null);
        y += 26;
        ListTag others = view.getList("others", Tag.TAG_COMPOUND);
        for (int i = 0; i < others.size() && i < 5; i++) {
            CompoundTag o = others.getCompound(i);
            UUID id = o.getUUID("id");
            docRow(g, mx, my, rx, y, o.getString("serial"), o.getString("country_name"), o.getString("status"), () -> { CompoundTag a = new CompoundTag(); a.putUUID("passport", id); PassClient.send("book", a); tab = Tab.IDENTITY; });
            y += 26;
        }
    }

    private void docRow(GuiGraphics g, int mx, int my, int px, int y, String serial, String country, String status, Runnable open) {
        boolean over = open != null && mx >= px + 8 && mx < px + PW - 8 && my >= y && my < y + 23;
        PassUi.panel(g, px + 8, y, PW - 16, 23, over ? 0xFFFFFFF4 : 0xFFFBF6E7, open == null ? cover() : PAPER_EDGE);
        clipped(g, Component.literal(country), px + 14, y + 3, PW - 80, INK);
        clipped(g, Component.literal(serial), px + 14, y + 13, PW - 80, INK_DIM);
        Component st = PassUi.statusText(status);
        chip(g, px + PW - 14 - font.width(st) - 8, y + 5, st, PassUi.statusColour(status));
        if (open != null) hot.add(new Hot(px + 8, y, PW - 16, 23, open, null, "doc:" + serial));
    }

    // ---- shared

    private void pager(GuiGraphics g, int mx, int my, int page, int pages, Runnable prev, Runnable next) {
        int y = PAGE_Y + PH - 17, cx = PAGE_X + PW + GUTTER + PW / 2;
        button(g, mx, my, cx - 52, y, 18, 13, Component.literal("‹"), page > 1, prev);
        button(g, mx, my, cx + 34, y, 18, 13, Component.literal("›"), page < pages, next);
        Component c = Component.translatable("borderlink.pass.page", page, pages);
        g.drawString(font, c, cx - font.width(c) / 2, y + 3, INK_DIM, false);
    }
}
