package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Offer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * How this country issues visas and ETAs: whether it offers each kind, how long it is valid (real days), how long the holder may stay after
 * each entry, how many entries it carries (1 = single entry, consumed when an entry is completed), and who may apply. Eligible applicants
 * are issued one immediately at a kiosk; there is no approval step.
 */
final class OffersTab extends Tab {

    private static final List<AuthKind> KINDS = List.of(AuthKind.TOURIST_VISA, AuthKind.WORK_VISA, AuthKind.TRANSIT_VISA, AuthKind.ETA);

    private final ListBox<AuthKind> kinds = new ListBox<>();
    private final ListBox<ImmView.Country> eligible = new ListBox<>();
    private AuthKind selected = AuthKind.TOURIST_VISA;
    private final List<Label> labels = new ArrayList<>();

    private record Label(Component text, int x, int y) {}

    OffersTab(ImmigrationScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        labels.clear();
        int lw = Math.min(130, w / 3), rw = w - lw - 6;
        kinds.bounds(x, y, lw, KINDS.size() * ListBox.ROW_H + 14);
        kinds.title(Component.translatable("borderlink.imm.offers.title"));
        kinds.text = k -> Component.literal(s.draft().offer(k).enabled() ? "✔ " : "   ").append(Fmt.kind(k));
        kinds.colour = k -> s.draft().offer(k).enabled() ? Palette.OK : Palette.TEXT_DIM;
        kinds.set(KINDS);
        kinds.selected = KINDS.indexOf(selected);

        Offer o = s.draft().offer(selected);
        int rx = x + lw + 6, ry = y;
        cycle(() -> Component.translatable(s.draft().offer(selected).enabled() ? "borderlink.imm.offers.on" : "borderlink.imm.offers.off", Fmt.kind(selected)), rx, ry, rw, () -> change(selected, s.draft().offer(selected).withEnabled(!s.draft().offer(selected).enabled())));
        var font = s.font();
        row(rx, ry + 20, rw, Component.translatable("borderlink.imm.offers.validity"), o.validityDays(), Offer.MAX_VALIDITY_DAYS, v -> change(selected, new Offer(o.enabled(), Math.max(1, v), o.stayDays(), o.entries(), o.eligible())));
        row(rx, ry + 40, rw, Component.translatable("borderlink.imm.offers.stay"), o.stayDays(), 3650, v -> change(selected, new Offer(o.enabled(), o.validityDays(), v, o.entries(), o.eligible())));
        row(rx, ry + 60, rw, Component.translatable("borderlink.imm.offers.entries"), o.entries(), Offer.MAX_ENTRIES, v -> change(selected, new Offer(o.enabled(), o.validityDays(), o.stayDays(), v, o.eligible())));
        labels.add(new Label(Fmt.entries(o.entries()), rx + rw - 90, ry + 84 - 4));

        int top = Math.max(kinds.h, 92);   // the right column (switch + three fields) is taller than the list of kinds
        int ey = y + top + 6;
        eligible.bounds(x, ey, w, Math.max(30, h - top - 6 - 22));
        eligible.title(o.eligible().isEmpty() ? Component.translatable("borderlink.imm.offers.eligible_all") : Component.translatable("borderlink.imm.offers.eligible_listed", o.eligible().size()));
        eligible.empty = Component.empty();
        eligible.text = c -> Component.literal((o.eligible().contains(c.id()) ? "✔ " : "   ") + c.name());
        eligible.colour = c -> o.eligible().contains(c.id()) ? Palette.OK : Palette.TEXT_DIM;
        int keep = eligible.scroll;
        eligible.set(s.view().countries().stream().filter(c -> !c.id().equals(s.view().country())).toList());
        eligible.scroll = keep;
    }

    private void row(int rx, int ry, int rw, Component label, int value, int max, java.util.function.Consumer<Integer> set) {
        var font = s.font();
        int fw = 44;
        labels.add(new Label(label, rx, ry + 4));
        number(rx + rw - fw, ry, fw, value, max, set);
    }

    private void change(AuthKind k, Offer next) {
        try { s.edit(p -> p.withOffer(k, next)); } catch (IllegalArgumentException e) { s.say(Component.translatable("borderlink.imm.offers.bad"), false); }
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (kinds.click(mx, my)) { selected = kinds.selectedRow(); s.rebuild(); return true; }
        if (eligible.click(mx, my)) {
            ImmView.Country c = eligible.selectedRow();
            eligible.selected = -1;
            if (c != null) {
                Offer o = s.draft().offer(selected);
                Set<String> next = new TreeSet<>(o.eligible());
                if (!next.remove(c.id())) next.add(c.id());
                change(selected, new Offer(o.enabled(), o.validityDays(), o.stayDays(), o.entries(), next));
            }
            return true;
        }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return eligible.wheel(mx, my, delta) || kinds.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        kinds.render(g, font, mx, my);
        for (Label l : labels) g.drawString(font, Fmt.clip(font, l.text(), w - (l.x() - x) - 50), l.x(), l.y(), Palette.TEXT_DIM, false);
        eligible.render(g, font, mx, my);
        var hint = font.split(Component.translatable("borderlink.imm.offers.hint"), w);
        for (int i = 0; i < Math.min(2, hint.size()); i++) g.drawString(font, hint.get(i), x, y + h - 20 + i * 10, Palette.TEXT_DIM, false);
    }
}
