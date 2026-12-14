package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.GateSchedule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Map;

/** Checkpoint monitoring and remote control: live phase, operating override, 7-day activity, close / reopen / maintenance / safe reset, and daily opening hours. */
final class GatesPane extends Pane {

    private final Table<BmsResponse.GateRow> table = new Table<>();
    private Map<String, String> names = Map.of();
    private boolean truncated;
    private Button close, reopen, maintenance, reset, setHours, clearHours;
    private EditBox openAt, closeAt;
    private long lastPoll;

    GatesPane(BmsScreen s) {
        super(s);
        table.emptyKey = "borderlink.bms.empty.gates";
        table.cols.add(Table.Col.of("borderlink.bms.col.checkpoint", 1.6f, g -> Component.literal(Fmt.orDash(g.name()))));
        table.cols.add(Table.Col.of("borderlink.bms.col.authority", 1.2f, g -> Component.literal(Fmt.country(names, g.authority()))));
        table.cols.add(new Table.Col<>("borderlink.bms.col.state", 1.3f, g -> state(g), g -> g.ops() == BmsState.Ops.NORMAL ? Palette.OK : Palette.WARN));
        table.cols.add(Table.Col.of("borderlink.bms.col.phase", 1.2f, g -> g.phase().isEmpty() ? Component.literal("—") : Component.translatableWithFallback("borderlink.bms.phase." + g.phase().toLowerCase(java.util.Locale.ROOT), g.phase())));
        table.cols.add(new Table.Col<>("borderlink.bms.col.activity7", 1.4f,
                g -> Component.translatable("borderlink.bms.gate.activity", g.cleared7d(), g.refused7d(), g.other7d()), g -> Palette.TEXT_DIM));
    }

