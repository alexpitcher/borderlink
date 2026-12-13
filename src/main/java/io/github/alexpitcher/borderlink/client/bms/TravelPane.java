package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * Travel authorizations (visas, ETAs, permits) issued by the viewer's countries, and possible overstays. A possible overstay is a
 * recorded entry whose permitted stay has ended with no recorded departure; the screen says so in those words and never claims to
 * know where the person is.
 */
final class TravelPane extends Pane {

    private final Table<BmsResponse.AuthRow> auths = new Table<>();
    private final Table<BmsResponse.AlertRow> alerts = new Table<>();
    private Map<String, String> names = Map.of();
    private boolean stays;
    private int statusFilter, total, offset;
    private String text = "";
    private long dirtyAt = -1;
    private EditBox search, note;
    private int noteX;
    private Button mode, filter, prev, next, revoke, profile;
    private int detailW;

    TravelPane(BmsScreen s) {
        super(s);
        auths.emptyKey = "borderlink.bms.empty.auths";
        auths.leadWidth = 11;
        auths.lead = (g, a, x, y, size) -> Skins.face(g, a.holderId(), a.holderName(), x, y - 1, size);
        auths.cols.add(Table.Col.of("borderlink.bms.col.holder", 1.2f, a -> Component.literal(Fmt.orDash(a.holderName()))));
        auths.cols.add(Table.Col.of("borderlink.bms.col.kind", 1.1f, a -> Component.translatable("borderlink.imm.kind." + a.kind().key())));
        auths.cols.add(Table.Col.of("borderlink.bms.col.issuer", 1.0f, a -> Component.literal(Fmt.country(names, a.issuerCountryId()))));
        auths.cols.add(Table.Col.of("borderlink.bms.col.uses", 0.95f, a -> Fmt.entriesUsed(a.used(), a.entries())));
        auths.cols.add(new Table.Col<>("borderlink.bms.col.status", 1.25f, a -> Fmt.authStatus(a.status()), a -> Fmt.authColour(a.status())));
        alerts.emptyKey = "borderlink.bms.empty.stays";
        alerts.leadWidth = 11;
        alerts.lead = (g, a, x, y, size) -> Skins.face(g, a.playerId(), a.playerName(), x, y - 1, size);
        alerts.cols.add(Table.Col.of("borderlink.bms.col.player", 1.4f, a -> Component.literal(Fmt.orDash(a.playerName()))));
        alerts.cols.add(Table.Col.of("borderlink.bms.col.country", 1.1f, a -> Component.literal(Fmt.country(names, a.countryId()))));
        alerts.cols.add(Table.Col.of("borderlink.bms.col.entered", 1.2f, a -> Component.literal(Fmt.compactTime(a.enteredAtMillis()))));
        alerts.cols.add(new Table.Col<>("borderlink.bms.col.stay_ended", 1.2f, a -> Component.literal(Fmt.compactTime(a.stayUntilMillis())), a -> Palette.WARN));
    }

