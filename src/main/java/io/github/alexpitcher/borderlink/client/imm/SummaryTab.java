package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.core.immigration.Held;
import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.PolicyResolver;
import io.github.alexpitcher.borderlink.core.immigration.PolicySummary;
import io.github.alexpitcher.borderlink.core.immigration.Preset;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The first page: pick a preset (or see that the policy is custom), the few switches every policy has, the policy in plain words, and an
 * example passenger to try it on. Nothing needs the other tabs: a new country is fully usable on Passport Control without opening them.
 */
final class SummaryTab extends Tab {

    private static final Preset[] PRESETS = {Preset.OPEN_BORDERS, Preset.PASSPORT_CONTROL, Preset.REGIONAL_UNION, Preset.CONTROLLED_IMMIGRATION};

    private String nationality = "";
    private Held held = Held.NOTHING;
    private AuthKind kind = AuthKind.TOURIST_VISA;
    private int scroll;
    private int colX, colW, colY, colH;

    SummaryTab(ImmigrationScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        ImmigrationPolicy d = s.draft();
        int bw = (w - 9) / 4, bx = x;
        for (Preset p : PRESETS) {
            Preset target = p;
            button(Fmt.preset(p.name()), bx, y, bw, () -> choosePreset(target));
            bx += bw + 3;
        }
        int third = (w - 6) / 3;
        cycle(() -> Component.translatable("borderlink.imm.flag.documents", yes(d().documentRequired())), x, y + 20, third, () -> s.edit(p -> p.withFlags(!p.documentRequired(), p.ownNationalsAdmitted(), p.minValidityDays(), p.residentsExempt())));
        cycle(() -> Component.translatable("borderlink.imm.flag.own", yes(d().ownNationalsAdmitted())), x + third + 3, y + 20, third, () -> s.edit(p -> p.withFlags(p.documentRequired(), !p.ownNationalsAdmitted(), p.minValidityDays(), p.residentsExempt())));
        cycle(() -> Component.translatable("borderlink.imm.flag.residents", yes(d().residentsExempt())), x + 2 * (third + 3), y + 20, third, () -> s.edit(p -> p.withFlags(p.documentRequired(), p.ownNationalsAdmitted(), p.minValidityDays(), !p.residentsExempt())));
        int labelW = Math.min(w - 60, s.font().width(Component.translatable("borderlink.imm.flag.min_validity")) + 6);
        number(x + labelW, y + 40, 44, d.minValidityDays(), 3650, v -> s.edit(p -> p.withFlags(p.documentRequired(), p.ownNationalsAdmitted(), v, p.residentsExempt())));

        colY = y + 62;
        colH = h - 62;
        colW = (w - 8) / 2;
        colX = x;
        int rx = x + colW + 8;
        if (nationality.isEmpty() || s.view().countries().stream().noneMatch(c -> c.id().equals(nationality))) nationality = firstForeign();
        cycle(() -> Component.translatable("borderlink.imm.preview.nationality", s.view().nameOf(nationality)), rx, colY + 12, w - colW - 8, this::nextNationality);
        cycle(() -> Component.translatable("borderlink.imm.preview.holds", Component.translatable("borderlink.imm.held." + held.name().toLowerCase(Locale.ROOT))), rx, colY + 30, w - colW - 8, () -> { held = Held.values()[(held.ordinal() + 1) % Held.values().length]; s.requestPreview(); });
        if (held != Held.NOTHING) {
            cycle(() -> Component.translatable("borderlink.imm.preview.document", Fmt.kind(kind)), rx, colY + 48, w - colW - 8, () -> { kind = AuthKind.values()[(kind.ordinal() + 1) % AuthKind.values().length]; s.requestPreview(); });
        }
    }

    private ImmigrationPolicy d() { return s.draft(); }

    private static Component yes(boolean b) { return Component.translatable(b ? "borderlink.imm.yes" : "borderlink.imm.no"); }

    private String firstForeign() {
        return s.view().countries().stream().map(ImmView.Country::id).filter(id -> !id.equals(s.view().country())).findFirst().orElse(s.view().country());
    }

    private void nextNationality() {
        var all = s.view().countries();
        int i = 0;
        for (; i < all.size(); i++) if (all.get(i).id().equals(nationality)) break;
        nationality = all.get((i + 1) % all.size()).id();
        s.requestPreview();
    }

    private void choosePreset(Preset p) {
        Runnable apply = () -> s.setDraft(ImmigrationPolicy.preset(p, s.view().country()));
        if (s.draft().preset() == p && !s.dirty()) return;
        if (s.dirty() || s.draft().preset() == Preset.CUSTOM) s.confirm(Component.translatable("borderlink.imm.preset_title"), Component.translatable("borderlink.imm.preset_body", Fmt.preset(p.name())), apply);
        else apply.run();
    }

