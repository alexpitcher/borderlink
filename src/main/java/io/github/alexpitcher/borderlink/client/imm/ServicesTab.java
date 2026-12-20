package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * International railway services that asked this country for approval (ADR 0016, #234). The administrator approves, denies, or withdraws an earlier approval;
 * the server checks who may answer for this country and what transition is allowed, so the buttons only mirror what it will accept.
 */
final class ServicesTab extends Tab {

    private final ListBox<ImmView.Service> list = new ListBox<>();
    private String selected = "";
    private String reason = "";

    ServicesTab(ImmigrationScreen s) { super(s); }

    private ImmView.Service selectedService() {
        for (var v : s.view().services()) if (v.id().equals(selected)) return v;
        return null;
    }

    private static Component state(String name) { return Component.translatable("borderlink.imm.services.state." + name.toLowerCase(Locale.ROOT)); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        int lw = w * 2 / 5;
        list.bounds(x, y, lw, h);
        list.title(Component.translatable("borderlink.imm.services.title"));
        list.empty = Component.translatable("borderlink.imm.services.empty");
        list.text = v -> Component.translatable("borderlink.imm.services.row", v.id(), state(v.state()));
        list.colour = v -> switch (v.state()) { case "APPROVED" -> 0xFF4CD964; case "DENIED", "WITHDRAWN" -> 0xFFFF5A5A; default -> 0xFFFFB020; };
        list.set(s.view().services());
        var sel = selectedService();
        list.selected = sel == null ? -1 : s.view().services().indexOf(sel);
        int rx = x + lw + 6, rw = w - lw - 6;
        if (sel == null) return;
        text(rx, y + h - 40, rw, 120, reason, Component.translatable("borderlink.imm.services.reason"), t -> reason = t);
        boolean requested = sel.state().equals("REQUESTED"), approved = sel.state().equals("APPROVED");
        int bw = (rw - 8) / 3;
        Button approve = button(Component.translatable("borderlink.imm.services.approve"), rx, y + h - 18, bw, () -> decide("APPROVED"));
        approve.active = !approved;
        Button deny = button(Component.translatable("borderlink.imm.services.deny"), rx + bw + 4, y + h - 18, bw, () -> decide("DENIED"));
        deny.active = requested;
        Button withdraw = button(Component.translatable("borderlink.imm.services.withdraw"), rx + 2 * (bw + 4), y + h - 18, bw,
                () -> s.confirm(Component.translatable("borderlink.imm.services.withdraw_title"), Component.translatable("borderlink.imm.services.withdraw_note"), () -> decide("WITHDRAWN")));
        withdraw.active = approved;
    }

    private void decide(String to) {
        var sel = selectedService();
        if (sel == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("service", sel.id());
        t.putString("state", to);
        t.putString("reason", reason);
        s.send("decide_service", t);
        reason = "";
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (list.click(mx, my)) { var v = list.selectedRow(); selected = v == null ? "" : v.id(); reason = ""; s.rebuild(); return true; }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return list.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        list.render(g, font, mx, my);
        int lw = w * 2 / 5, rx = x + lw + 6, rw = w - lw - 6, bottom = y + h - 44;
        g.fill(rx, y, rx + rw, bottom, Palette.MAP_BG);
        g.renderOutline(rx, y, rw, bottom - y, Palette.PANEL_EDGE);
        var v = selectedService();
        if (v == null) { g.drawCenteredString(font, Fmt.clip(font, Component.translatable("borderlink.imm.services.select"), rw - 6), rx + rw / 2, y + 14, Palette.TEXT_DIM); return; }
        int ly = y + 4;
        g.drawString(font, Fmt.clip(font, Component.literal(v.id()), rw - 8), rx + 4, ly, Palette.TEXT, false);
        ly += 12;
        g.drawString(font, Fmt.clip(font, state(v.state()), rw - 8), rx + 4, ly, Palette.TEXT, false);
        ly += 12;
        List<Component> lines = new java.util.ArrayList<>();
        lines.add(Component.translatable("borderlink.imm.services.requested_by", v.requestedBy().isEmpty() ? "—" : v.requestedBy(), Fmt.time(v.requestedAt())));
        if (v.decidedAt() > 0) lines.add(Component.translatable("borderlink.imm.services.decided_by", v.decidedBy(), Fmt.time(v.decidedAt())));
        if (!v.reason().isEmpty()) lines.add(Component.translatable("borderlink.imm.services.noted", v.reason()));
        lines.add(Component.translatable("borderlink.imm.services.others", v.others().isEmpty() ? "—" : v.others()));
        for (Component line : lines) for (Component part : Fmt.wrap(font, line, rw - 10)) {
            if (ly + 9 > bottom) return;
            g.drawString(font, part, rx + 4, ly, Palette.TEXT_DIM, false);
            ly += 10;
        }
    }
}
