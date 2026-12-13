package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** Passenger profiles: who is on record (by events or passports), and for one person the documents and latest events, with their skin portrait. */
final class PeoplePane extends Pane {

    private final Table<BmsResponse.PersonRow> table = new Table<>();
    private BmsResponse.ProfileDetail detail;
    private UUID wanted;
    private int total, offset;
    private String text = "";
    private long dirtyAt = -1;
    private EditBox search;
    private Button prev, next;
    private int detailW;

    PeoplePane(BmsScreen s) {
        super(s);
        table.emptyKey = "borderlink.bms.empty.people";
        table.leadWidth = 11;
        table.lead = (g, p, x, y, size) -> Skins.face(g, p.id(), p.lastName(), x, y - 1, size);
        table.cols.add(Table.Col.of("borderlink.bms.col.player", 2f, p -> Component.literal(Fmt.orDash(p.lastName()))));
        table.cols.add(Table.Col.of("borderlink.bms.col.events", 0.9f, p -> Component.literal(Integer.toString(p.events()))));
        table.cols.add(Table.Col.of("borderlink.bms.col.passports", 1f, p -> Component.literal(Integer.toString(p.passports()))));
    }

    void select(UUID player) {
        wanted = player;
        s.request(new BmsRequest.Profile(player));
    }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        detailW = w >= 400 ? Math.min(300, w * 58 / 100) : 0;
        int tw = w - detailW - (detailW > 0 ? 6 : 0);
        search = new EditBox(s.font(), x, y, tw, 16, Component.translatable("borderlink.bms.filter.person"));
        search.setHint(Component.translatable("borderlink.bms.filter.person").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(text);
        search.setResponder(t -> { text = t; dirtyAt = System.currentTimeMillis() + 350; });
        s.add(search);
        table.bounds(x, y + 20, tw, h - 20 - 20);
        prev = s.add(Button.builder(Component.literal("◀"), b -> reload(Math.max(0, offset - table.capacity()))).bounds(x, y + h - 16, 20, 14).build());
        next = s.add(Button.builder(Component.literal("▶"), b -> reload(offset + table.capacity())).bounds(x + 24, y + h - 16, 20, 14).build());
        pager();
    }

    private void reload(int off) { offset = off; dirtyAt = -1; s.request(new BmsRequest.Profiles(text, off, table.capacity())); }

    @Override
    void onOpen() { reload(offset); if (wanted != null) s.request(new BmsRequest.Profile(wanted)); }

    @Override
    void tick() { if (dirtyAt > 0 && System.currentTimeMillis() >= dirtyAt) reload(0); }

    private void pager() {
        if (prev == null) return;
        prev.active = offset > 0;
        next.active = offset + table.capacity() < total;
    }

    @Override
    boolean onResponse(BmsResponse r) {
        if (r instanceof BmsResponse.People p) {
            table.set(p.page().rows());
            total = p.page().total();
            offset = p.page().offset();
            if (wanted != null) for (int i = 0; i < table.rows.size(); i++) if (table.rows.get(i).id().equals(wanted)) table.selected = i;
            pager();
            return true;
        }
        if (r instanceof BmsResponse.ProfileDetail d) { detail = d; return true; }
        return false;
    }

