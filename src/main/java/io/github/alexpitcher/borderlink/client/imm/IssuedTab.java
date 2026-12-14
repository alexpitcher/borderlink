package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.Restriction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What this country has issued (revocable, with a reason that is recorded) and whom it has restricted (reasoned, optionally time-limited,
 * liftable). Residence can be granted here to someone who holds a foreign passport. Only this country's administrators can do any of it,
 * and the server checks that again for every action.
 */
final class IssuedTab extends Tab {

    private boolean showRestrictions, showBlacklist;
    private final ListBox<io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument> blacklist = new ListBox<>();
    private UUID selectedBlacklist;
    private String serial = "";
    private final ListBox<Authorization> auths = new ListBox<>();
    private final ListBox<Restriction> restrictions = new ListBox<>();
    private UUID person;
    private String reason = "";
    private int days = 365;
    private UUID selectedAuth, selectedRestriction;
    private final List<Lbl> labels = new ArrayList<>();

    private record Lbl(Component text, int x, int y) {}

    IssuedTab(ImmigrationScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        labels.clear();
        int third = (w - 8) / 3;
        Button a = button(Component.translatable("borderlink.imm.issued.show_auths"), x, y, third, () -> { showRestrictions = false; showBlacklist = false; s.rebuild(); });
        Button r = button(Component.translatable("borderlink.imm.issued.show_restrictions"), x + third + 4, y, third, () -> { showRestrictions = true; showBlacklist = false; s.rebuild(); });
        Button bk = button(Component.translatable("borderlink.imm.issued.show_blacklist"), x + 2 * (third + 4), y, third, () -> { showRestrictions = false; showBlacklist = true; s.rebuild(); });
        a.active = showRestrictions || showBlacklist;
        r.active = !showRestrictions || showBlacklist;
        bk.active = !showBlacklist;
        var people = new ArrayList<>(s.people().entrySet());
        if (person == null || !s.people().containsKey(person)) person = people.isEmpty() ? null : people.get(0).getKey();
        int listH = Math.max(40, h - 20 - 44);
        int by = y + 20 + listH + 4;
        if (showBlacklist) {
            initBlacklist(x, y, w, listH, by);
        } else if (!showRestrictions) {
            auths.bounds(x, y + 20, w, listH);
            auths.title(Component.translatable("borderlink.imm.issued.auth_title"));
            auths.empty = Component.translatable("borderlink.imm.issued.auth_empty");
            auths.text = z -> Component.literal(z.holderName() + " · ").append(Fmt.kind(z.kind())).append(" · ").append(Fmt.status(z.statusAt(s.now())))
                    .append(" · " + Fmt.date(z.validUntil()) + (z.entries() == 0 ? "" : " · " + z.used() + "/" + z.entries()));
            auths.colour = z -> Fmt.colour(z.statusAt(s.now()));
            auths.set(s.view().authorizations());
            auths.selected = indexOfAuth();
            Authorization sel = auths.selectedRow();
            Component rl = Component.translatable("borderlink.imm.issued.reason");
            int rx = x + s.font().width(rl) + 4;
            labels.add(new Lbl(rl, x, by + 4));
            text(rx, by, Math.max(60, w - s.font().width(rl) - 4 - 130), 120, reason, Component.translatable("borderlink.imm.issued.reason_hint"), t -> reason = t);
            Button revoke = button(Component.translatable("borderlink.imm.issued.revoke"), x + w - 124, by, 124, this::revoke);
            revoke.active = sel != null && sel.statusAt(s.now()) != Authorization.Status.REVOKED;
            if (person != null) {
                cycle(() -> Component.translatable("borderlink.imm.issued.person", s.people().getOrDefault(person, "?")), x, by + 20, Math.max(80, w / 2), this::nextPerson);
                Component dl = Component.translatable("borderlink.imm.issued.days");
                int dx = x + Math.max(80, w / 2) + 4;
                labels.add(new Lbl(dl, dx, by + 24));
                number(dx + s.font().width(dl) + 4, by + 20, 36, days, 3650, v -> days = v);
                int gx = dx + s.font().width(dl) + 44;
                button(Component.translatable("borderlink.imm.issued.grant_residence"), gx, by + 20, Math.max(60, x + w - gx), this::grantResidence);
            }
        } else {
            restrictions.bounds(x, y + 20, w, listH);
            restrictions.title(Component.translatable("borderlink.imm.issued.restr_title"));
            restrictions.empty = Component.translatable("borderlink.imm.issued.restr_empty");
            restrictions.text = z -> Component.literal(z.holderName() + " · " + z.reason() + " · ").append(z.activeAt(s.now())
                    ? (z.untilMillis() == 0 ? Component.translatable("borderlink.imm.issued.until_lifted") : Component.literal(Fmt.date(z.untilMillis())))
                    : Component.translatable(z.liftedAt() > 0 ? "borderlink.imm.issued.lifted" : "borderlink.imm.issued.over"));
            restrictions.colour = z -> z.activeAt(s.now()) ? Palette.BAD : Palette.TEXT_DIM;
            restrictions.set(s.view().restrictions());
            restrictions.selected = indexOfRestriction();
            Restriction sel = restrictions.selectedRow();
            if (person != null) cycle(() -> Component.translatable("borderlink.imm.issued.person", s.people().getOrDefault(person, "?")), x, by, Math.max(80, w / 2), this::nextPerson);
            Component dl = Component.translatable("borderlink.imm.issued.days_or_lifted");
            int dx = x + Math.max(80, w / 2) + 4;
            labels.add(new Lbl(dl, dx, by + 4));
            number(dx + s.font().width(dl) + 4, by, 36, days, 3650, v -> days = v);
            Component rl = Component.translatable("borderlink.imm.issued.reason");
            labels.add(new Lbl(rl, x, by + 24));
            int rx = x + s.font().width(rl) + 4;
            text(rx, by + 20, Math.max(60, w - s.font().width(rl) - 4 - 190), 120, reason, Component.translatable("borderlink.imm.issued.reason_hint"), t -> reason = t);
            button(Component.translatable("borderlink.imm.issued.restrict"), x + w - 186, by + 20, 90, this::restrict).active = person != null;
            button(Component.translatable("borderlink.imm.issued.lift"), x + w - 92, by + 20, 92, this::lift).active = sel != null && sel.activeAt(s.now());
        }
    }

