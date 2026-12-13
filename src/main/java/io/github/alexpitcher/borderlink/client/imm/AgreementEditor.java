package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Provision;
import io.github.alexpitcher.borderlink.core.immigration.ProvisionType;
import io.github.alexpitcher.borderlink.core.immigration.Terms;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Write or change an agreement: a name, the countries, one or more provisions (free movement, visa-free, ETA required, transit,
 * recognition of permits; reciprocal between every pair or one way from one country), optional start and expiry. What the provisions
 * come to is shown in words below before anything is sent. Proposing only commits this country; the others accept for themselves.
 */
final class AgreementEditor extends Screen {

    enum Mode { PROPOSE, REVISE, AMEND }

    private record Template(ProvisionType type, boolean reciprocal, String granter, int stay, int transit, int kindSet) {}

    private static final List<Set<AuthKind>> KIND_SETS = List.of(
            Set.of(AuthKind.ETA, AuthKind.TOURIST_VISA, AuthKind.WORK_VISA, AuthKind.TRANSIT_VISA, AuthKind.RESIDENCE),
            Set.of(AuthKind.RESIDENCE), Set.of(AuthKind.ETA), Set.of(AuthKind.TOURIST_VISA, AuthKind.WORK_VISA, AuthKind.TRANSIT_VISA));

    private final ImmigrationScreen parent;
    private final Agreement existing;
    private final Mode mode;
    private String name = "";
    private final Set<String> parties = new TreeSet<>();
    private final List<Template> templates = new ArrayList<>();
    private int startDays, expiryDays;
    private ProvisionType type = ProvisionType.VISA_FREE;
    private boolean reciprocal = true;
    private String granter;
    private int stay = 90, transit = 12, kindSet;
    private final ListBox<ImmView.Country> countries = new ListBox<>();
    private final ListBox<Template> list = new ListBox<>();
    private EditBox nameBox;
    private Component problem = Component.empty();
    private int px, py, pw, ph;

    AgreementEditor(ImmigrationScreen parent, Agreement existing, Mode mode) {
        super(Component.translatable("borderlink.imm.editor.title." + mode.name().toLowerCase(java.util.Locale.ROOT)));
        this.parent = parent;
        this.existing = existing;
        this.mode = mode;
        String me = parent.view().country();
        parties.add(me);
        granter = me;
        if (existing != null) {
            name = existing.terms().name();
            parties.clear();
            parties.addAll(existing.terms().parties());
            for (Provision p : existing.terms().provisions()) {
                // existing provisions come back as one-way templates: exact, and editable one by one
                templates.add(new Template(p.type(), false, p.granter(), p.stayDays(), p.transitHours(), Math.max(0, KIND_SETS.indexOf(p.kinds()))));
                oneWay.put(templates.size() - 1, p);
            }
        }
    }

    private final java.util.Map<Integer, Provision> oneWay = new java.util.HashMap<>();

