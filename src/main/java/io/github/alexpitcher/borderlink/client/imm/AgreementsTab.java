package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.Provision;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Agreements this country is party to: proposed, agreed and waiting for a date, in force, expired, cancelled. Every action is one explicit
 * step by an administrator of this country: accepting only ever commits THIS country; the other parties accept for themselves. Nothing here
 * can grant rights to a country on its behalf, and the server enforces that independently of what this screen shows.
 */
final class AgreementsTab extends Tab {

    private final ListBox<Agreement> list = new ListBox<>();
    private UUID selectedId;
    private int scroll;

    AgreementsTab(ImmigrationScreen s) { super(s); }

    /** Dev showcase: select the agreement at this row of the list, as a click would. */
    void select(int row) {
        var rows = new java.util.ArrayList<>(s.view().agreements());
        if (row >= 0 && row < rows.size()) { selectedId = rows.get(row).id(); scroll = 0; s.rebuild(); }
    }

    /** The stored reason reads "cancelled by <country id>"; show it with the country's name, in the player's language. */
    private Component endReason(Agreement a) {
        String r = a.endReason();
        if (r.isEmpty()) return Component.literal("—");
        for (String verb : new String[]{"declined", "withdrawn", "cancelled"}) {
            if (r.startsWith(verb + " by ")) return Component.translatable("borderlink.imm.agreements.reason." + verb, s.view().nameOf(r.substring(verb.length() + 4)));
        }
        return Component.literal(r);
    }

    private Agreement selected() {
        for (Agreement a : s.view().agreements()) if (a.id().equals(selectedId)) return a;
        return null;
    }

    private Agreement.Status status(Agreement a) { return a.statusAt(s.now()); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        String me = s.view().country();
        int listH = Math.max(38, Math.min(h / 3, 70));
        list.bounds(x, y, w, listH);
        list.title(Component.translatable("borderlink.imm.agreements.title"));
        list.empty = Component.translatable("borderlink.imm.agreements.empty");
        list.text = a -> Component.literal(a.terms().name() + " · " + String.join(", ", a.terms().parties().stream().map(s.view()::nameOf).toList()) + " · ").append(Fmt.status(status(a)));
        list.colour = a -> Fmt.colour(status(a));
        var sorted = new ArrayList<>(s.view().agreements());
        sorted.sort(Comparator.comparing((Agreement a) -> status(a).ordinal()).thenComparing(a -> a.terms().name()));
        list.set(sorted);
        list.selected = selected() == null ? -1 : sorted.indexOf(selected());

        int by = y + h - 18;
        int bw = Math.max(50, (w - 12) / 4);
        int bx = x;
        button(Component.translatable("borderlink.imm.agreements.new"), bx, by, bw, () -> s.minecraft().setScreen(new AgreementEditor(s, null, AgreementEditor.Mode.PROPOSE)));
        bx += bw + 4;
        Agreement a = selected();
        if (a == null) return;
        Agreement.Status st = status(a);
        boolean awaitingMe = a.awaiting().contains(me) || (a.amendment() != null && !a.amendment().accepted().contains(me) && (a.amendment().terms().parties().contains(me) || a.terms().parties().contains(me)));
        boolean party = a.terms().parties().contains(me);
        if (awaitingMe && (st == Agreement.Status.PROPOSED || a.amendment() != null)) {
            Button acc = button(Component.translatable("borderlink.imm.agreements.accept"), bx, by, bw, () -> accept(a));
            bx += bw + 4;
            button(Component.translatable("borderlink.imm.agreements.decline"), bx, by, bw, () -> confirmAct("decline", a, "borderlink.imm.agreements.decline_body"));
            bx += bw + 4;
        }
        if (st == Agreement.Status.PROPOSED && a.proposerCountry().equals(me)) {
            button(Component.translatable("borderlink.imm.agreements.revise"), bx, by, bw, () -> s.minecraft().setScreen(new AgreementEditor(s, a, AgreementEditor.Mode.REVISE)));
            bx += bw + 4;
            button(Component.translatable("borderlink.imm.agreements.withdraw"), bx, by, bw, () -> confirmAct("withdraw", a, "borderlink.imm.agreements.withdraw_body"));
        } else if ((st == Agreement.Status.ACTIVE || st == Agreement.Status.SCHEDULED) && party) {
            button(Component.translatable("borderlink.imm.agreements.amend"), bx, by, bw, () -> s.minecraft().setScreen(new AgreementEditor(s, a, AgreementEditor.Mode.AMEND)));
            bx += bw + 4;
            button(Component.translatable(a.terms().parties().size() == 2 ? "borderlink.imm.agreements.cancel" : "borderlink.imm.agreements.leave"), bx, by, bw,
                    () -> confirmAct("leave", a, a.terms().parties().size() == 2 ? "borderlink.imm.agreements.cancel_body" : "borderlink.imm.agreements.leave_body"));
        }
    }

