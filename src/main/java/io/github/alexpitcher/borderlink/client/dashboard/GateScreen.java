package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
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
 * passports the lane takes. A staffed booth's gate has a second section on the same screen: the booth number and sign title, whether the
 * booth is open (staffed) or closed, how long the officer inspects, and the officer's appearance. Nothing is sent until Apply, and one Apply
 * saves both sections or neither.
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

    /** The booth section, when this gate is a staffed booth. */
    private final io.github.alexpitcher.borderlink.core.booth.BoothSettings booth;
    private net.minecraft.client.gui.components.EditBox numberBox, titleBox;
    private Button openButton, inspectButton, appearanceButton;
    private boolean boothOpen;
    private int inspectIndex, appearance;
    private Component boothProblem;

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
        if (s.anyCountry()) foreignIndex = others.size();   // a departure to any country (#258) is the slot after the countries
        this.booth = gate.booth();
        if (booth != null) {
            boothOpen = booth.open();
            appearance = booth.appearance();
            int[] c = io.github.alexpitcher.borderlink.core.booth.BoothSettings.INSPECT_CHOICES;
            for (int i = 0; i < c.length; i++) if (c[i] == booth.inspectSeconds()) inspectIndex = i;
        }
    }

    /** Where the panel starts: centred, and never above the top of the window (the booth section makes it taller). */
    private int top() { return booth == null ? height / 2 - 60 : Math.max(14, (height - panelHeight()) / 2 + 12); }

    /** The panel's height. */
    private int panelHeight() { return booth == null ? 176 : 230; }

    /** The panel's width: a little wider with the booth section, whose last row has three buttons. */
    private int panelWidth() { return Math.min(booth == null ? 260 : 300, width - 24); }

    @Override
    protected void init() {
        int w = panelWidth();
        int x = (width - w) / 2;
        int y = top();
        directionButton = addRenderableWidget(Button.builder(Component.empty(), b -> { direction = direction == Direction.ARRIVAL ? Direction.DEPARTURE : Direction.ARRIVAL; refresh(); })
                .bounds(x, y + 34, w, 20).build());
        foreignButton = addRenderableWidget(Button.builder(Component.empty(), b -> { if (slots() > 0) foreignIndex = (foreignIndex + 1) % slots(); refresh(); })
                .bounds(x, y + 58, w, 20).build());
        authorityButton = addRenderableWidget(Button.builder(Component.empty(), b -> { foreignRuns = !foreignRuns; refresh(); })
                .bounds(x, y + 82, w, 20).build());
        laneButton = addRenderableWidget(Button.builder(Component.empty(), b -> { lane = LaneMode.values()[(lane.ordinal() + 1) % LaneMode.values().length]; refresh(); })
                .bounds(x, y + 106, w, 20).build());
        int by = y + 134;
        if (booth != null) {
            // the booth section: number and title, then open/closed, inspection length and appearance side by side
            int nw = 40;
            numberBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font, x, y + 140, nw, 20, Component.translatable("borderlink.dash.booth.number")));
            numberBox.setMaxLength(io.github.alexpitcher.borderlink.core.gate.OverheadInfo.MAX_LANE_LABEL);
            numberBox.setValue(booth.laneLabel());
            numberBox.setHint(Component.translatable("borderlink.dash.booth.number_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            numberBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.booth.number")));
            numberBox.setResponder(v -> refresh());
            titleBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font, x + nw + 4, y + 140, w - nw - 4, 20, Component.translatable("borderlink.dash.booth.title_label")));
            titleBox.setMaxLength(io.github.alexpitcher.borderlink.core.booth.BoothSettings.MAX_TITLE);
            titleBox.setValue(booth.title());
            titleBox.setHint(Component.translatable("borderlink.dash.booth.title_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            titleBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.booth.title_tip")));
            titleBox.setResponder(v -> refresh());
            int cw = (w - 8) / 3;
            openButton = addRenderableWidget(Button.builder(Component.empty(), b -> { boothOpen = !boothOpen; refresh(); }).bounds(x, y + 164, cw, 20)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.booth.open_tip"))).build());
            inspectButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
                inspectIndex = (inspectIndex + 1) % io.github.alexpitcher.borderlink.core.booth.BoothSettings.INSPECT_CHOICES.length; refresh(); })
                    .bounds(x + cw + 4, y + 164, cw, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.booth.inspect_tip"))).build());
            appearanceButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
                appearance = (appearance + 1) % io.github.alexpitcher.borderlink.core.booth.BoothSettings.APPEARANCES; refresh(); })
                    .bounds(x + (cw + 4) * 2, y + 164, w - (cw + 4) * 2, 20).build());
            by = y + 196;
        }
        int bw = (w - 8) / 3;
        apply = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.gate.apply"), b -> apply()).bounds(x, by, bw, 20).build());
        clear = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.gate.clear"), b -> clear()).bounds(x + bw + 4, by, bw, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("borderlink.dash.gate.clear.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.cancel"), b -> onClose()).bounds(x + (bw + 4) * 2, by, bw, 20).build());
        refresh();
    }

    /** The foreign choices: every other country, plus "any country" for a departure (#258). */
    private int slots() { return others.size() + (direction == Direction.DEPARTURE ? 1 : 0); }

    private boolean anyChosen() { return direction == Direction.DEPARTURE && foreignIndex >= others.size(); }

    private String foreignId() {
        if (anyChosen()) return GateSetting.ANY_COUNTRY;
        return others.isEmpty() ? "" : others.get(foreignIndex).id();
    }

    private String name(String id) {
        if (id.isEmpty()) return Component.translatable("borderlink.dash.gate.unclaimed").getString();
        if (GateSetting.ANY_COUNTRY.equals(id)) return Component.translatable("borderlink.dash.gate.any_country").getString();
        return model.country(id).map(CountryInfo::name).orElse(id);
    }

    private void refresh() {
        // "any country" has no authority of its own: this country runs the gate, so "run by" is not offered
        if (anyChosen()) foreignRuns = false;
        if (foreignIndex >= slots()) foreignIndex = Math.max(0, slots() - 1);
        String here = name(gate.location());
        directionButton.setMessage(Component.translatable("borderlink.dash.gate.direction." + direction.name().toLowerCase(Locale.ROOT), here));
        foreignButton.setMessage(Component.translatable("borderlink.dash.gate.foreign." + direction.name().toLowerCase(Locale.ROOT), slots() == 0 ? "-" : name(foreignId())));
        if (!foreignRuns && gate.location().isEmpty()) {
            authorityButton.setMessage(Component.translatable("borderlink.dash.gate.run_by_none"));
        } else {
            authorityButton.setMessage(Component.translatable(foreignRuns ? "borderlink.dash.gate.run_by_foreign" : "borderlink.dash.gate.run_by_local", foreignRuns && !others.isEmpty() ? name(foreignId()) : here));
        }
        laneButton.setMessage(Component.translatable("borderlink.dash.gate.lane." + lane.name().toLowerCase(Locale.ROOT)));
        foreignButton.active = slots() > 1;
        authorityButton.active = !anyChosen();
        boothProblem = null;
        if (booth != null) {
            openButton.setMessage(Component.translatable(boothOpen ? "borderlink.dash.booth.open" : "borderlink.dash.booth.closed")
                    .withStyle(boothOpen ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
            int sec = io.github.alexpitcher.borderlink.core.booth.BoothSettings.INSPECT_CHOICES[inspectIndex];
            inspectButton.setMessage(sec == 0 ? Component.translatable("borderlink.dash.booth.inspect_default")
                    : Component.translatable("borderlink.dash.booth.inspect", sec));
            appearanceButton.setMessage(Component.translatable("borderlink.dash.booth.appearance", appearance + 1, io.github.alexpitcher.borderlink.core.booth.BoothSettings.APPEARANCES));
            String p = boothDraft().problem();
            if (p != null) boothProblem = Component.translatable(p);
        }
        apply.active = !others.isEmpty() && !model.busy() && boothProblem == null;
        clear.active = !gate.setting().equals(io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE) && !model.busy();
    }

    private io.github.alexpitcher.borderlink.core.booth.BoothSettings boothDraft() {
        return new io.github.alexpitcher.borderlink.core.booth.BoothSettings(numberBox.getValue().trim(), titleBox.getValue(), boothOpen,
                io.github.alexpitcher.borderlink.core.booth.BoothSettings.INSPECT_CHOICES[inspectIndex], appearance);
    }

    private void apply() {
        var setup = new io.github.alexpitcher.borderlink.core.dashboard.Request.ConfigureGate(gate.id(), direction, foreignId(), foreignRuns ? foreignId() : "", lane);
        if (booth != null) model.configureBooth(gate.id(), setup, boothDraft()).ifPresent(DashboardClient::send);
        else model.configureGate(gate.id(), direction, foreignId(), foreignRuns ? foreignId() : "", lane).ifPresent(DashboardClient::send);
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
        int w = panelWidth();
        int x = (width - w) / 2;
        int y = top();
        g.fill(x - 8, y - 12, x + w + 8, y - 12 + panelHeight(), Palette.PANEL);
        g.renderOutline(x - 8, y - 12, w + 16, panelHeight(), Palette.PANEL_EDGE);
        if (booth != null) {
            g.fill(x, y + 124, x + w, y + 125, Palette.PANEL_EDGE);
            g.drawString(font, Component.translatable("borderlink.dash.booth.heading"), x, y + 129, Palette.TEXT, false);
            if (boothProblem != null) g.drawString(font, boothProblem, x, y + 186, 0xFFFF6B6B, false);
        }
        g.drawString(font, title, x, y - 4, Palette.TEXT, false);
        model.country(gate.location()).ifPresent(c -> FlagRenderer.draw(g, c.flag(), x + w - 24, y - 6, 24, 14));
        g.drawString(font, Component.translatable("borderlink.dash.gate.at", gate.x() + ", " + gate.y() + ", " + gate.z(), name(gate.location())), x, y + 12, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.dash.gate.inherits"), x, y + 23, Palette.TEXT_DIM, false);
        super.render(g, mx, my, delta);
    }
}