    @Override
    protected void init() {
        pw = Math.min(width - 12, 440);
        ph = Math.min(height - 12, 270);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        clearWidgets();
        int x = px + 8, w = pw - 16, y = py + 22;
        int half = (w - 6) / 2;
        nameBox = new EditBox(font, x, y, w, 16, Component.translatable("borderlink.imm.editor.name"));
        nameBox.setMaxLength(40);
        nameBox.setValue(name);
        nameBox.setHint(Component.translatable("borderlink.imm.editor.name_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        nameBox.setResponder(t -> name = t);
        addRenderableWidget(nameBox);

        countries.bounds(x, y + 20, half, 56);
        countries.title(Component.translatable("borderlink.imm.editor.countries"));
        countries.text = c -> Component.literal((parties.contains(c.id()) ? "✔ " : "   ") + c.name());
        countries.colour = c -> parties.contains(c.id()) ? Palette.OK : Palette.TEXT_DIM;
        int keep = countries.scroll;
        countries.set(parent.view().countries());
        countries.scroll = keep;

        int rx = x + half + 6;
        cycleBtn(() -> Component.translatable("borderlink.imm.editor.type", Component.translatable("borderlink.imm.prov_type." + type.name().toLowerCase(java.util.Locale.ROOT))), rx, y + 20, half, () -> type = ProvisionType.values()[(type.ordinal() + 1) % ProvisionType.values().length]);
        cycleBtn(() -> reciprocal ? Component.translatable("borderlink.imm.editor.reciprocal") : Component.translatable("borderlink.imm.editor.one_way", parent.view().nameOf(granter)), rx, y + 38, half, () -> {
            if (reciprocal) { reciprocal = false; granter = parties.contains(granter) ? granter : parties.iterator().next(); }
            else {
                List<String> ps = new ArrayList<>(parties);
                int i = ps.indexOf(granter) + 1;
                if (i >= ps.size()) reciprocal = true; else granter = ps.get(i);
            }
        });
        Component stayL = Component.translatable("borderlink.imm.editor.stay");
        number(rx + font.width(stayL) + 4, y + 56, 36, stay, 3650, v -> stay = v);
        Component trL = Component.translatable("borderlink.imm.editor.transit");
        int trx = rx + font.width(stayL) + 4 + 36 + 8;
        number(trx + font.width(trL) + 4, y + 56, 30, transit, 720, v -> transit = v);
        labelAt.clear();
        labelAt.add(new Lbl(stayL, rx, y + 60));
        labelAt.add(new Lbl(trL, trx, y + 60));
        if (type == ProvisionType.RECOGNISE_PERMITS) {
            cycleBtn(() -> Component.translatable("borderlink.imm.editor.kinds", Component.translatable("borderlink.imm.editor.kindset." + kindSet)), x, y + 80, half, () -> kindSet = (kindSet + 1) % KIND_SETS.size());
        }
        Button add = Button.builder(Component.translatable("borderlink.imm.editor.add_provision"), b -> addTemplate()).bounds(type == ProvisionType.RECOGNISE_PERMITS ? rx : x, y + 80, half, 16).build();
        addRenderableWidget(add);

        list.bounds(x, y + 100, w, Math.max(30, ph - 100 - 22 - 44));
        list.title(Component.translatable("borderlink.imm.editor.provisions"));
        list.empty = Component.translatable("borderlink.imm.editor.no_provisions");
        list.text = t -> text(t);
        list.set(templates);

        int by = py + ph - 20;
        Component dl = Component.translatable("borderlink.imm.editor.starts_in");
        labelAt.add(new Lbl(dl, x, by - 20 + 4));
        number(x + font.width(dl) + 4, by - 20, 30, startDays, 3650, v -> startDays = v);
        Component el = Component.translatable("borderlink.imm.editor.expires_after");
        int ex = x + font.width(dl) + 4 + 30 + 10;
        labelAt.add(new Lbl(el, ex, by - 20 + 4));
        number(ex + font.width(el) + 4, by - 20, 36, expiryDays, 3650, v -> expiryDays = v);
        int bw = 90;
        addRenderableWidget(Button.builder(Component.translatable("borderlink.imm.editor.cancel"), b -> onClose()).bounds(px + pw - 8 - bw, by, bw, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.imm.editor.send." + mode.name().toLowerCase(java.util.Locale.ROOT)), b -> send()).bounds(px + pw - 8 - 2 * bw - 4, by, bw, 16).build());
    }

    private record Lbl(Component text, int x, int y) {}

    private final List<Lbl> labelAt = new ArrayList<>();

    private void number(int bx, int by, int bw, int value, int max, java.util.function.IntConsumer on) {
        EditBox e = new EditBox(font, bx, by, bw, 16, Component.empty());
        e.setMaxLength(Integer.toString(max).length());
        e.setFilter(t -> t.isEmpty() || t.chars().allMatch(Character::isDigit));
        e.setValue(Integer.toString(value));
        e.setResponder(t -> { if (!t.isEmpty()) try { on.accept(Math.min(max, Integer.parseInt(t))); } catch (NumberFormatException ignored) { /* digits only; an over-long value is not applied */ } });
        addRenderableWidget(e);
    }

    private void cycleBtn(java.util.function.Supplier<Component> label, int bx, int by, int bw, Runnable next) {
        addRenderableWidget(Button.builder(label.get(), b -> { next.run(); b.setMessage(label.get()); rebuildWidgets(); }).bounds(bx, by, bw, 16).build());
    }

    private Component text(Template t) {
        List<Provision> ps = expand(t);
        if (ps.isEmpty()) return Component.translatable("borderlink.imm.editor.needs_parties");
        if (oneWay.containsValue(ps.get(0)) || ps.size() == 1) return Fmt.provision(ps.get(0), parent.view()::nameOf);
        return Component.translatable("borderlink.imm.editor.reciprocal_line", Component.translatable("borderlink.imm.prov_type." + t.type().name().toLowerCase(java.util.Locale.ROOT)),
                String.join(", ", parties.stream().map(parent.view()::nameOf).toList()), ps.size());
    }

    private List<Provision> expand(Template t) {
        try {
            Set<AuthKind> kinds = t.type() == ProvisionType.RECOGNISE_PERMITS ? KIND_SETS.get(t.kindSet()) : Set.of();
            int stayD = t.type() == ProvisionType.VISA_FREE ? t.stay() : 0;
            int tr = t.type() == ProvisionType.TRANSIT ? Math.max(1, t.transit()) : 0;
            if (t.reciprocal()) return Terms.reciprocal(t.type(), parties, stayD, tr, kinds);
            List<Provision> out = new ArrayList<>();
            for (String b : parties) if (!b.equals(t.granter())) out.add(new Provision(t.type(), t.granter(), b, stayD, tr, kinds));
            return out;
        } catch (IllegalArgumentException e) {
            return List.of();
        }
    }

    private void addTemplate() {
        if (parties.size() < 2) { problem = Component.translatable("borderlink.imm.editor.needs_parties"); return; }
        templates.add(new Template(type, reciprocal, granter, stay, transit, kindSet));
        problem = Component.empty();
        rebuildWidgets();
    }

    private Terms build() {
        List<Provision> all = new ArrayList<>();
        for (int i = 0; i < templates.size(); i++) {
            Provision exact = oneWay.get(i);
            if (exact != null && existing != null && parties.contains(exact.granter()) && parties.contains(exact.beneficiary())) all.add(exact);
            else all.addAll(expand(templates.get(i)));
        }
        long now = parent.now();
        long from = startDays == 0 ? 0 : now + startDays * io.github.alexpitcher.borderlink.core.immigration.AccessResolver.DAY_MS;
        long to = expiryDays == 0 ? 0 : Math.max(from, now) + expiryDays * io.github.alexpitcher.borderlink.core.immigration.AccessResolver.DAY_MS;
        return new Terms(name.strip(), parties, all, from, to);
    }

    private void send() {
        try {
            Terms t = build();
            CompoundTag tag = new CompoundTag();
            tag.put("terms", ImmigrationNbt.write(t));
            if (existing != null) tag.putUUID("id", existing.id());
            parent.send(mode == Mode.PROPOSE ? "propose" : mode == Mode.REVISE ? "revise" : "amend", tag);
            minecraft.setScreen(parent);
        } catch (IllegalArgumentException e) {
            problem = Component.translatable("borderlink.imm.editor.invalid", e.getMessage() == null ? "" : e.getMessage());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (countries.click(mx, my)) {
            ImmView.Country c = countries.selectedRow();
            countries.selected = -1;
            String me = parent.view().country();
            if (c != null && !c.id().equals(me)) {
                if (!parties.remove(c.id())) parties.add(c.id());
                if (!parties.contains(granter)) granter = me;
                rebuildWidgets();
            }
            return true;
        }
        if (list.click(mx, my)) {
            // clicking a provision removes it (shown in the list title hint)
            int i = list.selected;
            list.selected = -1;
            if (i >= 0 && i < templates.size()) {
                templates.remove(i);
                java.util.Map<Integer, Provision> shifted = new java.util.HashMap<>();
                oneWay.forEach((k, v) -> { if (k < i) shifted.put(k, v); else if (k > i) shifted.put(k - 1, v); });
                oneWay.clear();
                oneWay.putAll(shifted);
                rebuildWidgets();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) { return countries.wheel(mx, my, delta) || list.wheel(mx, my, delta) || super.mouseScrolled(mx, my, delta); }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(px, py, px + pw, py + ph, Palette.PANEL);
        g.renderOutline(px, py, pw, ph, Palette.PANEL_EDGE);
        g.drawString(font, title, px + 8, py + 7, Palette.TEXT, false);
        countries.render(g, font, mx, my);
        list.render(g, font, mx, my);
        for (Lbl l : labelAt) g.drawString(font, l.text(), l.x(), l.y(), Palette.TEXT_DIM, false);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.editor.remove_hint"), pw - 16), px + 8, list.y + list.h + 2, Palette.TEXT_DIM, false);
        if (!problem.getString().isEmpty()) g.drawString(font, Fmt.clip(font, problem, pw - 16), px + 8, py + ph - 42, Palette.BAD, false);
        super.render(g, mx, my, pt);
    }
}
