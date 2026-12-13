package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Citizenship;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Set;
import java.util.TreeSet;

/** Who may be issued a passport of this country: anyone, or only residents; and whether they may also hold other nationalities (none, any, or a list). */
final class CitizenTab extends Tab {

    private final ListBox<ImmView.Country> listed = new ListBox<>();

    CitizenTab(ImmigrationScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        Citizenship c = s.draft().citizenship();
        cycle(() -> Component.translatable("borderlink.imm.cit.residents", Component.translatable(s.draft().citizenship().residentsOnly() ? "borderlink.imm.cit.residents_yes" : "borderlink.imm.cit.residents_no")), x, y, w, () -> {
            Citizenship k = s.draft().citizenship();
            s.edit(p -> p.withCitizenship(new Citizenship(!k.residentsOnly(), k.otherNationality(), k.listedOthers())));
        });
        cycle(() -> Component.translatable("borderlink.imm.cit.other", Component.translatable("borderlink.imm.cit.other_" + s.draft().citizenship().otherNationality().name().toLowerCase(java.util.Locale.ROOT))), x, y + 20, w, () -> {
            Citizenship k = s.draft().citizenship();
            var next = Citizenship.Other.values()[(k.otherNationality().ordinal() + 1) % Citizenship.Other.values().length];
            s.edit(p -> p.withCitizenship(new Citizenship(k.residentsOnly(), next, k.listedOthers())));
        });
        listed.bounds(x, y + 62, w, Math.max(30, h - 62 - 12));
        listed.title(Component.translatable("borderlink.imm.cit.list_title"));
        listed.empty = Component.empty();
        boolean active = c.otherNationality() == Citizenship.Other.LISTED;
        listed.text = k -> Component.literal((c.listedOthers().contains(k.id()) ? "✔ " : "   ") + k.name());
        listed.colour = k -> !active ? 0xFF4A525C : c.listedOthers().contains(k.id()) ? Palette.OK : Palette.TEXT_DIM;
        int keep = listed.scroll;
        listed.set(s.view().countries().stream().filter(k -> !k.id().equals(s.view().country())).toList());
        listed.scroll = keep;
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (!listed.click(mx, my)) return false;
        ImmView.Country k = listed.selectedRow();
        listed.selected = -1;
        Citizenship c = s.draft().citizenship();
        if (k == null || c.otherNationality() != Citizenship.Other.LISTED) return true;
        Set<String> next = new TreeSet<>(c.listedOthers());
        if (!next.remove(k.id())) next.add(k.id());
        s.edit(p -> p.withCitizenship(new Citizenship(c.residentsOnly(), c.otherNationality(), next)));
        return true;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return listed.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.cit.hint_residents"), w), x, y + 40, Palette.TEXT_DIM, false);
        listed.render(g, font, mx, my);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.cit.hint"), w), x, y + h - 10, Palette.TEXT_DIM, false);
    }
}
