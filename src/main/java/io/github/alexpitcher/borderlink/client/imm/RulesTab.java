package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Row;
import io.github.alexpitcher.borderlink.core.immigration.Rule;
import io.github.alexpitcher.borderlink.core.immigration.Subject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Who needs what to enter. A rule for a country wins over any group's rule; groups are consulted in the order of the Groups tab (the first
 * wins); everyone else gets the fallback. The list shows the rules as they apply, the editor below sets one rule at a time.
 */
final class RulesTab extends Tab {

    private final ListBox<Row> list = new ListBox<>();
    private Subject subject;
    private Access access = Access.VISA_FREE;
    private int stay, transit;

    private record Label(Component text, int x, int y) {}

    private final List<Label> labels = new ArrayList<>();

    RulesTab(ImmigrationScreen s) { super(s); }

    private List<Subject> candidates() {
        List<Subject> out = new ArrayList<>();
        for (Group g : s.draft().groups()) out.add(Subject.group(g.id()));
        for (var c : s.view().countries()) if (!c.id().equals(s.view().country())) out.add(Subject.country(c.id()));
        return out;
    }

    private Component name(Subject sub) {
        if (sub.kind() == Subject.Kind.GROUP) { Group g = s.draft().group(sub.id()); return Component.translatable("borderlink.imm.group_label", g == null ? sub.id() : g.name()); }
        return Component.literal(s.view().nameOf(sub.id()));
    }

    private void load(Subject sub) {
        subject = sub;
        Rule r = s.draft().ruleFor(sub);
        if (r != null) { access = r.access(); stay = r.stayDays(); transit = r.transitHours(); }
    }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        ImmigrationPolicy d = s.draft();
        List<Subject> cand = candidates();
        if (subject == null || !cand.contains(subject)) { if (cand.isEmpty()) subject = null; else load(cand.get(0)); }

        // fallback line
        Rule fb = d.fallback();
        int ctl = Math.min(120, w / 3);
        cycle(() -> Fmt.access(s.draft().fallback().access()), x + w - ctl - 50 - 14, y, ctl, () -> s.edit(p -> p.withFallback(new Rule(next(p.fallback().access()), p.fallback().stayDays(), p.fallback().transitHours()))));
        number(x + w - 50, y, 50, fb.stayDays(), 3650, v -> s.edit(p -> p.withFallback(new Rule(p.fallback().access(), v, p.fallback().transitHours()))));

        int top = y + 24;
        int listH = h - 24 - 64;
        list.bounds(x, top, w, Math.max(36, listH));
        list.title(Component.translatable("borderlink.imm.rules.title"));
        list.empty = Component.translatable("borderlink.imm.rules.empty");
        list.text = r -> Component.empty().append(name(r.subject())).append(" → ").append(Fmt.access(r.rule().access())).append(r.rule().unlimitedStay() || r.rule().access().ordinal() > Access.VISA_FREE.ordinal() ? Component.empty() : Component.literal(" · " + r.rule().stayDays() + "d"));
        list.colour = r -> r.rule().access() == Access.PROHIBITED ? Palette.BAD : r.rule().access().ordinal() <= Access.VISA_FREE.ordinal() ? Palette.OK : Palette.WARN;
        list.set(d.rows());

        int ey = top + list.h + 4;
        labels.clear();
        if (subject == null) return;
        int sw = Math.max(80, w * 11 / 20 - 2);
        cycle(() -> name(subject), x, ey, sw, () -> { var c = candidates(); load(c.get((c.indexOf(subject) + 1) % c.size())); s.rebuild(); });
        cycle(() -> Fmt.access(access), x + sw + 4, ey, w - sw - 4, () -> access = next(access));
        var font = s.font();
        Component stayL = Component.translatable("borderlink.imm.rules.stay"), transitL = Component.translatable("borderlink.imm.rules.transit");
        int lx = x, fx = lx + font.width(stayL) + 4;
        labels.add(new Label(stayL, lx, ey + 24));
        number(fx, ey + 20, 40, stay, 3650, v -> stay = v);
        int lx2 = fx + 40 + 10, fx2 = lx2 + font.width(transitL) + 4;
        labels.add(new Label(transitL, lx2, ey + 24));
        number(fx2, ey + 20, 36, transit, 720, v -> transit = v);
        boolean has = d.ruleFor(subject) != null;
        int bw = Math.min(110, (w - 8) / 2);
        button(Component.translatable(has ? "borderlink.imm.rules.update" : "borderlink.imm.rules.add"), x, ey + 40, bw, this::commit);
        Subject sub = subject;
        var rm = button(Component.translatable("borderlink.imm.rules.remove"), x + bw + 4, ey + 40, bw, () -> s.edit(p -> p.withRows(p.rows().stream().filter(r -> !r.subject().equals(sub)).toList())));
        rm.active = has;
    }

    private static Access next(Access a) { return Access.values()[(a.ordinal() + 1) % Access.values().length]; }

    private void commit() {
        Subject sub = subject;
        Rule rule = new Rule(access, stay, transit);
        s.edit(p -> {
            List<Row> rows = new ArrayList<>(p.rows());
            rows.removeIf(r -> r.subject().equals(sub));
            rows.add(new Row(sub, rule));
            return p.withRows(rows);
        });
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (list.click(mx, my)) { Row r = list.selectedRow(); if (r != null) { load(r.subject()); s.rebuild(); } return true; }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return list.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        int ctl = Math.min(120, w / 3);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.rules.fallback"), w - ctl - 70), x, y + 4, Palette.TEXT, false);
        g.drawString(font, Component.translatable("borderlink.imm.rules.days_short"), x + w - 50 - 10, y + 4, Palette.TEXT_DIM, false);
        list.render(g, font, mx, my);
        for (Label l : labels) g.drawString(font, l.text(), l.x(), l.y(), Palette.TEXT_DIM, false);
    }
}