    private static Component state(BmsResponse.GateRow g) {
        Component base = Component.translatable("borderlink.bms.ops." + g.ops().name().toLowerCase(java.util.Locale.ROOT));
        return g.resetPending() ? base.copy().append(" · ").append(Component.translatable("borderlink.bms.ops.reset_pending")) : base;
    }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        table.bounds(x, y, w, h - 96);
        int by = y + h - 18;
        int bw = Math.max(70, Math.min(110, (w - 12) / 4));
        close = s.add(Button.builder(Component.translatable("borderlink.bms.gate.close"), b -> ops(BmsState.Ops.CLOSED)).bounds(x, by, bw, 16).build());
        maintenance = s.add(Button.builder(Component.translatable("borderlink.bms.gate.maintenance"), b -> ops(BmsState.Ops.MAINTENANCE)).bounds(x + bw + 4, by, bw, 16).build());
        reopen = s.add(Button.builder(Component.translatable("borderlink.bms.gate.reopen"), b -> ops(BmsState.Ops.NORMAL)).bounds(x + 2 * (bw + 4), by, bw, 16).build());
        reset = s.add(Button.builder(Component.translatable("borderlink.bms.gate.reset"), b -> {
            var g = table.selectedRow();
            if (g != null) s.confirm(Component.translatable("borderlink.bms.gate.reset.title"), Component.translatable("borderlink.bms.gate.reset.confirm", g.name()),
                    () -> s.request(new BmsRequest.Reset(g.equipment())));
        }).bounds(x + 3 * (bw + 4), by, bw, 16).build());
        int hy = y + h - 38;
        openAt = new EditBox(s.font(), x, hy, 44, 16, Component.translatable("borderlink.bms.gate.hours.open"));
        openAt.setHint(Component.translatable("borderlink.bms.gate.hours.open").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        openAt.setMaxLength(5);
        s.add(openAt);
        closeAt = new EditBox(s.font(), x + 48, hy, 44, 16, Component.translatable("borderlink.bms.gate.hours.close"));
        closeAt.setHint(Component.translatable("borderlink.bms.gate.hours.close").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        closeAt.setMaxLength(5);
        s.add(closeAt);
        setHours = s.add(Button.builder(Component.translatable("borderlink.bms.gate.hours.set"), b -> doSetHours()).bounds(x + 96, hy, bw, 16).build());
        clearHours = s.add(Button.builder(Component.translatable("borderlink.bms.gate.hours.clear"), b -> {
            var g = table.selectedRow();
            if (g != null) s.request(new BmsRequest.SetHours(g.equipment(), -1, -1));
        }).bounds(x + 100 + bw, hy, bw, 16).build());
        buttons();
    }

    private void doSetHours() {
        var g = table.selectedRow();
        if (g == null) return;
        var o = GateSchedule.parseClock(openAt.getValue()); var c = GateSchedule.parseClock(closeAt.getValue());
        if (o.isEmpty() || c.isEmpty() || o.get().equals(c.get())) { badHours = true; return; }
        badHours = false;
        s.request(new BmsRequest.SetHours(g.equipment(), o.get(), c.get()));
    }

    /** The last "set hours" entry was not two different times of day; shown in red until another gate is selected or a valid entry is made. */
    private boolean badHours;

    private void ops(BmsState.Ops ops) {
        var g = table.selectedRow();
        if (g == null) return;
        if (ops == BmsState.Ops.NORMAL) s.request(new BmsRequest.SetOps(g.equipment(), ops));
        else s.confirm(Component.translatable("borderlink.bms.gate.ops.title"),
                Component.translatable("borderlink.bms.gate.ops.confirm." + ops.name().toLowerCase(java.util.Locale.ROOT), g.name()),
                () -> s.request(new BmsRequest.SetOps(g.equipment(), ops)));
    }

    private void buttons() {
        if (close == null) return;
        var g = table.selectedRow();
        boolean can = g != null && s.canAdminister(g.authority());
        close.active = can && g.ops() != BmsState.Ops.CLOSED;
        maintenance.active = can && g.ops() != BmsState.Ops.MAINTENANCE;
        reopen.active = can && g.ops() != BmsState.Ops.NORMAL;
        reset.active = can && !g.resetPending();
        setHours.active = can;
        clearHours.active = can && !g.hours().isEmpty();
        openAt.active = can;
        closeAt.active = can;
    }

    @Override
    void onOpen() { s.request(new BmsRequest.Checkpoints()); lastPoll = System.currentTimeMillis(); }

    @Override
    void tick() {
        // Live phase changes are not pushed; re-ask now and then while this tab is open (one small, scoped request).
        if (System.currentTimeMillis() - lastPoll > 5000) onOpen();
    }

    @Override
    boolean onResponse(BmsResponse r) {
        if (r instanceof BmsResponse.Gates gs) {
            var keep = table.selectedRow();
            names = gs.countries();
            truncated = gs.truncated();
            table.set(gs.gates());
            table.selected = -1;
            if (keep != null) for (int i = 0; i < gs.gates().size(); i++) if (gs.gates().get(i).equipment().equals(keep.equipment())) table.selected = i;
            buttons();
            return true;
        }
        if (r instanceof BmsResponse.Ack a && a.ok()) { onOpen(); return false; }
        return false;
    }

    @Override
    boolean mouseClicked(double mx, double my, int button) {
        boolean hit = table.click(mx, my);
        if (hit) { badHours = false; buttons(); }
        return hit;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        table.render(g, font, mx, my);
        int dy = y + h - 92;
        var gate = table.selectedRow();
        if (gate == null) {
            g.drawString(font, Component.translatable("borderlink.bms.gate.select"), x, dy, Palette.TEXT_DIM, false);
        } else {
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.gate.detail", gate.dimension(), gate.x(), gate.y(), gate.z(),
                    Fmt.country(names, gate.origin()), Fmt.country(names, gate.destination())), w), x, dy, Palette.TEXT, false);
            Component hours = badHours ? Component.translatable("borderlink.bms.err.hours")
                    : gate.hours().isEmpty() ? Component.translatable("borderlink.bms.gate.hours.none") : Component.translatable("borderlink.bms.gate.hours.current", gate.hours());
            g.drawString(font, Fmt.clip(font, hours, w), x, dy + 11, badHours ? Palette.BAD : Palette.TEXT_DIM, false);
            if (gate.ops() != BmsState.Ops.NORMAL) {
                g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.gate.since", Fmt.orDash(gate.opsBy()), Fmt.shortTime(gate.opsSinceMillis())), w), x, dy + 22, Palette.WARN, false);
            }
            if (!s.canAdminister(gate.authority())) g.drawString(font, Component.translatable("borderlink.bms.gate.readonly"), x, dy + 33, Palette.TEXT_DIM, false);
        }
        if (truncated) g.drawString(font, Component.translatable("borderlink.bms.gate.truncated", BmsResponse.Gates.MAX), x, dy + 44, Palette.WARN, false);
    }

    @Override
    Table<?> table() { return table; }
}
