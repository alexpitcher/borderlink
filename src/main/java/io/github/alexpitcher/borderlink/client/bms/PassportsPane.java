package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Map;

/** The passport register: validity at a glance, search, and authorised revocation (only for the countries the viewer administers). */
final class PassportsPane extends Pane {

    private final Table<BmsResponse.PassportRow> table = new Table<>();
    private Map<String, String> names = Map.of();
    private int total, offset, statusFilter;
    private String text = "";
    private long dirtyAt = -1;
    private EditBox search, note;
    private Button prev, next, filter, revoke, profile;

    PassportsPane(BmsScreen s) {
        super(s);
        table.emptyKey = "borderlink.bms.empty.passports";
        table.leadWidth = 11;
        table.lead = (g, p, x, y, size) -> Skins.face(g, p.holderId(), p.holderName(), x, y - 1, size);
        table.cols.add(Table.Col.of("borderlink.bms.col.holder", 1.4f, p -> Component.literal(Fmt.orDash(p.holderName()))));
        table.cols.add(new Table.Col<>("borderlink.bms.col.serial", 1.3f, p -> Component.literal(p.serial()), p -> Palette.TEXT_DIM));
        table.cols.add(Table.Col.of("borderlink.bms.col.issuer", 1.2f, p -> Component.literal(Fmt.country(names, p.countryId()))));
        table.cols.add(new Table.Col<>("borderlink.bms.col.status", 1.3f, p -> status(p.status(), p.daysLeft()), p -> statusColour(p.status(), p.daysLeft())));
    }

    static Component status(PassportStatus st, int daysLeft) {
        if (st == PassportStatus.REVOKED) return Component.translatable("borderlink.bms.passport.revoked");
        if (st == PassportStatus.REPLACED) return Component.translatable("borderlink.bms.passport.replaced");
        return daysLeft < 0 ? Component.translatable("borderlink.bms.passport.expired") : Component.translatable("borderlink.bms.passport.valid", daysLeft);
    }

    static int statusColour(PassportStatus st, int daysLeft) { return st == PassportStatus.ACTIVE && daysLeft >= 0 ? Palette.OK : Palette.BAD; }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        search = new EditBox(s.font(), x, y, Math.max(80, w - 110), 16, Component.translatable("borderlink.bms.filter.passport_search"));
        search.setHint(Component.translatable("borderlink.bms.filter.passport_search").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(text);
        search.setResponder(t -> { text = t; dirtyAt = System.currentTimeMillis() + 350; });
        s.add(search);
        filter = s.add(Button.builder(filterLabel(), b -> { statusFilter = (statusFilter + 1) % 3; filter.setMessage(filterLabel()); reload(0); }).bounds(x + w - 104, y, 104, 16).build());
        table.bounds(x, y + 20, w, h - 20 - 22);
        int by = y + h - 18;
        prev = s.add(Button.builder(Component.literal("◀"), b -> reload(Math.max(0, offset - table.capacity()))).bounds(x, by, 20, 14).build());
        next = s.add(Button.builder(Component.literal("▶"), b -> reload(offset + table.capacity())).bounds(x + 24, by, 20, 14).build());
        note = new EditBox(s.font(), x + w - 300, by - 1, 120, 16, Component.translatable("borderlink.bms.revoke.note"));
        note.setHint(Component.translatable("borderlink.bms.revoke.note").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        note.setMaxLength(80);
        s.add(note);
        revoke = s.add(Button.builder(Component.translatable("borderlink.bms.revoke"), b -> doRevoke()).bounds(x + w - 176, by - 1, 84, 16).build());
        profile = s.add(Button.builder(Component.translatable("borderlink.bms.open_profile"), b -> {
            var p = table.selectedRow();
            if (p != null) s.openProfile(p.holderId());
        }).bounds(x + w - 90, by - 1, 90, 16).build());
        refresh();
    }

    private Component filterLabel() { return Component.translatable("borderlink.bms.passport.filter." + statusFilter); }

    private void reload(int off) { offset = off; dirtyAt = -1; s.request(new BmsRequest.Passports(text, statusFilter, off, table.capacity())); }

    @Override
    void onOpen() { reload(offset); }

    @Override
    void tick() { if (dirtyAt > 0 && System.currentTimeMillis() >= dirtyAt) reload(0); }

    private void doRevoke() {
        var p = table.selectedRow();
        if (p == null) return;
        s.confirm(Component.translatable("borderlink.bms.revoke.confirm.title"),
                Component.translatable("borderlink.bms.revoke.confirm", p.serial(), Fmt.orDash(p.holderName())),
                () -> { s.request(new BmsRequest.Revoke(p.id(), note.getValue())); note.setValue(""); });
    }

    private void refresh() {
        if (prev == null) return;
        prev.active = offset > 0;
        next.active = offset + table.capacity() < total;
        var p = table.selectedRow();
        revoke.active = p != null && p.status() == PassportStatus.ACTIVE && s.canAdminister(p.countryId());
        profile.active = p != null;
    }

    @Override
    boolean onResponse(BmsResponse r) {
        if (r instanceof BmsResponse.Passports p) {
            names = p.countries();
            table.set(p.page().rows());
            total = p.page().total();
            offset = p.page().offset();
            refresh();
            return true;
        }
        if (r instanceof BmsResponse.Ack a && a.ok() && a.key().equals("borderlink.bms.ok.revoked")) { reload(offset); return false; }
        return false;
    }

    @Override
    boolean mouseClicked(double mx, double my, int button) {
        boolean hit = table.click(mx, my);
        if (hit) refresh();
        return hit;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        table.render(g, font, mx, my);
        int shownTo = Math.min(total, offset + table.rows.size());
        g.drawString(font, total == 0 ? Component.translatable("borderlink.bms.pager.none") : Component.translatable("borderlink.bms.pager", offset + 1, shownTo, total), x + 50, y + h - 15, Palette.TEXT_DIM, false);
        var p = table.selectedRow();
        if (p != null && !revoke.active && p.status() == PassportStatus.ACTIVE && mx >= revoke.getX() && mx < revoke.getX() + revoke.getWidth() && my >= revoke.getY() && my < revoke.getY() + 16) {
            g.renderTooltip(font, Component.translatable("borderlink.bms.revoke.not_yours"), mx, my);
        }
    }

    @Override
    Table<?> table() { return table; }
}
