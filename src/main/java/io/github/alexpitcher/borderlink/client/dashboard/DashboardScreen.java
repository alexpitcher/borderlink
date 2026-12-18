package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.client.dashboard.layer.MapLayers;
import io.github.alexpitcher.borderlink.compat.TransitSources;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Country Administration dashboard: a searchable country list on the left, the map in the middle, the selected
 * country's details on the right, Save / Cancel along the bottom. Nothing here decides anything: it shows what the server
 * sent, lets the admin sketch changes locally, and sends them only on Save.
 */
public final class DashboardScreen extends Screen {

    private static final int MARGIN = 6, TOP = 24, BOTTOM = 26, ROW_H = 22;

    private final DashboardModel model;
    private final MapWidget map;
    private EditBox search;
    private Button save, cancel, add, custom, edit, remove, removeZone, fit, dimension, equipment, conflict, across;
    private int listX, listY, listW, listH, rightX, rightW;
    private double listScroll;
    private boolean closing;
    private boolean layersOpen;
    private int panelX, panelY, panelW;
    private static final int LAYER_ROW = 14;

    public DashboardScreen(DashboardSnapshot snapshot) {
        super(Component.translatable("borderlink.dash.title"));
        this.model = new DashboardModel(snapshot);
        this.map = new MapWidget(model, this::onEquipmentClicked);
    }

    // ------------------------------------------------------------------ hooks for the dev showcase and tests
    // They only expose what a person sees (where a world point is on screen; which button says what); every action still goes
    // through the screen's normal mouse/keyboard handling.

    /** Where a world X/Z point is on the screen right now. */
    public double[] screenPosOf(double worldX, double worldZ) {
        return new double[]{map.view.toScreenX(worldX), map.view.toScreenY(worldZ)};
    }

    /** The visible, enabled button (this screen's or its own widgets') whose label is the translation of {@code key}. */
    public Button buttonLabelled(String key) {
        for (var child : children()) {
            if (child instanceof Button b && b.visible && b.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals(key)) return b;
        }
        return null;
    }

    /** Turns a map layer on or off, exactly as the Layers panel does. */
    public void setLayer(String layerId, boolean on) { map.layers.set(layerId, on); }

    public DashboardModel modelForTests() { return model; }

    /** Centre the map on a world point at a scale (screen pixels per block), as panning and zooming would. */
    public void focusMap(double worldX, double worldZ, double scale) {
        map.view.setScale(scale);
        map.view.centreOn(worldX, worldZ);
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        boolean wide = width >= 520;
        int sideW = Math.max(110, Math.min(170, width * 28 / 100));
        rightW = wide ? 150 : 0;
        listX = MARGIN;
        listW = sideW;
        listY = TOP + 22;
        int bottomBarY = height - BOTTOM;
        listH = bottomBarY - 8 - 64 - listY - 2;
        rightX = width - MARGIN - rightW;

        search = new EditBox(font, listX, TOP, listW, 18, Component.translatable("borderlink.dash.search"));
        search.setHint(Component.translatable("borderlink.dash.search").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(model.search());
        search.setResponder(s -> { model.setSearch(s); listScroll = 0; });
        addRenderableWidget(search);

        add = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.add_country"), b -> openPresetPicker())
                .bounds(listX, listY + listH + 2, listW, 20).build());
        custom = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.new_country"), b -> minecraft.setScreen(new CountryScreen(this, model, null)))
                .bounds(listX, listY + listH + 24, listW, 20).tooltip(Tooltip.create(Component.translatable("borderlink.dash.new_country.tip"))).build());

        across = addRenderableWidget(Button.builder(acrossLabel(), b -> model.setPassportsAcrossDimensions(!model.snapshot().passportsAcrossDimensions()).ifPresent(DashboardClient::send))
                .bounds(listX, listY + listH + 46, listW, 20).build());

        int mapX = listX + listW + MARGIN;
        int mapW = (wide ? rightX - MARGIN : width - MARGIN) - mapX;
        map.setBounds(mapX, TOP, Math.max(40, mapW), bottomBarY - 6 - TOP);

