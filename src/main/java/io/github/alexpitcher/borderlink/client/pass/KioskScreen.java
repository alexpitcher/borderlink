package io.github.alexpitcher.borderlink.client.pass;

import io.github.alexpitcher.borderlink.client.dashboard.FlagRenderer;
import io.github.alexpitcher.borderlink.client.imm.Fmt;
import io.github.alexpitcher.borderlink.core.immigration.PolicySummary;
import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The self-service passport terminal: a transport-style kiosk, not a dashboard. Left: the services. Right: the service. Nothing is
 * decided here: every figure, eligibility and result is the server's answer, and every change goes through a confirmation, a
 * visible processing step and the server's real result. Drawn in a fixed logical space at one logical pixel per GUI pixel (the player's GUI scale sets its size), shrunk only when the window is too small.
 */
public final class KioskScreen extends Screen {

    static final int W = 392, H = 232;
    private static final int BG = 0xFF0F1A24, PANEL = 0xFF16252F, EDGE = 0xFF2A4152, TEXT = 0xFFE8EEF3, DIM = 0xFF8FA3B3, GOOD = 0xFF3DDC84, WARN = 0xFFFFB020, BAD = 0xFFFF6B5E;
    private static final int NAV_W = 104, HEAD_H = 28, FOOT_H = 18;

    private enum Section { PASSPORT, VISAS, AUTHS, JOURNEY, REQUIREMENTS }

    private record Hot(int x, int y, int w, int h, Runnable action, String id) {
        Hot(int x, int y, int w, int h, Runnable action) { this(x, y, w, h, action, ""); }
    }

    /** For the dev showcase and tests: press the control with this id (a translation key, or {@code dest:<country>}) as last drawn. */
    public boolean press(String id) {
        for (Hot h : hot) if (h.id.equals(id)) { h.action.run(); return true; }
        return false;
    }

    private static String idOf(Component c) { return c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : ""; }

    public String phaseName() { return phase.name(); }

    public String resultKey() { return resultText.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : ""; }

    public boolean resultOk() { return resultOk; }

    /** An action waiting for the passenger's confirmation. */
    private record Pending(String op, CompoundTag args, Component title, Component detail) {}

    private enum Phase { BROWSE, CONFIRM, PROCESSING, RESULT }

    private CompoundTag home;
    private CompoundTag eligibility, requirements;
    private Section section = Section.PASSPORT;
    private Phase phase = Phase.BROWSE;
    private Pending pending;
    private Component resultText = Component.empty();
    private boolean resultOk;
    private long phaseStarted;
    private String chosenDestination = "";
    private int scroll, destScroll, contentHeight;
    private final List<Hot> hot = new ArrayList<>();
    private float scale = 1;
    private int ox, oy;

    KioskScreen(CompoundTag home) {
        super(Component.translatable("borderlink.pass.kiosk.title"));
        this.home = home;
    }

    // ------------------------------------------------------------------ data

    void onView(CompoundTag v) {
        switch (v.getString("type")) {
            case "kiosk" -> { home = v; }
            case "eligibility" -> { eligibility = v; scroll = 0; }
            case "requirements" -> { requirements = v; scroll = 0; }
            default -> { }
        }
    }

    void onAck(CompoundTag t) {
        resultText = Component.translatable(t.getString("key"), PassUi.args(t, "args"));
        resultOk = t.getBoolean("ok");
        if (phase == Phase.PROCESSING || phase == Phase.CONFIRM) {
            phase = Phase.RESULT;
        } else {
            phase = Phase.RESULT;
        }
        phaseStarted = System.currentTimeMillis();
    }

    private CompoundTag country() { return home.getCompound("country"); }

    private int accent() { return PassUi.argb(country().getInt("colour")); }

    private boolean bound() { return !home.getBoolean("unbound"); }

    private void send(String op, CompoundTag a) { PassClient.send(op, a); }

    private void open(Section s) {
        section = s;
        scroll = 0;
        if (s == Section.REQUIREMENTS && requirements == null) requestRequirements(country().getString("id"));
    }

    private void requestRequirements(String id) { CompoundTag a = new CompoundTag(); a.putString("country", id); send("k_requirements", a); }