    void sendPreview() {
        if (nationality.isEmpty()) return;
        CompoundTag t = new CompoundTag();
        t.put("policy", io.github.alexpitcher.borderlink.persist.ImmigrationNbt.write(s.draft()));
        t.putString("nationality", nationality);
        t.putString("held", held.name());
        t.putString("kind", kind.name());
        s.send("preview", t);
    }

    @Override
    void onPreview(CompoundTag t) {}

    @Override
    boolean wheel(double mx, double my, double delta) {
        if (mx >= colX && mx < colX + colW && my >= colY) { scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2); return true; }
        return false;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        ImmigrationPolicy d = s.draft();
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == d.preset()) {
                int bw = (w - 9) / 4;
                g.renderOutline(x + i * (bw + 3) - 1, y - 1, bw + 2, 18, Palette.ACCENT);
            }
        }
        if (d.preset() == Preset.CUSTOM) g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.custom_policy"), w), x, y + 18 + 2 + 0, Palette.WARN, false);
        g.drawString(font, Component.translatable("borderlink.imm.flag.min_validity"), x, y + 44, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.imm.days_suffix"), x + Math.min(w - 60, font.width(Component.translatable("borderlink.imm.flag.min_validity")) + 6) + 48, y + 44, Palette.TEXT_DIM, false);

        // left: the policy in words, conflicts first
        g.fill(colX, colY, colX + colW, colY + colH, Palette.MAP_BG);
        g.drawString(font, Component.translatable("borderlink.imm.says"), colX + 3, colY + 2, Palette.ACCENT, false);
        List<Component> lines = new ArrayList<>();
        List<String> ids = s.view().countries().stream().map(ImmView.Country::id).toList();
        for (var c : PolicyResolver.conflicts(d, ids)) {
            Group win = d.group(c.winner());
            lines.add(Component.translatable("borderlink.imm.conflict", s.view().nameOf(c.nationalityId()), win == null ? c.winner() : win.name()).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        for (PolicySummary.Line l : PolicySummary.of(d, s.view()::nameOf)) lines.add(Fmt.line(l));
        int ly = colY + 14, bottom = colY + colH - 2;
        int idx = 0;
        for (Component line : lines) {
            for (Component part : Fmt.wrap(font, line, colW - 12)) {
                if (idx++ < scroll) continue;
                if (ly + 9 > bottom) break;
                g.drawString(font, part, colX + 6, ly, Palette.TEXT, false);
                ly += 10;
            }
        }
        if (scroll > 0) g.drawString(font, "▲", colX + colW - 9, colY + 2, Palette.TEXT_DIM, false);
        if (ly + 9 > bottom) g.drawString(font, "▼", colX + colW - 9, colY + colH - 10, Palette.TEXT_DIM, false);
        g.renderOutline(colX, colY, colW, colH, Palette.PANEL_EDGE);

        // right: the example passenger
        int rx = x + colW + 8, rw = w - colW - 8;
        g.drawString(font, Component.translatable("borderlink.imm.preview.title"), rx, colY + 2, Palette.ACCENT, false);
        int ry = colY + 48 + (held != Held.NOTHING ? 20 : 2);
        CompoundTag p = s.lastPreview;
        if (p == null || !p.getBoolean("valid")) {
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.preview.loading"), rw), rx, ry + 2, Palette.TEXT_DIM, false);
            return;
        }
        boolean ok = p.getBoolean("admitted");
        String denial = p.getString("denial");
        Component head = ok ? Component.translatable("borderlink.imm.preview.admitted", Fmt.access(io.github.alexpitcher.borderlink.core.immigration.Access.valueOf(p.getString("access").toUpperCase(Locale.ROOT))))
                : Component.translatable("borderlink.imm.preview.refused", Component.translatable("borderlink.bms.reason." + denial.substring(denial.lastIndexOf('.') + 1)));
        for (Component part : Fmt.wrap(font, head, rw - 4)) { g.drawString(font, part, rx + 2, ry, ok ? Palette.OK : Palette.BAD, false); ry += 10; }
        if (ok && p.getLong("stay_until") > 0) { g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.preview.until", Fmt.date(p.getLong("stay_until"))), rw), rx + 2, ry, Palette.TEXT_DIM, false); ry += 10; }
        ry += 2;
        for (Tag t : p.getList("steps", Tag.TAG_COMPOUND)) {
            CompoundTag step = (CompoundTag) t;
            List<String> args = new ArrayList<>();
            for (Tag a : step.getList("args", Tag.TAG_STRING)) args.add(a.getAsString());
            for (Component part : Fmt.wrap(font, StepText.of(step.getString("key"), args, d), rw - 10)) {
                if (ry + 9 > colY + colH) return;
                g.drawString(font, part, rx + 6, ry, Palette.TEXT_DIM, false);
                ry += 10;
            }
        }
    }
}