        // top bar: dimension switch, zoom, fit, attention
        int mw = Math.max(40, mapW);
        int bx = mapX + mw - 20;
        addRenderableWidget(Button.builder(Component.literal("+"), b -> map.zoom(1.5)).bounds(bx, TOP + 4, 16, 16).tooltip(Tooltip.create(Component.translatable("borderlink.dash.zoom_in"))).build());
        addRenderableWidget(Button.builder(Component.literal("−"), b -> map.zoom(1 / 1.5)).bounds(bx, TOP + 22, 16, 16).tooltip(Tooltip.create(Component.translatable("borderlink.dash.zoom_out"))).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.centre_me"), b -> map.centreOnPlayer()).bounds(bx - 38, TOP + 4, 34, 16).tooltip(Tooltip.create(Component.translatable("borderlink.dash.centre_me.tip"))).build());
        dimension = addRenderableWidget(Button.builder(dimensionLabel(), b -> cycleDimension()).bounds(mapX + 4, TOP + 4, 84, 16).tooltip(Tooltip.create(Component.translatable("borderlink.dash.dimension.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.layers"), b -> layersOpen = !layersOpen).bounds(mapX + 91, TOP + 4, 54, 16).tooltip(Tooltip.create(Component.translatable("borderlink.dash.layers.tip"))).build());
        equipment = addRenderableWidget(Button.builder(Component.empty(), b -> openEquipmentPicker()).bounds(mapX + 148, TOP + 4, Math.max(56, Math.min(100, mw - 148 - 62)), 16).build());
        boolean roomy = mw >= 410;        // the conflicts button fits on the first row only when it clears the zoom and centre buttons
        conflict = addRenderableWidget(Button.builder(Component.empty(), b -> openConflicts()).bounds(mapX + (roomy ? 251 : 4), TOP + (roomy ? 4 : 22), 96, 16).build());
        panelX = mapX + 91;
        panelY = TOP + 22;
        panelW = 168;

        int bw = Math.max(54, Math.min(80, width / 8));
        save = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.save"), b -> doSave()).bounds(width - MARGIN - bw * 2 - 4, bottomBarY, bw, 20).build());
        cancel = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.cancel"), b -> onClose()).bounds(width - MARGIN - bw, bottomBarY, bw, 20).build());

        if (wide) {
            int ry = TOP + 100;
            edit = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.edit_country"), b -> model.selectedCountry().ifPresent(c -> minecraft.setScreen(new CountryScreen(this, model, c)))).bounds(rightX, ry, rightW, 18).build());
            fit = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.fit"), b -> model.selectedCountryId().ifPresent(map::fitCountry)).bounds(rightX, ry + 20, rightW, 18).build());
            removeZone = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.remove_zone"), b -> model.removeSelectedRegion()).bounds(rightX, ry + 40, rightW, 18).build());
            remove = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.remove_country"), b -> removeCountry()).bounds(rightX, ry + 60, rightW, 18).build());
            addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.timetable"), b -> io.github.alexpitcher.borderlink.client.timetable.TimetableClient.open())
                    .bounds(rightX, ry + 84, rightW, 18).tooltip(Tooltip.create(Component.translatable("borderlink.dash.timetable.tip"))).build());
        } else {
            fit = removeZone = remove = edit = null;
            // no right-hand column on a narrow screen: the timetable button sits at the left of the bottom bar, where there is room
            addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.timetable"), b -> io.github.alexpitcher.borderlink.client.timetable.TimetableClient.open())
                    .bounds(MARGIN, bottomBarY, Math.max(60, Math.min(120, width - MARGIN * 2 - bw * 2 - 12)), 20).tooltip(Tooltip.create(Component.translatable("borderlink.dash.timetable.tip"))).build());
        }
        refreshButtons();
    }

    private Component acrossLabel() {
        return Component.translatable(model.snapshot().passportsAcrossDimensions() ? "borderlink.dash.across.on" : "borderlink.dash.across.off");
    }

    private Component dimensionLabel() {
        return dimensionName(model.dimension());
    }

    static Component dimensionName(String id) {
        String key = "borderlink.dash.dim." + id.replace(':', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) return Component.translatable(key);
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return Component.literal(path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1));
    }

    private void cycleDimension() {
        List<String> dims = model.dimensions();
        int i = dims.indexOf(model.dimension());
        model.setDimension(dims.get((i + 1) % dims.size()));
        dimension.setMessage(dimensionLabel());
    }

    private void refreshButtons() {
        boolean dirty = model.dirty();
        var viewer = model.snapshot().viewer();
        save.active = dirty && !model.busy() && model.conflicts().isEmpty();
        cancel.setMessage(Component.translatable(dirty ? "borderlink.dash.cancel" : "borderlink.dash.close"));
        add.active = !model.busy() && viewer.global();
        add.setTooltip(viewer.global() ? null : Tooltip.create(Component.translatable("borderlink.dash.operators_only")));
        custom.active = !model.busy() && viewer.global();
        across.active = !model.busy() && viewer.global();
        across.setMessage(acrossLabel());
        across.setTooltip(Tooltip.create(Component.translatable(viewer.global() ? "borderlink.dash.across.tip" : "borderlink.dash.operators_only")));
        if (dimension != null) dimension.active = model.dimensions().size() > 1;
        int attn = model.needsDirection().size();
        int total = model.snapshot().equipment().size();
        equipment.setMessage(Component.translatable(attn > 0 ? "borderlink.dash.equipment_button_attention" : "borderlink.dash.equipment_button", total, attn).withStyle(attn > 0 ? net.minecraft.ChatFormatting.YELLOW : net.minecraft.ChatFormatting.WHITE));
        int nc = model.conflicts().size();
        conflict.visible = nc > 0;
        conflict.setMessage(Component.translatable("borderlink.dash.conflicts_button", nc).withStyle(net.minecraft.ChatFormatting.RED));
        save.setTooltip(nc > 0 ? Tooltip.create(Component.translatable("borderlink.dash.status.resolve_first", nc)) : null);
        if (remove != null) {
            var c = model.selectedCountry();
            boolean mine = c.isPresent() && viewer.canAdminister(c.get().id());
            remove.active = c.isPresent() && viewer.global() && c.get().removable() && !model.busy();
            remove.setTooltip(c.isPresent() && !viewer.global() ? Tooltip.create(Component.translatable("borderlink.dash.operators_only"))
                    : c.isPresent() && !c.get().removable() ? Tooltip.create(Component.translatable("borderlink.dash.remove_block." + c.get().removeBlock())) : null);
            removeZone.active = model.selectedRegionId().isPresent();
            fit.active = c.isPresent();
            edit.active = mine && !model.busy();
            edit.setTooltip(c.isPresent() && !mine ? Tooltip.create(Component.translatable("borderlink.dash.not_your_country")) : null);
        }
    }

    // ------------------------------------------------------------------ actions

    private void doSave() {
        model.save().ifPresent(DashboardClient::send);
    }

    private void openPresetPicker() {
        List<PickerScreen.Card> cards = new ArrayList<>();
        for (var p : model.snapshot().presets()) {
            cards.add(new PickerScreen.Card(p.id(), Component.literal(p.name()),
                    Component.literal(p.added() ? Component.translatable("borderlink.dash.picker.added").getString() : p.code() + " · " + String.join("/", p.languages()).toUpperCase(Locale.ROOT)),
                    p.flag(), p.colour(), !p.added()));
        }
        minecraft.setScreen(new PickerScreen(this, Component.translatable("borderlink.dash.picker.preset_title"), Component.translatable("borderlink.dash.picker.preset_subtitle"),
                cards, Component.translatable("borderlink.dash.picker.no_presets"), id -> model.addCountry(id).ifPresent(DashboardClient::send)));
    }

    private void removeCountry() {
        model.selectedCountryId().flatMap(id -> model.removeCountry(id)).ifPresent(DashboardClient::send);
    }

    private void openEquipmentPicker() {
        List<PickerScreen.Card> cards = new ArrayList<>();
        List<EquipmentInfo> all = new ArrayList<>(model.snapshot().equipment());
        all.sort(java.util.Comparator.comparing((EquipmentInfo e) -> e.status() == Status.CROSSING || e.status() == Status.HOME ? 1 : 0).thenComparing(e -> e.type()).thenComparingInt(EquipmentInfo::x));
        for (EquipmentInfo e : all) {
            Component what = map.describe(e);
            cards.add(new PickerScreen.Card(e.id().toString(), MapWidget.typeName(e.type()),
                    Component.literal(e.x() + ", " + e.y() + ", " + e.z() + " · ").append(what),
                    model.country(e.location()).map(CountryInfo::flag).orElse(io.github.alexpitcher.borderlink.core.model.Flag.solid(0x888888)), 0, true));
        }
        minecraft.setScreen(new PickerScreen(this, Component.translatable("borderlink.dash.picker.equipment_title"), Component.translatable("borderlink.dash.picker.equipment_subtitle"),
                cards, Component.translatable("borderlink.dash.picker.empty"), id -> all.stream().filter(e -> e.id().toString().equals(id)).findFirst().ifPresent(e -> {
            model.setDimension(e.dimension());
            map.centreOn(e.x() + 0.5, e.z() + 0.5);
            onEquipmentClicked(e);
        })));
    }

    private void openConflicts() {
        if (!model.conflicts().isEmpty()) minecraft.setScreen(new ConflictScreen(this, model, this::refreshButtons));
    }

    /** Opened from a gate reader: show that gate on the map and go straight to its setup screen. */
    void focusGate(net.minecraft.core.BlockPos pos) {
        for (EquipmentInfo e : model.snapshot().equipment()) {
            if (minecraft.level != null && e.dimension().equals(minecraft.level.dimension().location().toString())
                    && e.type().endsWith(":gate") && e.x() == pos.getX() && e.y() == pos.getY() && e.z() == pos.getZ()) {
                model.setDimension(e.dimension());
                map.centreOn(e.x() + 0.5, e.z() + 0.5);
                onEquipmentClicked(e);
                return;
            }
        }
    }

    private void onEquipmentClicked(EquipmentInfo e) {
        if (!e.type().endsWith(":gate") || model.busy()) return;
        minecraft.setScreen(new GateScreen(this, model, e));
    }

    // ------------------------------------------------------------------ server -> screen

    void onUpdate(DashboardSnapshot snapshot, Reply reply) {
        int before = model.conflicts().size();
        model.onSnapshot(snapshot, reply);
        if (minecraft != null && minecraft.screen == this && dimension != null) {
            dimension.setMessage(dimensionLabel());
            refreshButtons();
            if (model.conflicts().size() > before) openConflicts();
        }
        if (minecraft != null && minecraft.screen instanceof CountryScreen cs) cs.onReply(reply);
    }

    void onServerClosed(Reply reply) {
        model.onClosed(reply);
        if (reply != null && minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(reply.key(), reply.args().toArray()), true);
        }
        closing = true;
        map.close();
        DashboardClient.finished(this);
        if (minecraft != null && minecraft.screen != null) minecraft.setScreen(null);
    }

    // ------------------------------------------------------------------ closing

    @Override
    public void onClose() {
        if (model.dirty() && !closing) {
            minecraft.setScreen(new ConfirmScreen(discard -> {
                if (discard) { model.discard(); finish(); } else minecraft.setScreen(this);
            }, Component.translatable("borderlink.dash.confirm.title"), Component.translatable("borderlink.dash.confirm.body", model.pendingCount()),
                    Component.translatable("borderlink.dash.confirm.yes"), Component.translatable("borderlink.dash.confirm.no")));
            return;
        }
        finish();
    }

    private void finish() {
        closing = true;
        map.close();
        DashboardClient.send(new Request.Close());
        DashboardClient.finished(this);
        minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (layersOpen && button == 0 && mx >= panelX && mx < panelX + panelW && my >= panelY && my < panelY + layerPanelHeight()) {
            int row = (int) ((my - panelY - 4) / LAYER_ROW);
            var toggles = map.layers.toggles();
            if (row >= 0 && row < toggles.size() && toggles.get(row).available()) map.layers.toggle(toggles.get(row).id());
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int row = (int) ((my - listY + listScroll) / ROW_H);
            List<CountryInfo> cs = model.filteredCountries();
            if (row >= 0 && row < cs.size()) {
                model.selectCountry(cs.get(row).id());
                map.fitCountry(cs.get(row).id());
                refreshButtons();
            }
            return true;
        }
        boolean used = map.mouseClicked(mx, my, button);
        if (used) refreshButtons();
        return used;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (map.mouseDragged(mx, my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (map.mouseReleased(mx, my)) { refreshButtons(); return true; }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void mouseMoved(double mx, double my) {
        map.mouseMoved(mx, my);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            double max = Math.max(0, model.filteredCountries().size() * ROW_H - listH);
            listScroll = Math.max(0, Math.min(max, listScroll - delta * ROW_H));
            return true;
        }
        return map.mouseScrolled(mx, my, delta) || super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && !search.isFocused()) { map.setSpaceHeld(true); return true; }
        if (!search.isFocused()) {
            if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) { model.removeSelectedRegion(); refreshButtons(); return true; }
            if (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD) { map.zoom(1.25); return true; }
            if (key == GLFW.GLFW_KEY_MINUS || key == GLFW.GLFW_KEY_KP_SUBTRACT) { map.zoom(0.8); return true; }
        }
        if (key == GLFW.GLFW_KEY_S && (mods & GLFW.GLFW_MOD_CONTROL) != 0) { doSave(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) map.setSpaceHeld(false);
        return super.keyReleased(key, scan, mods);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.drawString(font, title, MARGIN, 8, Palette.TEXT, true);
        refreshButtons();
        drawList(g, mx, my);
        map.render(g, mx, my);
        if (layersOpen) drawLayerPanel(g, mx, my);
        if (rightW > 0) drawDetails(g);
        drawStatus(g);
        super.render(g, mx, my, pt);
    }

    private void drawList(GuiGraphics g, int mx, int my) {
        g.fill(listX, listY, listX + listW, listY + listH, Palette.PANEL);
        g.renderOutline(listX - 1, listY - 1, listW + 2, listH + 2, Palette.PANEL_EDGE);
        List<CountryInfo> cs = model.filteredCountries();
        g.enableScissor(listX, listY, listX + listW, listY + listH);
        String sel = model.selectedCountryId().orElse("");
        for (int i = 0; i < cs.size(); i++) {
            CountryInfo c = cs.get(i);
            int y = listY + i * ROW_H - (int) listScroll;
            if (y + ROW_H < listY || y > listY + listH) continue;
            boolean hover = mx >= listX && mx < listX + listW && my >= y && my < y + ROW_H && my >= listY && my < listY + listH;
            if (c.id().equals(sel)) g.fill(listX, y, listX + listW, y + ROW_H, Palette.ROW_SELECTED);
            else if (hover) g.fill(listX, y, listX + listW, y + ROW_H, Palette.ROW_HOVER);
            FlagRenderer.draw(g, c.flag(), listX + 5, y + 4, 20, 14);
            int zones = model.regionsOf(c.id());
            g.drawString(font, font.plainSubstrByWidth(c.name(), listW - 62), listX + 31, y + 3, Palette.TEXT, false);
            g.drawString(font, c.code(), listX + 31, y + 12, Palette.TEXT_DIM, false);
            String z = Integer.toString(zones);
            g.drawString(font, z, listX + listW - font.width(z) - 6, y + 7, zones == 0 ? Palette.WARN : Palette.TEXT_DIM, false);
        }
        g.disableScissor();
        if (cs.isEmpty()) {
            Component msg = model.snapshot().countries().isEmpty() ? Component.translatable("borderlink.dash.no_countries") : Component.translatable("borderlink.dash.no_match", model.search());
            g.drawWordWrap(font, msg, listX + 6, listY + 8, listW - 12, Palette.TEXT_DIM);
        }
    }

    private Component transitStatus() {
        var tr = map.layers.transit();
        return switch (tr.state()) {
            case READY -> Component.translatable("borderlink.dash.layer.mtr_ready", tr.detail());
            case ABSENT -> Component.translatable("borderlink.dash.layer.mtr_absent");
            case UNSUPPORTED_VERSION -> Component.translatable("borderlink.dash.layer.mtr_unsupported", tr.detail(), TransitSources.MTR_MAJOR);
            case FAILED -> Component.translatable("borderlink.dash.layer.mtr_failed", tr.detail());
        };
    }

    private int layerPanelHeight() {
        return 8 + map.layers.toggles().size() * LAYER_ROW + 8 + font.wordWrapHeight(transitStatus(), panelW - 10);
    }

    private void drawLayerPanel(GuiGraphics g, int mx, int my) {
        var toggles = map.layers.toggles();
        int h = layerPanelHeight();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(panelX, panelY, panelX + panelW, panelY + h, 0xF0151A20);
        g.renderOutline(panelX - 1, panelY - 1, panelW + 2, h + 2, Palette.PANEL_EDGE);
        int y = panelY + 4;
        for (var t : toggles) {
            boolean on = map.layers.enabled(t.id());
            boolean hover = mx >= panelX && mx < panelX + panelW && my >= y && my < y + LAYER_ROW;
            if (hover) g.fill(panelX + 1, y, panelX + panelW - 1, y + LAYER_ROW, Palette.ROW_HOVER);
            g.renderOutline(panelX + 5, y + 2, 9, 9, Palette.TEXT_DIM);
            if (on) g.fill(panelX + 7, y + 4, panelX + 12, y + 9, Palette.OK);
            g.fill(panelX + 18, y + 3, panelX + 24, y + 10, Palette.opaque(t.swatch()));
            Component name = Component.translatable(t.nameKey());
            g.drawString(font, font.plainSubstrByWidth(name.getString(), panelW - 50), panelX + 29, y + 3, on ? Palette.TEXT : Palette.TEXT_DIM, false);
            if (!t.note().isEmpty()) {
                String n = t.note().equals("zoom") ? Component.translatable("borderlink.dash.layer.zoom_in").getString() : t.note();
                g.drawString(font, n, panelX + panelW - font.width(n) - 5, y + 3, Palette.TEXT_DIM, false);
            }
            y += LAYER_ROW;
        }
        g.drawWordWrap(font, transitStatus(), panelX + 5, y + 4, panelW - 10, map.layers.transit().ready() ? Palette.OK : Palette.TEXT_DIM);
        g.pose().popPose();
    }

    private void drawDetails(GuiGraphics g) {
        int x = rightX, y = TOP;
        g.fill(x, y, x + rightW, y + 92, Palette.PANEL);
        g.renderOutline(x - 1, y - 1, rightW + 2, 94, Palette.PANEL_EDGE);
        var c = model.selectedCountry();
        if (c.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("borderlink.dash.hint.pick_country"), x + 6, y + 8, rightW - 12, Palette.TEXT_DIM);
            return;
        }
        CountryInfo ci = c.get();
        FlagRenderer.draw(g, ci.flag(), x + 6, y + 6, 36, 24);
        g.drawString(font, font.plainSubstrByWidth(ci.name(), rightW - 54), x + 48, y + 7, Palette.TEXT, true);
        g.drawString(font, ci.code(), x + 48, y + 19, Palette.TEXT_DIM, false);
        g.fill(x + rightW - 14, y + 19, x + rightW - 6, y + 27, Palette.opaque(ci.colour()));
        int ty = y + 38;
        g.drawString(font, Component.translatable("borderlink.dash.zones", model.regionsOf(ci.id())), x + 6, ty, Palette.TEXT, false);
        g.drawString(font, Component.translatable("borderlink.dash.equipment", ci.equipment()), x + 6, ty + 12, Palette.TEXT, false);
        g.drawString(font, Component.translatable("borderlink.dash.languages", String.join(", ", ci.languages()).toUpperCase(Locale.ROOT)), x + 6, ty + 24, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.dash.passports", ci.passports() < 0 ? "—" : String.valueOf(ci.passports())), x + 6, ty + 36, Palette.TEXT_DIM, false);
    }

    private void drawStatus(GuiGraphics g) {
        int y = height - BOTTOM + 6;
        String pend = model.dirty() ? Component.translatable("borderlink.dash.pending", model.pendingCount()).getString() : "";
        int x = MARGIN;
        if (!pend.isEmpty()) { g.drawString(font, pend, x, y, Palette.WARN, false); x += font.width(pend) + 12; }
        if (!model.statusKey().isEmpty()) {
            Component msg = Component.translatable(model.statusKey(), model.statusArgs().toArray());
            int max = width - MARGIN - 180 - x;
            g.drawString(font, font.plainSubstrByWidth(msg.getString(), Math.max(40, max)), x, y, model.statusOk() ? Palette.OK : Palette.BAD, false);
        }
    }
}
