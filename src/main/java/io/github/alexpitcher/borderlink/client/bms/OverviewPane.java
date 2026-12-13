package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.Stats;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Daily, weekly and monthly figures, a 14-day chart, and the state of the checkpoints and passports the viewer may see. */
final class OverviewPane extends Pane {

    OverviewPane(BmsScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        s.add(Button.builder(Component.translatable("borderlink.bms.refresh"), b -> onOpen()).bounds(x + w - 70, y, 70, 16).build());
    }

    @Override
    void onOpen() { s.request(new BmsRequest.Overview()); }

    @Override
    boolean onResponse(BmsResponse r) { return r instanceof BmsResponse.Overview; }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        var o = s.overview();
        g.drawString(font, Component.translatable("borderlink.bms.overview.heading"), x, y + 4, Palette.TEXT, false);
        if (o == null) { g.drawString(font, Component.translatable("borderlink.bms.loading"), x, y + 24, Palette.TEXT_DIM, false); return; }
        Stats st = o.stats();

        // three period cards
        int cardW = Math.max(90, (w - 2 * 6) / 3), cardH = 86, cy = y + 22;
        String[] titles = {"borderlink.bms.period.day", "borderlink.bms.period.week", "borderlink.bms.period.month"};
        for (int i = 0; i < st.periods().size() && i < 3; i++) {
            Stats.Period p = st.periods().get(i);
            int cx = x + i * (cardW + 6);
            g.fill(cx, cy, cx + cardW, cy + cardH, Palette.MAP_BG);
            g.renderOutline(cx, cy, cardW, cardH, Palette.PANEL_EDGE);
            g.drawString(font, Component.translatable(titles[i]), cx + 5, cy + 4, Palette.TEXT_DIM, false);
            g.drawString(font, Integer.toString(p.attempts()), cx + 5, cy + 15, Palette.TEXT, false);
            g.drawString(font, Component.translatable("borderlink.bms.attempts"), cx + 5 + font.width(Integer.toString(p.attempts())) + 4, cy + 15, Palette.TEXT_DIM, false);
            String tv = Component.translatable("borderlink.bms.travellers", p.travellers()).getString();
            g.drawString(font, Fmt.clip(font, Component.literal("· " + tv), cardW - 12 - font.width(Integer.toString(p.attempts())) - 50), cx + 5 + font.width(Integer.toString(p.attempts())) + 4 + 54, cy + 15, Palette.TEXT_DIM, false);
            line(g, cx + 5, cy + 28, Palette.OK, "borderlink.bms.outcome.cleared", p.cleared(), cardW);
            line(g, cx + 5, cy + 38, Palette.BAD, "borderlink.bms.outcome.refused", p.refused(), cardW);
            line(g, cx + 5, cy + 48, Palette.WARN, "borderlink.bms.outcome.interrupted", p.interrupted(), cardW);
            line(g, cx + 5, cy + 58, 0xFFC0A060, "borderlink.bms.outcome.abandoned", p.abandoned(), cardW);
            String ed = Component.translatable("borderlink.bms.entries_departures", p.entries(), p.departures()).getString();
            g.drawString(font, Fmt.clip(font, Component.literal(ed), cardW - 8), cx + 5, cy + cardH - 12, Palette.TEXT_DIM, false);
        }

        // 14-day chart
        int chartY = cy + cardH + 10, chartH = Math.max(50, h - (chartY - y) - 40);
        g.drawString(font, Component.translatable("borderlink.bms.chart.heading"), x, chartY, Palette.TEXT, false);
        int cx0 = x, cw = Math.max(120, w - 200), top = chartY + 12;
        g.fill(cx0, top, cx0 + cw, top + chartH, Palette.MAP_BG);
        g.renderOutline(cx0, top, cw, chartH, Palette.PANEL_EDGE);
        List<Stats.Day> days = st.daily();
        int max = 1;
        for (Stats.Day d : days) max = Math.max(max, d.cleared() + d.refused() + d.other());
        int barArea = chartH - 12;
        int slot = Math.max(4, (cw - 8) / Math.max(1, days.size()));
        for (int i = 0; i < days.size(); i++) {
            Stats.Day d = days.get(i);
            int bx = cx0 + 4 + i * slot, base = top + chartH - 10;
            int hc = d.cleared() * barArea / max, hr = d.refused() * barArea / max, ho = d.other() * barArea / max;
            g.fill(bx, base - hc, bx + slot - 2, base, Palette.OK);
            g.fill(bx, base - hc - hr, bx + slot - 2, base - hc, Palette.BAD);
            g.fill(bx, base - hc - hr - ho, bx + slot - 2, base - hc - hr, Palette.WARN);
            if (i % 3 == 0 && slot >= 7) g.drawString(font, Fmt.day(d.dayStartMillis()), bx, top + chartH - 9, Palette.TEXT_DIM, false);
            int total = d.cleared() + d.refused() + d.other();
            if (mx >= bx && mx < bx + slot - 1 && my >= top && my < top + chartH && total > 0) {
                g.renderTooltip(font, Component.literal(Fmt.day(d.dayStartMillis()) + " UTC: " + d.cleared() + " / " + d.refused() + " / " + d.other()), mx, my);
            }
        }
        if (max > 1 || !days.isEmpty()) g.drawString(font, Integer.toString(max), cx0 + 3, top + 2, Palette.TEXT_DIM, false);

        // side facts
        int sx = cx0 + cw + 8;
        int sy = top;
        int fw = Math.max(40, w - (sx - x));
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.gates", o.gates()), fw), sx, sy, Palette.TEXT, false);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.gates_state", o.gates() - o.gatesClosed() - o.gatesMaintenance(), o.gatesClosed(), o.gatesMaintenance()), fw), sx, sy + 11, Palette.TEXT_DIM, false);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.passports", o.passportsValid(), o.passportsNotValid()), fw), sx, sy + 26, Palette.TEXT, false);
        g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.records", st.total()), fw), sx, sy + 41, Palette.TEXT, false);
        if (o.possibleOverstays() > 0) g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.overstays", o.possibleOverstays()), fw), sx, sy + 63, Palette.WARN, false);
        if (st.undated() > 0) g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.facts.undated", st.undated()), w - (sx - x)), sx, sy + 52, Palette.WARN, false);

        // legend
        int ly = top + chartH + 4;
        int lx = x;
        for (Object[] e : new Object[][]{{Palette.OK, "borderlink.bms.outcome.cleared"}, {Palette.BAD, "borderlink.bms.outcome.refused"}, {Palette.WARN, "borderlink.bms.legend.other"}}) {
            g.fill(lx, ly + 1, lx + 6, ly + 7, (Integer) e[0]);
            Component c = Component.translatable((String) e[1]);
            g.drawString(font, c, lx + 9, ly, Palette.TEXT_DIM, false);
            lx += 9 + font.width(c) + 12;
        }
    }

    private void line(GuiGraphics g, int x, int y, int colour, String key, int n, int cardW) {
        g.fill(x, y + 1, x + 5, y + 6, colour);
        g.drawString(s.font(), Fmt.clip(s.font(), Component.translatable(key), cardW - 40), x + 9, y, Palette.TEXT, false);
        String v = Integer.toString(n);
        g.drawString(s.font(), v, x + cardW - 14 - s.font().width(v), y, Palette.TEXT, false);
    }
}