    private Table<?> active() { return stays ? alerts : auths; }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        detailW = w >= 430 ? Math.min(190, w * 30 / 100) : 0;
        int tw = w - detailW - (detailW > 0 ? 6 : 0);
        var f = s.font();
        int mw = Math.min(tw / 2, Math.max(f.width(Component.translatable("borderlink.bms.travel.mode_stays")), f.width(Component.translatable("borderlink.bms.travel.mode_auths"))) + 14);
        mode = s.add(Button.builder(modeLabel(), b -> { stays = !stays; offset = 0; s.rebuild(); onOpen(); }).bounds(x, y, mw, 16).build());
        search = new EditBox(s.font(), x + mw + 4, y, Math.max(60, tw - mw - 4 - 104), 16, Component.translatable("borderlink.bms.filter.auth_search"));
        search.setHint(Component.translatable("borderlink.bms.filter.auth_search").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(text);
        search.setResponder(t -> { text = t; dirtyAt = System.currentTimeMillis() + 350; });
        search.visible = !stays;
        search.active = !stays;
        s.add(search);
        filter = s.add(Button.builder(filterLabel(), b -> { statusFilter = (statusFilter + 1) % 3; filter.setMessage(filterLabel()); reload(0); }).bounds(x + tw - 100, y, 100, 16).build());
        filter.visible = !stays;
        auths.bounds(x, y + 20, tw, h - 20 - 22);
        alerts.bounds(x, y + 20, tw, h - 20 - 22);
        int by = y + h - 18;
        prev = s.add(Button.builder(Component.literal("◀"), b -> reload(Math.max(0, offset - active().capacity()))).bounds(x, by, 20, 14).build());
        next = s.add(Button.builder(Component.literal("▶"), b -> reload(offset + active().capacity())).bounds(x + 24, by, 20, 14).build());
        noteX = Math.max(x + 110, x + tw - 300);
        note = new EditBox(s.font(), noteX, by - 1, x + tw - 176 - 4 - noteX, 16, Component.translatable("borderlink.bms.auth.reason"));
        note.setHint(Component.translatable("borderlink.bms.auth.reason").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        note.setMaxLength(80);
        note.visible = !stays;
        s.add(note);
        revoke = s.add(Button.builder(Component.translatable("borderlink.bms.auth.revoke"), b -> doRevoke()).bounds(x + tw - 176, by - 1, 84, 16).build());
        revoke.visible = !stays;
        profile = s.add(Button.builder(Component.translatable("borderlink.bms.open_profile"), b -> {
            java.util.UUID id = stays ? (alerts.selectedRow() == null ? null : alerts.selectedRow().playerId()) : (auths.selectedRow() == null ? null : auths.selectedRow().holderId());
            if (id != null) s.openProfile(id);
        }).bounds(x + tw - 90, by - 1, 90, 16).build());
        refresh();
    }

    private Component modeLabel() { return Component.translatable(stays ? "borderlink.bms.travel.mode_stays" : "borderlink.bms.travel.mode_auths"); }

    private Component filterLabel() { return Component.translatable("borderlink.bms.auth.filter." + statusFilter); }

    private void reload(int off) {
        offset = off;
        dirtyAt = -1;
        s.request(stays ? new BmsRequest.Alerts(off, alerts.capacity()) : new BmsRequest.Authorizations(text, statusFilter, off, auths.capacity()));
    }

    @Override
    void onOpen() { reload(offset); }

    @Override
    void tick() { if (dirtyAt > 0 && System.currentTimeMillis() >= dirtyAt) reload(0); }

    private void doRevoke() {
        var a = auths.selectedRow();
        if (a == null) return;
        String reason = note.getValue();   // read now: the confirmation screen rebuilds this pane and its text box is new afterwards
        if (reason.isBlank()) { s.say(Component.translatable("borderlink.bms.err.reason_needed"), false); return; }
        s.confirm(Component.translatable("borderlink.bms.auth.revoke.confirm.title"),
                Component.translatable("borderlink.bms.auth.revoke.confirm", Component.translatable("borderlink.imm.kind." + a.kind().key()), Fmt.orDash(a.holderName())),
                () -> s.request(new BmsRequest.RevokeAuthorization(a.id(), reason)));
    }

    private void refresh() {
        if (prev == null) return;
        prev.active = offset > 0;
        next.active = offset + active().capacity() < total;
        var a = auths.selectedRow();
        revoke.active = !stays && a != null && (a.status() == Authorization.Status.ACTIVE || a.status() == Authorization.Status.NOT_YET_VALID) && s.canAdminister(a.issuerCountryId());
        profile.active = stays ? alerts.selectedRow() != null : a != null;
    }

    @Override
    boolean onResponse(BmsResponse r) {
        if (r instanceof BmsResponse.Authorizations a) {
            names = a.countries();
            auths.set(a.page().rows());
            total = a.page().total();
            offset = a.page().offset();
            refresh();
            return true;
        }
        if (r instanceof BmsResponse.Alerts a) {
            names = a.countries();
            alerts.set(a.page().rows());
            total = a.page().total();
            offset = a.page().offset();
            refresh();
            return true;
        }
        if (r instanceof BmsResponse.Ack a && a.ok() && a.key().equals("borderlink.bms.ok.auth_revoked")) { reload(offset); return false; }
        return false;
    }

    @Override
    boolean mouseClicked(double mx, double my, int button) {
        boolean hit = active().click(mx, my);
        if (hit) refresh();
        return hit;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        active().render(g, font, mx, my);
        int shownTo = Math.min(total, offset + active().rows.size());
        g.drawString(font, total == 0 ? Component.translatable("borderlink.bms.pager.none") : Component.translatable("borderlink.bms.pager", offset + 1, shownTo, total), x + 48, y + h - 15, Palette.TEXT_DIM, false);
        if (detailW == 0) return;
        int dx = x + active().w + 6, dw = detailW;
        g.fill(dx, y, dx + dw, y + h, Palette.MAP_BG);
        g.renderOutline(dx, y, dw, h, Palette.PANEL_EDGE);
        int ly = y + 8;
        if (stays) {
            var a = alerts.selectedRow();
            if (a == null) { g.drawWordWrap(font, Component.translatable("borderlink.bms.travel.stays_note"), dx + 6, ly, dw - 12, Palette.TEXT_DIM); return; }
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.player", Component.literal(Fmt.orDash(a.playerName())));
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.country", Component.literal(Fmt.country(names, a.countryId())));
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.entered", Fmt.time(a.enteredAtMillis()));
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.stay_ended", Fmt.time(a.stayUntilMillis()));
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.basis", Fmt.basis(a.basis()));
            g.drawWordWrap(font, Component.translatable("borderlink.bms.travel.uncertain"), dx + 6, ly + 4, dw - 12, Palette.WARN);
            return;
        }
        var a = auths.selectedRow();
        if (a == null) { g.drawWordWrap(font, Component.translatable("borderlink.bms.travel.auths_note"), dx + 6, ly, dw - 12, Palette.TEXT_DIM); return; }
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.holder", Component.literal(Fmt.orDash(a.holderName())));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.kind", Component.translatable("borderlink.imm.kind." + a.kind().key()));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.nationality", Component.literal(Fmt.country(names, a.nationalityId())));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.valid_from", Fmt.time(a.validFrom()));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.valid_until", Fmt.time(a.validUntil()));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.stay", a.stayDays() == 0 ? Component.translatable("borderlink.bms.auth.no_limit") : Component.translatable("borderlink.imm.days", a.stayDays()));
        ly = line(g, dx, dw, ly, "borderlink.bms.detail.uses", Fmt.entriesUsed(a.used(), a.entries()));
        if (a.status() == Authorization.Status.REVOKED) {
            ly = line(g, dx, dw, ly, "borderlink.bms.detail.revoked_by", Component.literal(Fmt.orDash(a.revokedBy())));
            line(g, dx, dw, ly, "borderlink.bms.detail.revoked_reason", Component.literal(Fmt.orDash(a.revokedReason())));
        }
    }

    private int line(GuiGraphics g, int dx, int dw, int ly, String key, Component value) {
        var font = s.font();
        g.drawString(font, Component.translatable(key), dx + 6, ly, Palette.TEXT_DIM, false);
        g.drawString(font, Fmt.clip(font, value, dw - 12), dx + 6, ly + 10, Palette.TEXT, false);
        return ly + 22;
    }

    @Override
    Table<?> table() { return active(); }
}
