package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Administrative history: who changed what (territory, countries, gates, passports, exports), limited to what the viewer may see. */
final class AuditPane extends Pane {

    private final Table<BmsResponse.AuditRow> table = new Table<>();
    private int total, offset;
    private Button prev, next;

    AuditPane(BmsScreen s) {
        super(s);
        table.emptyKey = "borderlink.bms.empty.audit";
        table.cols.add(new Table.Col<>("borderlink.bms.col.time", 1.4f, r -> Component.literal(Fmt.shortTime(r.epochMillisUtc())), r -> Palette.TEXT_DIM));
        table.cols.add(Table.Col.of("borderlink.bms.col.who", 1.1f, r -> Component.literal(Fmt.orDash(r.actor()))));
        table.cols.add(Table.Col.of("borderlink.bms.col.what", 5f, r -> Component.literal(r.summary())));
    }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        table.bounds(x, y, w, h - 20);
        prev = s.add(Button.builder(Component.literal("◀"), b -> reload(Math.max(0, offset - table.capacity()))).bounds(x, y + h - 16, 20, 14).build());
        next = s.add(Button.builder(Component.literal("▶"), b -> reload(offset + table.capacity())).bounds(x + 24, y + h - 16, 20, 14).build());
        pager();
    }

    private void reload(int off) { offset = off; s.request(new BmsRequest.Audit(off, table.capacity())); }

    private void pager() { if (prev != null) { prev.active = offset > 0; next.active = offset + table.capacity() < total; } }

    @Override
    void onOpen() { reload(offset); }

    @Override
    boolean onResponse(BmsResponse r) {
        if (!(r instanceof BmsResponse.AuditPage a)) return false;
        table.set(a.page().rows());
        total = a.page().total();
        offset = a.page().offset();
        pager();
        return true;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        table.render(g, s.font(), mx, my);
        int shownTo = Math.min(total, offset + table.rows.size());
        g.drawString(s.font(), total == 0 ? Component.translatable("borderlink.bms.pager.none") : Component.translatable("borderlink.bms.pager", offset + 1, shownTo, total), x + 50, y + h - 13, Palette.TEXT_DIM, false);
    }

    @Override
    Table<?> table() { return table; }
}
