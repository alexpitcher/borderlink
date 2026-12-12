package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sets up one gate. The gate already knows where it stands (and so which country governs it); the only questions are the
 * direction of travel, the foreign country at the other end, whether a foreign authority runs the checkpoint, and which
 * passports the lane takes. Nothing is sent until Apply.
 */
final class GateScreen extends Screen {

    private final Screen parent;
    private final DashboardModel model;
    private final EquipmentInfo gate;

    private Direction direction;
    private int foreignIndex;
    private boolean foreignRuns;
    private LaneMode lane;
    private final List<CountryInfo> others = new ArrayList<>();

    private Button directionButton, foreignButton, authorityButton, laneButton, apply, clear;

    GateScreen(Screen parent, DashboardModel model, EquipmentInfo gate) {
        super(Component.translatable("borderlink.dash.gate.title"));
        this.parent = parent;
        this.model = model;
        this.gate = gate;
        var s = gate.setting();
        this.direction = s.direction() == null ? Direction.ARRIVAL : s.direction();
        this.lane = s.lane();
        this.foreignRuns = !s.authority().isEmpty();
        for (CountryInfo c : model.snapshot().countries()) if (!c.id().equals(gate.location())) others.add(c);
        for (int i = 0; i < others.size(); i++) if (others.get(i).id().equals(s.foreign())) foreignIndex = i;
    }

    @Override
    protected void init() {
        int w = Math.min(260, width - 24);
        int x = (width - w) / 2;
        int y = height / 2 - 60;
        directionButton = addRenderableWidget(Button.builder(Component.empty(), b -> { direction = direction == Direction.ARRIVAL ? Direction.DEPARTURE : Direction.ARRIVAL; refresh(); })
                .bounds(x, y + 34, w, 20).build());
        foreignButton = addRenderableWidget(Button.builder(Component.empty(), b -> { if (!others.isEmpty()) foreignIndex = (foreignIndex + 1) % others.size(); refresh(); })
                .bounds(x, y + 58, w, 20).build());
        authorityButton = addRenderableWidget(Button.builder(Component.empty(), b -> { foreignRuns = !foreignRuns; refresh(); })
                .bounds(x, y + 82, w, 20).build());
        laneButton = addRenderableWidget(Button.builder(Component.empty(), b -> { lane = LaneMode.values()[(lane.ordinal() + 1) % LaneMode.values().length]; refresh(); })
                .bounds(x, y + 106, w, 20).build());
        int bw = (w - 8) / 3;
        apply = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.gate.apply"), b -> apply()).bounds(x, y + 134, bw, 20).build());
        clear = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.gate.clear"), b -> clear()).bounds(x + bw + 4, y + 134, bw, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.gate.clear.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.cancel"), b -> onClose()).bounds(x + (bw + 4) * 2, y + 134, bw, 20).build());
        refresh();
    }

    private String foreignId() { return others.isEmpty() ? "" : others.get(foreignIndex).id(); }

    private String name(String id) { return model.country(id).map(CountryInfo::name).orElse(id); }

    private void refresh() {
        String here = name(gate.location());
        directionButton.setMessage(Component.translatable("borderlink.dash.gate.direction." + direction.name().toLowerCase(Locale.ROOT), here));
        foreignButton.setMessage(Component.translatable("borderlink.dash.gate.foreign." + direction.name().toLowerCase(Locale.ROOT), others.isEmpty() ? "-" : name(foreignId())));
        authorityButton.setMessage(Component.translatable(foreignRuns ? "borderlink.dash.gate.run_by_foreign" : "borderlink.dash.gate.run_by_local", foreignRuns && !others.isEmpty() ? name(foreignId()) : here));
        laneButton.setMessage(Component.translatable("borderlink.dash.gate.lane." + lane.name().toLowerCase(Locale.ROOT)));
        foreignButton.active = others.size() > 1;
        apply.active = !others.isEmpty() && !model.busy();
        clear.active = !gate.setting().equals(io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE) && !model.busy();
    }

    private void apply() {
        model.configureGate(gate.id(), direction, foreignId(), foreignRuns ? foreignId() : "", lane).ifPresent(DashboardClient::send);
        onClose();
    }

    private void clear() {
        model.clearGateChoice(gate.id()).ifPresent(DashboardClient::send);
        onClose();
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        int w = Math.min(260, width - 24);
        int x = (width - w) / 2;
        int y = height / 2 - 60;
        g.fill(x - 8, y - 12, x + w + 8, y + 164, Palette.PANEL);
        g.renderOutline(x - 8, y - 12, w + 16, 176, Palette.PANEL_EDGE);
        g.drawString(font, title, x, y - 4, Palette.TEXT, false);
        model.country(gate.location()).ifPresent(c -> FlagRenderer.draw(g, c.flag(), x + w - 24, y - 6, 24, 14));
        g.drawString(font, Component.translatable("borderlink.dash.gate.at", gate.x() + ", " + gate.y() + ", " + gate.z(), name(gate.location())), x, y + 12, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.dash.gate.inherits"), x, y + 23, Palette.TEXT_DIM, false);
        super.render(g, mx, my, delta);
    }
}
