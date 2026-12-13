package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.PolicyResolver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Named sets of countries (a union, a travel area, a bloc) that rules can refer to. Groups belong to this country's policy: a country only
 * ever says whom IT admits, so a group is never a membership the other countries agreed to. The order is the priority when a country is in
 * several groups whose rules differ: the first listed wins, and the screen says so.
 */
final class GroupsTab extends Tab {

    private final ListBox<Group> groups = new ListBox<>();
    private final ListBox<ImmView.Country> members = new ListBox<>();
    private EditBox name;
    private String selectedId = "";

    GroupsTab(ImmigrationScreen s) { super(s); }

    private Group selected() { return selectedId.isEmpty() ? null : s.draft().group(selectedId); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        int lw = w * 2 / 5, rw = w - lw - 6;
        int listH = h - 44;
        groups.bounds(x, y, lw, listH);
        groups.title(Component.translatable("borderlink.imm.groups.title"));
        groups.empty = Component.translatable("borderlink.imm.groups.empty");
        groups.text = g -> Component.literal((s.draft().groups().indexOf(g) + 1) + ". " + g.name() + " (" + g.members().size() + ")");
        groups.set(s.draft().groups());
        if (selected() == null) selectedId = "";
        groups.selected = selected() == null ? -1 : s.draft().groups().indexOf(selected());
        members.bounds(x + lw + 6, y, rw, listH);
        members.title(Component.translatable("borderlink.imm.groups.members"));
        members.empty = Component.translatable("borderlink.imm.groups.no_group");
        Group sel = selected();
        members.text = c -> Component.literal((sel != null && sel.contains(c.id()) ? "✔ " : "   ") + c.name());
        members.colour = c -> sel != null && sel.contains(c.id()) ? Palette.OK : Palette.TEXT_DIM;
        int keep = members.scroll;
        members.set(sel == null ? List.of() : s.view().countries());
        members.scroll = keep;

        int by = y + listH + 4;
        name = text(x, by, Math.max(60, lw), 24, sel == null ? "" : sel.name(), Component.translatable("borderlink.imm.groups.name_hint"), t -> {});
        int bx = x + lw + 6, bw = (rw - 6) / 4;
        button(Component.translatable("borderlink.imm.groups.new"), bx, by, bw, this::create);
        var ren = button(Component.translatable("borderlink.imm.groups.rename"), bx + bw + 2, by, bw, this::rename);
        var del = button(Component.translatable("borderlink.imm.groups.remove"), bx + 2 * (bw + 2), by, bw, this::remove);
        var up = button(Component.literal("▲"), bx + 3 * (bw + 2), by, (bw - 2) / 2, () -> move(-1));
        var down = button(Component.literal("▼"), bx + 3 * (bw + 2) + (bw - 2) / 2 + 2, by, (bw - 2) / 2, () -> move(1));
        ren.active = del.active = up.active = down.active = sel != null;
        List<String> ids = s.view().countries().stream().map(ImmView.Country::id).toList();
        var conflicts = PolicyResolver.conflicts(s.draft(), ids);
        this.warning = conflicts.isEmpty() ? null : Component.translatable("borderlink.imm.groups.conflicts", conflicts.size());
    }

    private Component warning;

    private void create() {
        String n = name.getValue().strip();
        if (n.isEmpty() || n.length() > 32) { s.say(Component.translatable("borderlink.imm.groups.bad_name"), false); return; }
        String base = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty()) base = "group";
        if (base.length() > 20) base = base.substring(0, 20);
        String id = base;
        for (int i = 2; s.draft().group(id) != null; i++) id = base + "_" + i;
        String fid = id;
        if (s.draft().groups().size() >= 12) { s.say(Component.translatable("borderlink.imm.groups.too_many"), false); return; }
        selectedId = fid;
        s.edit(p -> { List<Group> gs = new ArrayList<>(p.groups()); gs.add(new Group(fid, n, Set.of())); return p.withGroups(gs); });
    }

    private void rename() {
        Group g = selected();
        String n = name.getValue().strip();
        if (g == null || n.isEmpty() || n.length() > 32) { s.say(Component.translatable("borderlink.imm.groups.bad_name"), false); return; }
        s.edit(p -> p.withGroups(p.groups().stream().map(x -> x.id().equals(g.id()) ? x.withName(n) : x).toList()));
    }

    private void remove() {
        Group g = selected();
        if (g == null) return;
        selectedId = "";
        s.edit(p -> p.withGroups(p.groups().stream().filter(x -> !x.id().equals(g.id())).toList())
                .withRows(p.rows().stream().filter(r -> !(r.subject().kind() == io.github.alexpitcher.borderlink.core.immigration.Subject.Kind.GROUP && r.subject().id().equals(g.id()))).toList()));
    }

    private void move(int delta) {
        Group g = selected();
        if (g == null) return;
        List<Group> gs = new ArrayList<>(s.draft().groups());
        int i = gs.indexOf(g), j = i + delta;
        if (j < 0 || j >= gs.size()) return;
        gs.set(i, gs.get(j));
        gs.set(j, g);
        s.edit(p -> p.withGroups(gs));
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (groups.click(mx, my)) { Group g = groups.selectedRow(); selectedId = g == null ? "" : g.id(); s.rebuild(); return true; }
        if (members.click(mx, my)) {
            ImmView.Country c = members.selectedRow();
            Group g = selected();
            members.selected = -1;
            if (c != null && g != null) {
                Set<String> next = new TreeSet<>(g.members());
                if (!next.remove(c.id())) {
                    if (next.size() >= Group.MAX_MEMBERS) { s.say(Component.translatable("borderlink.imm.groups.full"), false); return true; }
                    next.add(c.id());
                }
                s.edit(p -> p.withGroups(p.groups().stream().map(x -> x.id().equals(g.id()) ? x.withMembers(next) : x).toList()));
            }
            return true;
        }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return groups.wheel(mx, my, delta) || members.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        groups.render(g, font, mx, my);
        members.render(g, font, mx, my);
        if (warning != null) {
            var lines = font.split(warning, w);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x, y + h - 20 + i * 10, Palette.WARN, false);
        }
        else g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.groups.hint"), w), x, y + h - 10, Palette.TEXT_DIM, false);
    }
}