    @Override
    boolean mouseClicked(double mx, double my, int button) {
        if (!table.click(mx, my)) return false;
        var row = table.selectedRow();
        if (row != null) select(row.id()); else { wanted = null; detail = null; }
        return true;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        table.render(g, font, mx, my);
        int shownTo = Math.min(total, offset + table.rows.size());
        g.drawString(font, total == 0 ? Component.translatable("borderlink.bms.pager.none") : Component.translatable("borderlink.bms.pager", offset + 1, shownTo, total), x + 50, y + h - 13, Palette.TEXT_DIM, false);
        if (detailW == 0) return;
        int dx = x + table.w + 6, dw = detailW, dh = h;
        g.fill(dx, y, dx + dw, y + dh, Palette.MAP_BG);
        g.renderOutline(dx, y, dw, dh, Palette.PANEL_EDGE);
        if (detail == null) { g.drawWordWrap(font, Component.translatable("borderlink.bms.profile.hint"), dx + 6, y + 8, dw - 12, Palette.TEXT_DIM); return; }
        Skins.face(g, detail.id(), detail.name(), dx + 8, y + 8, 36);
        g.drawString(font, Fmt.clip(font, Component.literal(Fmt.orDash(detail.name())), dw - 60), dx + 52, y + 10, Palette.TEXT, false);
        g.drawString(font, detail.id().toString().substring(0, 13) + "…", dx + 52, y + 22, Palette.TEXT_DIM, false);
        int cx = dx + 8, cy = y + 50;
        int[] counts = {detail.cleared(), detail.refused(), detail.interrupted(), detail.abandoned()};
        String[] keys = {"cleared", "refused", "interrupted", "abandoned"};
        int[] cols = {Palette.OK, Palette.BAD, Palette.WARN, 0xFFC0A060};
        int cw = (dw - 16) / 4;
        for (int i = 0; i < 4; i++) {
            g.drawString(font, Integer.toString(counts[i]), cx + i * cw, cy, cols[i], false);
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.outcome." + keys[i]), cw - 2), cx + i * cw, cy + 10, Palette.TEXT_DIM, false);
        }
        int ly = cy + 26;
        g.drawString(font, Component.translatable("borderlink.bms.profile.documents"), dx + 8, ly, Palette.TEXT, false);
        ly += 11;
        if (detail.passports().isEmpty()) { g.drawString(font, Component.translatable("borderlink.bms.profile.no_documents"), dx + 8, ly, Palette.TEXT_DIM, false); ly += 11; }
        for (var p : detail.passports()) {
            if (ly > y + dh - 70) break;
            g.drawString(font, Fmt.clip(font, Component.literal(p.serial() + " · " + Fmt.country(detail.countries(), p.countryId())), dw - 70), dx + 8, ly, Palette.TEXT, false);
            Component st = PassportsPane.status(p.status(), p.daysLeft());
            g.drawString(font, st, dx + dw - 8 - font.width(st), ly, PassportsPane.statusColour(p.status(), p.daysLeft()), false);
            ly += 11;
        }
        ly += 4;
        if (!detail.alerts().isEmpty() && ly <= y + dh - 40) {
            var a = detail.alerts().get(0);
            g.drawWordWrap(font, Component.translatable("borderlink.bms.profile.overstay", Fmt.shortTime(a.stayUntilMillis()), Fmt.country(detail.countries(), a.countryId())), dx + 8, ly, dw - 16, Palette.WARN);
            ly += 11 * Math.max(1, font.split(Component.translatable("borderlink.bms.profile.overstay", Fmt.shortTime(a.stayUntilMillis()), Fmt.country(detail.countries(), a.countryId())), dw - 16).size()) + 4;
        }
        if (!detail.authorizations().isEmpty() && ly <= y + dh - 40) {
            g.drawString(font, Component.translatable("borderlink.bms.profile.authorizations"), dx + 8, ly, Palette.TEXT, false);
            ly += 11;
            for (var a : detail.authorizations()) {
                if (ly > y + dh - 50) break;
                g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.kind." + a.kind().key()).append(" · " + Fmt.country(detail.countries(), a.issuerCountryId())), dw - 90), dx + 8, ly, Palette.TEXT, false);
                Component st = Fmt.authStatus(a.status());
                g.drawString(font, st, dx + dw - 8 - font.width(st), ly, Fmt.authColour(a.status()), false);
                ly += 11;
            }
            ly += 4;
        }
        g.drawString(font, Component.translatable("borderlink.bms.profile.recent"), dx + 8, ly, Palette.TEXT, false);
        ly += 11;
        for (BorderEvent e : detail.recent()) {
            if (ly > y + dh - 12) break;
            g.drawString(font, Fmt.clip(font, Component.literal(Fmt.shortTime(e.epochMillisUtc()) + " "), 80), dx + 8, ly, Palette.TEXT_DIM, false);
            g.drawString(font, Fmt.clip(font, Fmt.outcome(e.outcome()).copy().append(" · " + Fmt.orDash(e.checkpointName())), dw - 100), dx + 90, ly, Fmt.colour(e.outcome()), false);
            ly += 11;
        }
    }

    @Override
    Table<?> table() { return table; }
}
