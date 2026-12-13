package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The traveller's side: at a passport kiosk, see what this country requires of the passport you hold and get the authorization it needs
 * on the spot (an ETA or a visa). Eligible applicants are issued one immediately; when you cannot, the reason is spelled out. Nothing is
 * decided here: the server checks the passport is yours and valid, the country's offer, its rules, and any restriction, for every press.
 */
public final class TravelScreen extends Screen {

    private CompoundTag view;
    private Component status = Component.empty();
    private int statusColour = Palette.TEXT_DIM;
    private long statusUntil;
    private UUID chosen;
    private final ListBox<Authorization> held = new ListBox<>();
    private int px, py, pw, ph;
    private long now;

    TravelScreen(CompoundTag view) {
        super(Component.translatable("borderlink.imm.kiosk.title"));
        this.view = view;
        this.now = view.getLong("now");
    }

    void onView(CompoundTag v) {
        view = v;
        now = v.getLong("now");
        if (v.hasUUID("passport")) chosen = v.getUUID("passport");
        rebuildWidgets();
    }

    void say(Component text, boolean ok) {
        status = text;
        statusColour = ok ? Palette.OK : Palette.BAD;
        statusUntil = System.currentTimeMillis() + 7000;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 380);
        ph = Math.min(height - 12, 240);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int x = px + 10, w = pw - 20, y = py + 24;
        if (view.getString("country").isEmpty() || view.getList("passports", Tag.TAG_COMPOUND).isEmpty()) {
            addRenderableWidget(Button.builder(Component.translatable("borderlink.imm.back"), b -> onClose()).bounds(px + pw - 90, py + ph - 22, 80, 16).build());
            return;
        }
        var passports = view.getList("passports", Tag.TAG_COMPOUND);
        if (passports.size() > 1) {
            addRenderableWidget(Button.builder(passportLabel(), b -> nextPassport()).bounds(x, y, w, 16).build());
        }
        y += 20;
        int oy = y + 34;
        var offers = view.getList("offers", Tag.TAG_COMPOUND);
        for (int i = 0; i < offers.size(); i++) {
            CompoundTag o = offers.getCompound(i);
            AuthKind kind = AuthKind.valueOf(o.getString("kind"));
            String blocked = o.getString("blocked");
            Button b = Button.builder(Component.translatable("borderlink.imm.kiosk.apply", Fmt.kind(kind), o.getInt("validity")), btn -> apply(kind)).bounds(x, oy, w, 16).build();
            b.active = blocked.isEmpty();
            if (!blocked.isEmpty()) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(blocked, view.getString("country_name"))));
            addRenderableWidget(b);
            oy += 20;
        }
        List<Authorization> mine = new ArrayList<>();
        for (Tag t : view.getList("held", Tag.TAG_COMPOUND)) mine.add(ImmigrationNbt.readAuthorization((CompoundTag) t));
        int hy = Math.max(oy + 12, py + ph - 22 - 64);
        held.bounds(x, hy, w, Math.max(26, py + ph - 26 - hy));
        held.title(Component.translatable("borderlink.imm.kiosk.held", view.getString("country_name")));
        held.empty = Component.translatable("borderlink.imm.kiosk.held_empty");
        held.text = z -> Component.empty().append(Fmt.kind(z.kind())).append(" · ").append(Fmt.status(z.statusAt(now))).append(" · " + Fmt.date(z.validUntil()) + (z.entries() == 0 ? "" : " · " + z.used() + "/" + z.entries()));
        held.colour = z -> Fmt.colour(z.statusAt(now));
        held.set(mine);
        addRenderableWidget(Button.builder(Component.translatable("borderlink.imm.back"), b -> onClose()).bounds(px + pw - 90, py + ph - 20, 80, 16).build());
    }

    private Component passportLabel() {
        var passports = view.getList("passports", Tag.TAG_COMPOUND);
        for (int i = 0; i < passports.size(); i++) {
            CompoundTag p = passports.getCompound(i);
            if (p.getUUID("id").equals(view.hasUUID("passport") ? view.getUUID("passport") : null)) return Component.translatable("borderlink.imm.kiosk.passport", p.getString("country_name"), p.getString("serial"));
        }
        return Component.translatable("borderlink.imm.kiosk.passport", "?", "?");
    }

    private void nextPassport() {
        var passports = view.getList("passports", Tag.TAG_COMPOUND);
        int i = 0;
        for (; i < passports.size(); i++) if (passports.getCompound(i).getUUID("id").equals(chosen)) break;
        CompoundTag t = new CompoundTag();
        t.putUUID("passport", passports.getCompound((i + 1) % passports.size()).getUUID("id"));
        ImmClient.send("k_view", t);
    }

    private void apply(AuthKind kind) {
        CompoundTag t = new CompoundTag();
        t.putUUID("passport", view.getUUID("passport"));
        t.putString("kind", kind.name());
        ImmClient.send("k_apply", t);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) { return held.wheel(mx, my, delta) || super.mouseScrolled(mx, my, delta); }

    @Override
    public void onClose() {
        ImmClient.send("close", new CompoundTag());
        ImmClient.finished(this);
        super.onClose();
    }

    @Override
    public void removed() { ImmClient.send("close", new CompoundTag()); ImmClient.finished(this); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(px, py, px + pw, py + ph, Palette.PANEL);
        g.renderOutline(px, py, pw, ph, Palette.PANEL_EDGE);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.kiosk.heading", view.getString("country_name")), pw - 20), px + 10, py + 8, Palette.TEXT, false);
        int x = px + 10, w = pw - 20;
        if (view.getString("country").isEmpty()) { g.drawCenteredString(font, Component.translatable("borderlink.dash.restricted"), px + pw / 2, py + ph / 2, Palette.TEXT_DIM); super.render(g, mx, my, pt); return; }
        if (view.getList("passports", Tag.TAG_COMPOUND).isEmpty()) {
            for (Component line : Fmt.wrap(font, Component.translatable("borderlink.imm.kiosk.no_passport", view.getString("country_name")), w)) { }
            int ly = py + 34;
            for (Component line : Fmt.wrap(font, Component.translatable("borderlink.imm.kiosk.no_passport", view.getString("country_name")), w)) { g.drawString(font, line, x, ly, Palette.TEXT_DIM, false); ly += 10; }
            super.render(g, mx, my, pt);
            return;
        }
        int y = py + 24 + 20;
        if (view.getList("passports", Tag.TAG_COMPOUND).size() == 1) {
            g.drawString(font, Fmt.clip(font, passportLabel(), w), x, y - 16, Palette.TEXT_DIM, false);
        }
        Component need;
        if (view.getBoolean("own")) need = Component.translatable("borderlink.imm.kiosk.own", view.getString("country_name"));
        else if (view.getBoolean("restricted")) need = Component.translatable("borderlink.imm.kiosk.restricted", view.getString("country_name"));
        else need = Component.translatable("borderlink.imm.kiosk.need", view.getString("country_name"), Fmt.access(Access.valueOf(view.getString("access").toUpperCase(Locale.ROOT))));
        int ly = y;
        for (Component line : Fmt.wrap(font, need, w)) { g.drawString(font, line, x, ly, Palette.TEXT, false); ly += 10; }
        if (view.getList("offers", Tag.TAG_COMPOUND).isEmpty() && !view.getBoolean("own")) {
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.kiosk.no_offers", view.getString("country_name")), w), x, y + 34, Palette.TEXT_DIM, false);
        }
        held.render(g, font, mx, my);
        super.render(g, mx, my, pt);
        boolean show = System.currentTimeMillis() < statusUntil;
        if (show) g.drawString(font, Fmt.clip(font, status, w - 90), x, py + ph - 16, statusColour, false);
    }
}
