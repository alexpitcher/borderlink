package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.PolicySummary;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** The saved versions of this country's policy (each decision at a gate records the revision it used) and the recent changes made here. A version can be loaded as the draft. */
final class HistoryTab extends Tab {

    private final ListBox<ImmView.Version> versions = new ListBox<>();
    private final ListBox<ImmView.AuditLine> audit = new ListBox<>();
    private long selected = -1;
    private int scroll;

    HistoryTab(ImmigrationScreen s) { super(s); }

    private ImmView.Version selectedVersion() {
        for (var v : s.view().history()) if (v.revision() == selected) return v;
        return null;
    }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        int lw = w * 2 / 5;
        int auditH = Math.min(52, h / 3);
        int topH = h - auditH - 22;
        versions.bounds(x, y, lw, topH);
        versions.title(Component.translatable("borderlink.imm.history.title"));
        versions.empty = Component.translatable("borderlink.imm.history.empty");
        versions.text = v -> Component.translatable("borderlink.imm.history.row", v.revision(), Fmt.date(v.at()), v.by());
        versions.set(s.view().history());
        versions.selected = selectedVersion() == null ? -1 : s.view().history().indexOf(selectedVersion());
        audit.bounds(x, y + topH + 4, w, auditH);
        audit.title(Component.translatable("borderlink.imm.history.audit"));
        audit.empty = Component.translatable("borderlink.imm.history.audit_empty");
        audit.text = a -> Component.literal(Fmt.date(a.at()) + " · " + a.by() + " · " + a.what());
        audit.set(s.view().audit());
        Button restore = button(Component.translatable("borderlink.imm.history.restore"), x + lw + 6, y + h - 18, w - lw - 6, () -> {
            var v = selectedVersion();
            if (v != null) { s.setDraft(v.policy()); s.say(Component.translatable("borderlink.imm.history.restored", v.revision()), true); s.show(ImmigrationScreen.TabId.SUMMARY); }
        });
        restore.active = selectedVersion() != null;
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (versions.click(mx, my)) { var v = versions.selectedRow(); selected = v == null ? -1 : v.revision(); scroll = 0; s.rebuild(); return true; }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) {
        if (versions.wheel(mx, my, delta) || audit.wheel(mx, my, delta)) return true;
        if (mx > x + w * 2 / 5) { scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2); return true; }
        return false;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        versions.render(g, font, mx, my);
        audit.render(g, font, mx, my);
        int rx = x + w * 2 / 5 + 6, rw = w - w * 2 / 5 - 6, top = y, bottom = versions.y + versions.h;
        g.fill(rx, top, rx + rw, bottom, Palette.MAP_BG);
        g.renderOutline(rx, top, rw, bottom - top, Palette.PANEL_EDGE);
        var v = selectedVersion();
        if (v == null) { g.drawCenteredString(font, Fmt.clip(font, Component.translatable("borderlink.imm.history.select"), rw - 6), rx + rw / 2, top + 14, Palette.TEXT_DIM); return; }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("borderlink.imm.history.saved_by", v.by(), Fmt.time(v.at())).withStyle(net.minecraft.ChatFormatting.GRAY));
        for (PolicySummary.Line l : PolicySummary.of(v.policy(), s.view()::nameOf)) lines.add(Fmt.line(l));
        int ly = top + 3, idx = 0;
        for (Component line : lines) for (Component part : Fmt.wrap(font, line, rw - 10)) {
            if (idx++ < scroll) continue;
            if (ly + 9 > bottom) return;
            g.drawString(font, part, rx + 4, ly, Palette.TEXT, false);
            ly += 10;
        }
    }
}