    /** Accept exactly the terms on screen: the server refuses if they have changed since, and sends the fresh view. */
    private void accept(Agreement a) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", a.id());
        t.putString("digest", a.pendingDigest());
        s.send("accept", t);
    }

    private void act(String op, Agreement a) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", a.id());
        s.send(op, t);
    }

    private void confirmAct(String op, Agreement a, String bodyKey) {
        s.confirm(Component.translatable("borderlink.imm.agreements.confirm_title"), Component.translatable(bodyKey, a.terms().name()), () -> act(op, a));
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (list.click(mx, my)) { Agreement a = list.selectedRow(); selectedId = a == null ? null : a.id(); scroll = 0; s.rebuild(); return true; }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) {
        if (list.wheel(mx, my, delta)) return true;
        if (my > list.y + list.h) { scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2); return true; }
        return false;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        list.render(g, font, mx, my);
        Agreement a = selected();
        int top = list.y + list.h + 4, bottom = y + h - 22;
        if (a == null) {
            g.drawCenteredString(font, Fmt.clip(font, Component.translatable("borderlink.imm.agreements.select"), w), x + w / 2, top + 12, Palette.TEXT_DIM);
            return;
        }
        List<Component> lines = new ArrayList<>();
        Agreement.Status st = status(a);
        lines.add(Component.translatable("borderlink.imm.agreements.d.status", Fmt.status(st)));
        lines.add(Component.translatable("borderlink.imm.agreements.d.proposed", s.view().nameOf(a.proposerCountry()), a.proposerName(), Fmt.time(a.createdAt())));
        lines.add(Component.translatable("borderlink.imm.agreements.d.dates", a.terms().effectiveFrom() == 0 ? Component.translatable("borderlink.imm.agreements.d.on_agreement") : Component.literal(Fmt.date(a.terms().effectiveFrom())),
                a.terms().expiresAt() == 0 ? Component.translatable("borderlink.imm.agreements.d.never") : Component.literal(Fmt.date(a.terms().expiresAt()))));
        if (!a.awaiting().isEmpty() && (st == Agreement.Status.PROPOSED)) lines.add(Component.translatable("borderlink.imm.agreements.d.awaiting", String.join(", ", a.awaiting().stream().map(s.view()::nameOf).toList())).withStyle(net.minecraft.ChatFormatting.GOLD));
        if (a.state() == Agreement.State.CANCELLED || a.state() == Agreement.State.REJECTED) lines.add(Component.translatable("borderlink.imm.agreements.d.ended", Fmt.time(a.endedAt()), a.endedBy(), endReason(a)));
        for (Provision p : a.terms().provisions()) lines.add(Component.literal("• ").append(Fmt.provision(p, s.view()::nameOf)));
        if (a.amendment() != null) {
            lines.add(Component.translatable("borderlink.imm.agreements.d.amendment", s.view().nameOf(a.amendment().proposerCountry()), a.amendment().proposerName()).withStyle(net.minecraft.ChatFormatting.GOLD));
            for (Provision p : a.amendment().terms().provisions()) lines.add(Component.literal("  ◦ ").append(Fmt.provision(p, s.view()::nameOf)));
            lines.add(Component.translatable("borderlink.imm.agreements.d.amend_awaiting", String.join(", ", awaitingAmendment(a).stream().map(s.view()::nameOf).toList())));
        }
        int ly = top, idx = 0;
        for (Component line : lines) for (Component part : Fmt.wrap(font, line, w - 10)) {
            if (idx++ < scroll) continue;
            if (ly + 9 > bottom) break;
            g.drawString(font, part, x + 4, ly, Palette.TEXT, false);
            ly += 10;
        }
    }

    private static List<String> awaitingAmendment(Agreement a) {
        List<String> need = new ArrayList<>(a.terms().parties());
        for (String p : a.amendment().terms().parties()) if (!need.contains(p)) need.add(p);
        need.removeAll(a.amendment().accepted());
        return need;
    }

}