    private void requestEligibility(String dest) { chosenDestination = dest; eligibility = null; scroll = 0; CompoundTag a = new CompoundTag(); a.putString("destination", dest); send("k_eligibility", a); }

    private void ask(String op, CompoundTag args, Component title, Component detail) { pending = new Pending(op, args, title, detail); phase = Phase.CONFIRM; }

    private void confirm() {
        phase = Phase.PROCESSING;
        phaseStarted = System.currentTimeMillis();
        send(pending.op(), pending.args());
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        scale = io.github.alexpitcher.borderlink.client.ScreenLayout.guiFitScale(width, height, W, H, 0.97f, 0.95f);
        ox = Math.round((width - W * scale) / 2f);
        oy = Math.round((height - H * scale) / 2f);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() { send("close", new CompoundTag()); PassClient.finished(this); }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double lx = (mx - ox) / scale;
        if (section == Section.JOURNEY || section == Section.REQUIREMENTS) {
            if (lx < NAV_W + 8 + 112 && section == Section.JOURNEY) destScroll = Math.max(0, destScroll - (int) Math.signum(delta));
            else scroll = Math.max(0, Math.min(Math.max(0, contentHeight - (H - HEAD_H - FOOT_H - 12)), scroll - (int) Math.signum(delta) * 18));
        } else scroll = Math.max(0, Math.min(Math.max(0, contentHeight - (H - HEAD_H - FOOT_H - 12)), scroll - (int) Math.signum(delta) * 18));
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        double lx = (mx - ox) / scale, ly = (my - oy) / scale;
        for (int i = hot.size() - 1; i >= 0; i--) {
            Hot h = hot.get(i);
            if (lx >= h.x && lx < h.x + h.w && ly >= h.y && ly < h.y + h.h) { h.action.run(); return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        hot.clear();
        int lmx = (int) ((mx - ox) / scale), lmy = (int) ((my - oy) / scale);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0);
        pose.scale(scale, scale, 1);
        draw(g, lmx, lmy);
        pose.popPose();
    }

    private void scissor(GuiGraphics g, int x, int y, int w, int h) {
        g.enableScissor(Math.round(ox + x * scale), Math.round(oy + y * scale), Math.round(ox + (x + w) * scale), Math.round(oy + (y + h) * scale));
    }

    private void draw(GuiGraphics g, int mx, int my) {
        PassUi.panel(g, 0, 0, W, H, BG, EDGE);
        int accent = accent();
        // header band in the country's colour
        g.fill(1, 1, W - 1, HEAD_H, accent);
        g.fill(1, HEAD_H, W - 1, HEAD_H + 1, PassUi.mix(accent, 0xFF000000, 0.4f));
        if (bound()) {
            try {
                var c = country();
                List<Integer> cols = new ArrayList<>();
                for (int v : c.getIntArray("flag")) cols.add(v & 0xFFFFFF);
                FlagRenderer.draw(g, new Flag(Flag.Pattern.valueOf(c.getString("pattern")), cols), 8, 7, 24, 15);
            } catch (RuntimeException e) { /* a country without a usable flag simply has none */ }
        }
        int ink = PassUi.ink(accent);
        g.drawString(font, PassUi.clip(font, Component.literal(country().getString("name")), 200), 40, 6, ink, false);
        g.drawString(font, PassUi.clip(font, Component.translatable("borderlink.pass.kiosk.heading"), 220), 40, 16, PassUi.mix(ink, accent, 0.25f), false);
        Component clock = PassUi.utc(home.getLong("now"));
        g.drawString(font, clock, W - 10 - font.width(clock), 11, ink, false);
        if (!bound()) {
            g.drawCenteredString(font, Component.translatable("borderlink.kiosk.unbound"), W / 2, H / 2, DIM);
            button(g, mx, my, W - 80, H - 17, 70, 13, Component.translatable("borderlink.pass.close"), true, this::onClose);
            return;
        }
        nav(g, mx, my);
        int cx = NAV_W + 8, cy = HEAD_H + 6, cw = W - cx - 8, ch = H - cy - FOOT_H - 4;
        scissor(g, cx, cy, cw, ch);
        contentHeight = switch (section) {
            case PASSPORT -> passportSection(g, mx, my, cx, cy - scroll, cw);
            case VISAS -> visasSection(g, mx, my, cx, cy - scroll, cw);
            case AUTHS -> authsSection(g, mx, my, cx, cy - scroll, cw);
            case JOURNEY -> journeySection(g, mx, my, cx, cy, cw, ch);
            case REQUIREMENTS -> requirementsSection(g, mx, my, cx, cy - scroll, cw);
        };
        g.disableScissor();
        // footer
        g.fill(1, H - FOOT_H, W - 1, H - FOOT_H + 1, EDGE);
        g.drawString(font, PassUi.clip(font, Component.translatable("borderlink.pass.kiosk.footer"), W - 100), 8, H - 12, DIM, false);
        button(g, mx, my, W - 70, H - 16, 62, 12, Component.translatable("borderlink.pass.close"), phase != Phase.PROCESSING, this::onClose);
        if (phase != Phase.BROWSE) overlay(g, mx, my);
    }

    private void nav(GuiGraphics g, int mx, int my) {
        g.fill(1, HEAD_H + 1, NAV_W, H - FOOT_H, PANEL);
        g.fill(NAV_W, HEAD_H + 1, NAV_W + 1, H - FOOT_H, EDGE);
        int y = HEAD_H + 8;
        for (Section s : Section.values()) {
            boolean sel = s == section;
            boolean over = mx >= 6 && mx < NAV_W - 6 && my >= y && my < y + 24;
            int fill = sel ? accent() : over ? 0xFF22394A : 0xFF1B2D3A;
            PassUi.panel(g, 6, y, NAV_W - 12, 24, fill, sel ? PassUi.mix(accent(), 0xFFFFFFFF, 0.3f) : EDGE);
            Component label = Component.translatable("borderlink.pass.nav." + s.name().toLowerCase(Locale.ROOT));
            int ink = sel ? PassUi.ink(accent()) : TEXT;
            var lines = PassUi.wrap(font, label, NAV_W - 20);
            int n = Math.min(2, lines.size()), ly = y + (24 - 9 * n) / 2 + 1;
            for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), 12, ly + 9 * i, ink, false);
            if (phase == Phase.BROWSE) { Section ss = s; hot.add(new Hot(6, y, NAV_W - 12, 24, () -> open(ss), "borderlink.pass.nav." + ss.name().toLowerCase(Locale.ROOT))); }
            y += 28;
        }
    }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, Component label, boolean active, Runnable action) {
        boolean over = active && mx >= x && mx < x + w && my >= y && my < y + h;
        int fill = !active ? 0xFF1C2A34 : over ? PassUi.mix(accent(), 0xFFFFFFFF, 0.2f) : accent();
        PassUi.panel(g, x, y, w, h, fill, active ? PassUi.mix(accent(), 0xFF000000, 0.4f) : EDGE);
        int ink = active ? PassUi.ink(fill) : 0xFF5E7283;
        g.drawString(font, PassUi.clip(font, label, w - 6), x + (w - Math.min(w - 6, font.width(label))) / 2, y + (h - 8) / 2 + 1, ink, false);
        if (active) hot.add(new Hot(x, y, w, h, action, idOf(label)));
    }

    private void chip(GuiGraphics g, int x, int y, Component label, int colour) {
        int w = font.width(label) + 8;
        PassUi.panel(g, x, y, w, 11, PassUi.mix(0xFF16252F, colour, 0.25f), colour);
        g.drawString(font, label, x + 4, y + 2, colour, false);
    }

    private int para(GuiGraphics g, Component c, int x, int y, int w, int colour) {
        for (var line : PassUi.wrap(font, c, w)) { g.drawString(font, line, x, y, colour, false); y += 9; }
        return y;
    }

    private int title(GuiGraphics g, Component c, int x, int y) {
        g.drawString(font, c, x, y, TEXT, false);
        g.fill(x, y + 10, x + 40, y + 11, accent());
        return y + 16;
    }

    private static int stateColour(String s) { return switch (s) { case "valid", "active" -> GOOD; case "expired", "exhausted" -> WARN; case "revoked" -> BAD; case "not_yet_valid" -> 0xFF5AA9FF; default -> DIM; }; }

    // ---- passport

    private int passportSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        int y0 = y;
        y = title(g, Component.translatable("borderlink.pass.k.passport_title", country().getString("name")), x, y);
        String kioskId = country().getString("id");
        ListTag docs = home.getList("passports", Tag.TAG_COMPOUND);
        ListTag options = home.getList("options", Tag.TAG_COMPOUND);
        boolean holds = false;
        for (int i = 0; i < docs.size(); i++) {
            CompoundTag p = docs.getCompound(i);
            if (!p.getCompound("country").getString("id").equals(kioskId)) continue;
            holds = true;
            y = documentCard(g, mx, my, x, y, w, p, options);
        }
        if (!holds) {
            CompoundTag apply = option(options, "apply", null);
            PassUi.panel(g, x, y, w, 52, PANEL, EDGE);
            g.drawString(font, Component.translatable("borderlink.pass.k.apply_title", country().getString("demonym")), x + 8, y + 6, TEXT, false);
            boolean can = apply != null && apply.getBoolean("available");
            if (can) para(g, Component.translatable("borderlink.pass.k.apply_ok"), x + 8, y + 18, w - 110, DIM);
            else if (apply != null) para(g, Component.translatable(apply.getString("key"), PassUi.args(apply, "args")), x + 8, y + 18, w - 110, WARN);
            button(g, mx, my, x + w - 96, y + 18, 88, 16, Component.translatable("borderlink.pass.k.apply"), can,
                    () -> ask("k_apply", new CompoundTag(), Component.translatable("borderlink.pass.k.apply_confirm", country().getString("name")), Component.translatable("borderlink.pass.k.apply_detail", country().getString("name"))));
            y += 58;
        }
        // other nationalities the passenger holds: shown so multiple nationalities are visible and explained
        List<CompoundTag> others = new ArrayList<>();
        for (int i = 0; i < docs.size(); i++) if (!docs.getCompound(i).getCompound("country").getString("id").equals(kioskId)) others.add(docs.getCompound(i));
        if (!others.isEmpty()) {
            y = title(g, Component.translatable("borderlink.pass.k.others"), x, y + 4);
            for (CompoundTag p : others) {
                PassUi.panel(g, x, y, w, 22, PANEL, EDGE);
                g.drawString(font, PassUi.clip(font, Component.literal(p.getCompound("country").getString("name") + " · " + p.getString("serial")), w - 90), x + 8, y + 7, TEXT, false);
                Component st = PassUi.statusText(p.getString("status"));
                chip(g, x + w - 8 - font.width(st) - 8, y + 6, st, stateColour(p.getString("status")));
                y += 25;
            }
            y = para(g, Component.translatable("borderlink.pass.k.others_note", country().getString("name")), x, y + 2, w, DIM);
        }
        y = para(g, Component.translatable("borderlink.pass.k.citizenship_note"), x, y + 6, w, DIM);
        return y - y0 + 6;
    }

    private int documentCard(GuiGraphics g, int mx, int my, int x, int y, int w, CompoundTag p, ListTag options) {
        UUID id = p.getUUID("id");
        String st = p.getString("status");
        PassUi.panel(g, x, y, w, 58, PANEL, EDGE);
        g.fill(x + 1, y + 1, x + 4, y + 57, stateColour(st));
        g.drawString(font, Component.literal(p.getString("serial")), x + 10, y + 5, TEXT, false);
        Component stText = PassUi.statusText(st);
        chip(g, x + w - 8 - font.width(stText) - 8, y + 4, stText, stateColour(st));
        long left = p.getLong("days_left");
        g.drawString(font, PassUi.clip(font, Component.translatable(st.equals("expired") ? "borderlink.pass.expired_ago" : "borderlink.pass.days_left", Math.abs(left)), w - 20), x + 10, y + 16, DIM, false);
        CompoundTag renew = option(options, "renew", id), replace = option(options, "replace", id);
        boolean canRenew = renew != null && renew.getBoolean("available"), canReplace = replace != null && replace.getBoolean("available");
        int bw = (w - 28) / 2;
        button(g, mx, my, x + 10, y + 28, bw, 15, Component.translatable("borderlink.pass.k.renew"), canRenew,
                () -> ask("k_renew", one(id), Component.translatable("borderlink.pass.k.renew_confirm", p.getString("serial")), Component.translatable("borderlink.pass.k.renew_detail")));
        button(g, mx, my, x + 18 + bw, y + 28, bw, 15, Component.translatable("borderlink.pass.k.replace"), canReplace,
                () -> ask("k_replace", one(id), Component.translatable("borderlink.pass.k.replace_confirm", p.getString("serial")), Component.translatable("borderlink.pass.k.replace_detail")));
        CompoundTag why = !canReplace && replace != null ? replace : !canRenew ? renew : null;
        Component hint = !canRenew && renew != null && !renew.getString("key").isEmpty()
                ? Component.translatable(renew.getString("key"), PassUi.args(renew, "args")) : !canReplace && replace != null ? Component.translatable(replace.getString("key"), PassUi.args(replace, "args")) : null;
        if (hint != null) {   // up to two lines at three quarters size: the reason is long and the card height is fixed
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x + 10, y + 46, 0);
            pose.scale(0.75f, 0.75f, 1);
            int hy = 0;
            for (var line : PassUi.wrap(font, hint, (int) ((w - 20) / 0.75f))) {
                if (hy >= 18) break;
                g.drawString(font, line, 0, hy, st.equals("revoked") ? BAD : WARN, false);
                hy += 9;
            }
            pose.popPose();
        }
        return y + 63;
    }

    private static CompoundTag one(UUID id) { CompoundTag t = new CompoundTag(); t.putUUID("passport", id); return t; }

    private static CompoundTag option(ListTag options, String action, UUID passport) {
        for (int i = 0; i < options.size(); i++) {
            CompoundTag o = options.getCompound(i);
            if (o.getString("action").equals(action) && (passport == null ? !o.hasUUID("passport") : o.hasUUID("passport") && o.getUUID("passport").equals(passport))) return o;
        }
        return null;
    }

    // ---- visas and ETAs

    private int visasSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        int y0 = y;
        y = title(g, Component.translatable("borderlink.pass.k.visas_title", country().getString("name")), x, y);
        ListTag offers = home.getList("offers", Tag.TAG_COMPOUND);
        ListTag docs = home.getList("passports", Tag.TAG_COMPOUND);
        if (docs.isEmpty()) return para(g, Component.translatable("borderlink.pass.k.visas_no_passport"), x, y, w, DIM) - y0;
        if (offers.isEmpty()) return para(g, Component.translatable("borderlink.pass.k.visas_none", country().getString("name")), x, y, w, DIM) - y0;
        for (int i = 0; i < offers.size(); i++) {
            CompoundTag o = offers.getCompound(i);
            UUID pid = o.getUUID("passport");
            String serial = "";
            String pcountry = "";
            for (int d = 0; d < docs.size(); d++) if (docs.getCompound(d).getUUID("id").equals(pid)) { serial = docs.getCompound(d).getString("serial"); pcountry = docs.getCompound(d).getCompound("country").getString("name"); }
            boolean can = o.getString("blocked").isEmpty();
            PassUi.panel(g, x, y, w, 46, PANEL, EDGE);
            g.drawString(font, PassUi.clip(font, Component.empty().append(PassUi.kind(o.getString("kind"))).append(" · ").append(Component.literal(pcountry)), w - 110), x + 8, y + 5, TEXT, false);
            Component facts = Component.translatable("borderlink.pass.k.offer_facts", o.getInt("validity"), o.getInt("stay"), o.getInt("entries") == 0 ? Component.translatable("borderlink.imm.entries_unlimited").getString() : Integer.toString(o.getInt("entries")));
            g.drawString(font, PassUi.clip(font, facts, w - 110), x + 8, y + 16, DIM, false);
            if (!can) g.drawString(font, PassUi.clip(font, Component.translatable(o.getString("blocked"), country().getString("name")), w - 110), x + 8, y + 29, WARN, false);
            else g.drawString(font, PassUi.clip(font, Component.literal(serial), w - 110), x + 8, y + 29, DIM, false);
            CompoundTag a = one(pid);
            a.putString("kind", o.getString("kind"));
            Component kindName = PassUi.kind(o.getString("kind"));
            button(g, mx, my, x + w - 96, y + 14, 88, 16, Component.translatable("borderlink.pass.k.apply"), can,
                    () -> ask("k_visa", a, Component.translatable("borderlink.pass.k.visa_confirm", kindName, country().getString("name")), Component.translatable("borderlink.pass.k.visa_detail", o.getInt("validity"), o.getInt("stay"))));
            y += 50;
        }
        return y - y0;
    }

    // ---- authorizations

    private int authsSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        int y0 = y;
        y = title(g, Component.translatable("borderlink.pass.k.auths_title"), x, y);
        ListTag auths = home.getList("auths", Tag.TAG_COMPOUND);
        if (auths.isEmpty()) return para(g, Component.translatable("borderlink.pass.visas.empty"), x, y, w, DIM) - y0;
        for (int i = 0; i < auths.size(); i++) {
            CompoundTag a = auths.getCompound(i);
            String state = a.getString("state");
            PassUi.panel(g, x, y, w, 34, PANEL, EDGE);
            g.fill(x + 1, y + 1, x + 4, y + 33, stateColour(state));
            g.drawString(font, PassUi.clip(font, Component.empty().append(PassUi.kind(a.getString("kind"))).append(" · ").append(Component.literal(a.getString("issuer_name"))), w - 90), x + 10, y + 4, TEXT, false);
            int entries = a.getInt("entries");
            Component ent = entries == 0 ? Component.translatable("borderlink.imm.entries_unlimited") : Component.translatable("borderlink.pass.entries_left", a.getInt("remaining"), entries);
            g.drawString(font, PassUi.clip(font, Component.empty().append(Component.translatable("borderlink.pass.valid_until", PassUi.utcDate(a.getLong("until")))).append(" · ").append(ent).append(" · ").append(Component.literal(a.getString("nationality_name"))), w - 20), x + 10, y + 16, DIM, false);
            Component st = PassUi.statusText(state);
            chip(g, x + w - 8 - font.width(st) - 8, y + 4, st, stateColour(state));
            y += 38;
        }
        return y - y0;
    }

    // ---- check a journey

    private int journeySection(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        ListTag dests = home.getList("destinations", Tag.TAG_COMPOUND);
        int lw = 108;
        g.drawString(font, Component.translatable("borderlink.pass.k.pick_destination"), x, y, TEXT, false);
        int rows = (h - 16) / 18;
        destScroll = Math.max(0, Math.min(Math.max(0, dests.size() - rows), destScroll));
        for (int i = 0; i < rows; i++) {
            int idx = destScroll + i;
            if (idx >= dests.size()) break;
            CompoundTag d = dests.getCompound(idx);
            int yy = y + 14 + i * 18;
            boolean sel = d.getString("id").equals(chosenDestination);
            boolean over = mx >= x && mx < x + lw && my >= yy && my < yy + 16;
            PassUi.panel(g, x, yy, lw, 16, sel ? accent() : over ? 0xFF22394A : PANEL, sel ? PassUi.mix(accent(), 0xFFFFFFFF, 0.3f) : EDGE);
            g.drawString(font, PassUi.clip(font, Component.literal(d.getString("name")), lw - 8), x + 5, yy + 4, sel ? PassUi.ink(accent()) : TEXT, false);
            String id = d.getString("id");
            hot.add(new Hot(x, yy, lw, 16, () -> requestEligibility(id), "dest:" + id));
        }
        int rx = x + lw + 8, rw = w - lw - 8;
        scissor(g, rx, y, rw, h);
        int yy = y - scroll;
        if (chosenDestination.isEmpty()) {
            para(g, Component.translatable("borderlink.pass.k.journey_intro"), rx, yy, rw, DIM);
        } else if (eligibility == null) {
            g.drawString(font, Component.translatable("borderlink.pass.k.checking"), rx, yy, DIM, false);
        } else if (eligibility.getString("type").equals("eligibility")) {
            yy = eligibilityBody(g, mx, my, rx, yy, rw);
        }
        contentHeight = yy + scroll - y;
        g.disableScissor();
        return Math.max(0, contentHeight);
    }

    private int eligibilityBody(GuiGraphics g, int mx, int my, int x, int y, int w) {
        CompoundTag e = eligibility;
        y = title(g, Component.translatable("borderlink.pass.k.journey_to", e.getCompound("destination").getString("name")), x, y);
        ListTag results = e.getList("results", Tag.TAG_COMPOUND);
        if (e.getBoolean("no_documents")) {
            y = para(g, Component.translatable("borderlink.pass.k.no_documents"), x, y, w, WARN);
            ListTag next = e.getList("next", Tag.TAG_COMPOUND);
            for (int i = 0; i < next.size(); i++) y = para(g, Component.literal("› ").append(Component.translatable(next.getCompound(i).getString("key"), PassUi.args(next.getCompound(i), "args"))), x, y + 2, w, TEXT);
        }
        for (int i = 0; i < results.size(); i++) {
            CompoundTag r = results.getCompound(i);
            CompoundTag p = r.getCompound("passport");
            boolean ok = r.getBoolean("admitted");
            int top = y;
            y += 4;
            g.drawString(font, PassUi.clip(font, Component.literal(p.getCompound("country").getString("name") + " · " + p.getString("serial")), w - 90), x + 8, y, TEXT, false);
            Component chip = Component.translatable(ok ? "borderlink.pass.k.admitted" : "borderlink.pass.k.not_admitted");
            chip(g, x + w - 8 - font.width(chip) - 8, y - 1, chip, ok ? GOOD : BAD);
            y += 13;
            if (!ok) y = para(g, Component.translatable(r.getString("denial"), PassUi.args(r, "denial_args")), x + 8, y, w - 16, BAD);
            else if (r.getLong("stay_until") > 0) y = para(g, Component.translatable("borderlink.pass.k.stay_until", PassUi.utc(r.getLong("stay_until"))), x + 8, y, w - 16, DIM);
            ListTag next = r.getList("next", Tag.TAG_COMPOUND);
            for (int n = 0; n < next.size(); n++) y = para(g, Component.literal("› ").append(Component.translatable(next.getCompound(n).getString("key"), PassUi.args(next.getCompound(n), "args"))), x + 8, y + 2, w - 16, ok ? GOOD : TEXT);
            y += 5;
            PassUi.panel(g, x, top, w, y - top, 0x00000000, ok ? 0xFF2C6B48 : 0xFF6B3A36);
            y += 5;
        }
        ListTag revoked = e.getList("revoked", Tag.TAG_STRING);
        for (int i = 0; i < revoked.size(); i++) y = para(g, Component.translatable("borderlink.pass.k.revoked_note", revoked.getString(i)), x, y, w, BAD);
        if (e.getBoolean("lanes_withheld")) {
            y = title(g, Component.translatable("borderlink.pass.k.lanes"), x, y + 4);
            y = para(g, Component.translatable("borderlink.pass.k.lanes_withheld"), x, y, w, DIM);
        }
        if (e.contains("lanes")) {
            y = title(g, Component.translatable("borderlink.pass.k.lanes"), x, y + 4);
            ListTag lanes = e.getList("lanes", Tag.TAG_COMPOUND);
            if (lanes.isEmpty()) y = para(g, Component.translatable("borderlink.pass.k.lanes_none"), x, y, w, DIM);
            for (int i = 0; i < lanes.size(); i++) {
                CompoundTag l = lanes.getCompound(i);
                boolean open = l.getBoolean("open");
                PassUi.panel(g, x, y, w, 30, PANEL, EDGE);
                g.drawString(font, PassUi.clip(font, Component.literal(l.getString("checkpoint")), w - 90), x + 8, y + 4, TEXT, false);
                Component st = Component.translatable(open ? "borderlink.pass.k.lane_open" : "borderlink.pass.k.lane_closed");
                chip(g, x + w - 8 - font.width(st) - 8, y + 3, st, open ? GOOD : WARN);
                Component sub = Component.translatable("borderlink.pass.k.lane_detail", Component.translatable("borderlink.pass.lane." + l.getString("category").toLowerCase(Locale.ROOT)), l.getInt("distance"), l.getInt("x"), l.getInt("z"));
                g.drawString(font, PassUi.clip(font, sub, w - 16), x + 8, y + 17, DIM, false);
                y += 33;
            }
            y = para(g, Component.translatable("borderlink.pass.k.lane_note"), x, y + 2, w, DIM);
        }
        return y;
    }

    // ---- requirements

    private int requirementsSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        int y0 = y;
        y = title(g, Component.translatable("borderlink.pass.k.requirements_title"), x, y);
        if (requirements == null) return para(g, Component.translatable("borderlink.pass.k.checking"), x, y, w, DIM) - y0;
        y = para(g, Component.translatable("borderlink.pass.k.requirements_of", requirements.getCompound("country").getString("name")), x, y, w, DIM);
        ListTag lines = requirements.getList("lines", Tag.TAG_COMPOUND);
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag l = lines.getCompound(i);
            List<String> args = new ArrayList<>();
            for (Object o : PassUi.args(l, "args")) args.add(String.valueOf(o));
            y = para(g, Component.literal("• ").append(Fmt.line(new PolicySummary.Line(l.getString("key"), args))), x, y + 3, w, TEXT);
        }
        y = para(g, Component.translatable("borderlink.pass.k.requirements_note"), x, y + 8, w, DIM);
        return y - y0;
    }

    // ---- confirmation / processing / result overlay

    private void overlay(GuiGraphics g, int mx, int my) {
        g.fill(1, 1, W - 1, H - 1, 0xB0000000);
        int w = 280, h = 110, x = (W - w) / 2, y = (H - h) / 2;
        PassUi.panel(g, x, y, w, h, PANEL, accent());
        switch (phase) {
            case CONFIRM -> {
                g.drawString(font, PassUi.clip(font, pending.title(), w - 20), x + 10, y + 10, TEXT, false);
                para(g, pending.detail(), x + 10, y + 26, w - 20, DIM);
                button(g, mx, my, x + 10, y + h - 24, 120, 16, Component.translatable("borderlink.pass.k.confirm"), true, this::confirm);
                button(g, mx, my, x + w - 130, y + h - 24, 120, 16, Component.translatable("borderlink.pass.k.cancel"), true, () -> { phase = Phase.BROWSE; pending = null; });
            }
            case PROCESSING -> {
                g.drawString(font, Component.translatable("borderlink.pass.k.processing"), x + 10, y + 10, TEXT, false);
                int t = (int) ((System.currentTimeMillis() / 120) % 20);
                g.fill(x + 10, y + 40, x + w - 10, y + 46, 0xFF22394A);
                int bx = x + 10 + t * (w - 20 - 40) / 19;
                g.fill(bx, y + 40, bx + 40, y + 46, accent());
                para(g, Component.translatable("borderlink.pass.k.processing_note"), x + 10, y + 60, w - 20, DIM);
            }
            case RESULT -> {
                int col = resultOk ? GOOD : BAD;
                g.fill(x + 1, y + 1, x + 5, y + h - 1, col);
                g.drawString(font, Component.translatable(resultOk ? "borderlink.pass.k.done" : "borderlink.pass.k.failed"), x + 12, y + 10, col, false);
                para(g, resultText, x + 12, y + 26, w - 24, TEXT);
                if (resultOk && pending != null && (pending.op().equals("k_apply") || pending.op().equals("k_renew") || pending.op().equals("k_replace")))
                    para(g, Component.translatable("borderlink.pass.k.item_note"), x + 12, y + 56, w - 24, DIM);
                button(g, mx, my, x + w - 90, y + h - 24, 80, 16, Component.translatable("borderlink.pass.k.ok"), true, () -> { phase = Phase.BROWSE; pending = null; });
            }
            default -> { }
        }
    }
}