    /** This country's blacklist (#65): its own reversible refusal of a passport at its own checkpoints, by serial. Never touches the issuer's record or a revocation. */
    private void initBlacklist(int x, int y, int w, int listH, int by) {
        blacklist.bounds(x, y + 20, w, listH);
        blacklist.title(Component.translatable("borderlink.imm.issued.black_title"));
        blacklist.empty = Component.translatable("borderlink.imm.issued.black_empty");
        blacklist.text = z -> Component.literal(z.passportSerial() + " · " + z.holderName() + " · " + z.reason() + " · ").append(z.activeAt(s.now())
                ? (z.untilMillis() == 0 ? Component.translatable("borderlink.imm.issued.until_lifted") : Component.literal(Fmt.date(z.untilMillis())))
                : Component.translatable(z.liftedAt() > 0 ? "borderlink.imm.issued.lifted" : "borderlink.imm.issued.over"));
        blacklist.colour = z -> z.activeAt(s.now()) ? Palette.BAD : Palette.TEXT_DIM;
        blacklist.set(s.view().blacklist());
        blacklist.selected = indexOfBlacklist();
        var sel = blacklist.selectedRow();
        Component sl = Component.translatable("borderlink.imm.issued.serial");
        labels.add(new Lbl(sl, x, by + 4));
        int sx = x + s.font().width(sl) + 4;
        text(sx, by, Math.max(60, w / 3), 24, serial, Component.translatable("borderlink.imm.issued.serial_hint"), t -> serial = t);
        Component dl = Component.translatable("borderlink.imm.issued.days_or_lifted");
        int dx = sx + Math.max(60, w / 3) + 8;
        labels.add(new Lbl(dl, dx, by + 4));
        number(dx + s.font().width(dl) + 4, by, 36, days, 3650, v -> days = v);
        Component rl = Component.translatable("borderlink.imm.issued.reason");
        labels.add(new Lbl(rl, x, by + 24));
        int rx = x + s.font().width(rl) + 4;
        text(rx, by + 20, Math.max(60, w - s.font().width(rl) - 4 - 190), 120, reason, Component.translatable("borderlink.imm.issued.reason_hint"), t -> reason = t);
        button(Component.translatable("borderlink.imm.issued.blacklist"), x + w - 186, by + 20, 90, this::addBlacklist).active = !serial.isBlank();
        button(Component.translatable("borderlink.imm.issued.unblacklist"), x + w - 92, by + 20, 92, this::removeBlacklist).active = sel != null && sel.activeAt(s.now());
    }

    private int indexOfBlacklist() {
        for (int i = 0; i < blacklist.rows.size(); i++) if (blacklist.rows.get(i).id().equals(selectedBlacklist)) return i;
        return -1;
    }

    private void addBlacklist() {
        CompoundTag t = new CompoundTag();
        t.putString("serial", serial);
        t.putString("reason", reason);
        t.putInt("days", days);
        s.send("blacklist", t);
    }

    private void removeBlacklist() {
        var b = blacklist.selectedRow();
        if (b == null) return;
        CompoundTag t = new CompoundTag();
        t.putUUID("id", b.id());
        s.send("unblacklist", t);
    }

    private int indexOfAuth() {
        for (int i = 0; i < auths.rows.size(); i++) if (auths.rows.get(i).id().equals(selectedAuth)) return i;
        return -1;
    }

    private int indexOfRestriction() {
        for (int i = 0; i < restrictions.rows.size(); i++) if (restrictions.rows.get(i).id().equals(selectedRestriction)) return i;
        return -1;
    }

    private void nextPerson() {
        List<UUID> ids = new ArrayList<>(s.people().keySet());
        if (ids.isEmpty()) return;
        person = ids.get((ids.indexOf(person) + 1) % ids.size());
    }

    private void revoke() {
        Authorization a = auths.selectedRow();
        if (a == null) return;
        CompoundTag t = new CompoundTag();
        t.putUUID("id", a.id());
        t.putString("reason", reason);
        s.confirm(Component.translatable("borderlink.imm.issued.revoke_title"), Component.translatable("borderlink.imm.issued.revoke_body", a.holderName(), Fmt.kind(a.kind())), () -> s.send("revoke", t));
    }

    private void grantResidence() {
        CompoundTag t = new CompoundTag();
        t.putUUID("holder", person);
        t.putInt("days", days);
        s.send("grant_residence", t);
    }

    private void restrict() {
        CompoundTag t = new CompoundTag();
        t.putUUID("holder", person);
        t.putString("reason", reason);
        t.putInt("days", days);
        s.send("restrict", t);
    }

    private void lift() {
        Restriction r = restrictions.selectedRow();
        if (r == null) return;
        CompoundTag t = new CompoundTag();
        t.putUUID("id", r.id());
        s.send("lift", t);
    }

    @Override
    boolean click(double mx, double my, int button) {
        if (showBlacklist && blacklist.click(mx, my)) { var b = blacklist.selectedRow(); selectedBlacklist = b == null ? null : b.id(); s.rebuild(); return true; }
        if (!showBlacklist && !showRestrictions && auths.click(mx, my)) { Authorization a = auths.selectedRow(); selectedAuth = a == null ? null : a.id(); s.rebuild(); return true; }
        if (!showBlacklist && showRestrictions && restrictions.click(mx, my)) { Restriction r = restrictions.selectedRow(); selectedRestriction = r == null ? null : r.id(); s.rebuild(); return true; }
        return false;
    }

    @Override
    boolean wheel(double mx, double my, double delta) { return showBlacklist ? blacklist.wheel(mx, my, delta) : showRestrictions ? restrictions.wheel(mx, my, delta) : auths.wheel(mx, my, delta); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        if (showBlacklist) blacklist.render(g, font, mx, my); else if (showRestrictions) restrictions.render(g, font, mx, my); else auths.render(g, font, mx, my);
        for (Lbl l : labels) g.drawString(font, l.text(), l.x(), l.y(), Palette.TEXT_DIM, false);
        if (s.people().isEmpty()) g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.issued.no_people"), w), x, y + h - 10, Palette.TEXT_DIM, false);
    }
}
