package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.dashboard.Drag;
import io.github.alexpitcher.borderlink.core.dashboard.DraftMap;
import io.github.alexpitcher.borderlink.core.dashboard.Handle;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The map: draws countries' territory on an X/Z grid and turns the mouse into territory edits. All geometry lives in the
 * unit-tested {@link MapView}, {@link Drag} and {@link DashboardModel}; this class only draws them and forwards the mouse.
 *
 * <p>Left button: drag on empty ground to draw the selected country's zone; click a zone to select it, drag inside to move
 * it, drag its edges or corners to resize it. Right or middle button (or Space + left): pan. Wheel: zoom about the cursor.
 */
final class MapWidget {

    private static final int HIT_PX = 6;
    private static final int CLICK_SLOP_PX = 4;

    private final DashboardModel model;
    final MapView view = new MapView();
    private final Consumer<EquipmentInfo> onEquipmentClicked;

    private Drag drag;
    private String dragRegion;            // null while drawing a new zone
    private String dragCountry;
    private double pressX, pressY;
    private boolean moved;
    private Rect preview;
    private Optional<DraftMap.Problem> previewProblem = Optional.empty();
    private boolean panning;
    private double lastX, lastY;
    private boolean spaceHeld;

    private Handle hoverHandle = Handle.NONE;
    private String hoverRegion;
    private EquipmentInfo hoverEquipment;
    private boolean framed;

    MapWidget(DashboardModel model, Consumer<EquipmentInfo> onEquipmentClicked) {
        this.model = model;
        this.onEquipmentClicked = onEquipmentClicked;
        view.setScale(1.0);
    }

    void setBounds(int x, int y, int w, int h) {
        boolean first = !framed;
        view.setViewport(x, y, w, h);
        if (first) {
            framed = true;
            frameInitial();
        }
    }

    /** First view: the admin's own territory if any is on this dimension, else their own position. */
    private void frameInitial() {
        Rect all = null;
        for (DraftMap.Item i : model.visibleItems()) all = all == null ? i.rect() : union(all, i.rect());
        if (all != null) view.fit(all, 40);
        else {
            view.centreOn(model.snapshot().playerX(), model.snapshot().playerZ());
            view.setScale(2.0);
        }
        clampStartScale();
    }

    private void clampStartScale() {
        if (view.scale() > 4.0) view.setScale(4.0);
    }

    void fitCountry(String countryId) {
        Rect all = null;
        for (DraftMap.Item i : model.visibleItems()) if (i.countryId().equals(countryId)) all = all == null ? i.rect() : union(all, i.rect());
        if (all != null) { view.fit(all, 40); clampStartScale(); }
    }

    void centreOn(double x, double z) { view.centreOn(x, z); }

    void centreOnPlayer() {
        view.centreOn(model.snapshot().playerX(), model.snapshot().playerZ());
    }

    void setSpaceHeld(boolean v) { spaceHeld = v; }

    private static Rect union(Rect a, Rect b) {
        return new Rect(Math.min(a.minX(), b.minX()), Math.min(a.minZ(), b.minZ()), Math.max(a.maxX(), b.maxX()), Math.max(a.maxZ(), b.maxZ()));
    }

    boolean dragging() { return drag != null; }

    // ------------------------------------------------------------------ mouse

    boolean mouseClicked(double mx, double my, int button) {
        if (!view.inViewport(mx, my)) return false;
        lastX = mx; lastY = my; pressX = mx; pressY = my; moved = false;
        if (button == 1 || button == 2 || (button == 0 && spaceHeld)) {
            panning = true;
            return true;
        }
        if (button != 0) return false;

        EquipmentInfo eq = equipmentAt(mx, my);
        if (eq != null) {
            onEquipmentClicked.accept(eq);
            return true;
        }
        int bx = view.blockX(mx), bz = view.blockZ(my);
        // 1. grips of the selected zone (so an edge shared with a neighbour still resizes the selected one)
        Optional<DraftMap.Item> selected = model.selectedRegionId().flatMap(model.draft()::item).filter(i -> i.dimension().equals(model.dimension()));
        if (selected.isPresent()) {
            Handle h = Drag.hit(view, selected.get().rect(), mx, my, HIT_PX);
            if (h.resizes()) { beginDrag(Drag.resize(selected.get().rect(), h), selected.get()); return true; }
            if (h == Handle.BODY) { beginDrag(Drag.move(selected.get().rect(), bx, bz), selected.get()); return true; }
        }
        // 2. any zone under the cursor: select it and let the user move it straight away
        DraftMap.Item hit = topRegionAt(bx, bz);
        if (hit != null) {
            model.selectRegion(hit.id());
            beginDrag(Drag.move(hit.rect(), bx, bz), hit);
            return true;
        }
        // 3. empty ground: draw for the selected country
        model.selectRegion(null);
        if (model.selectedCountryId().isEmpty()) {
            model.status(false, "borderlink.dash.hint.no_country");
            return true;
        }
        dragRegion = null;
        dragCountry = model.selectedCountryId().get();
        drag = Drag.draw(bx, bz);
        updatePreview(mx, my);
        return true;
    }

    private void beginDrag(Drag d, DraftMap.Item item) {
        drag = d;
        dragRegion = item.id();
        dragCountry = item.countryId();
        preview = item.rect();
        previewProblem = Optional.empty();
    }

    boolean mouseDragged(double mx, double my) {
        if (panning) {
            view.panPixels(mx - lastX, my - lastY);
            lastX = mx; lastY = my;
            return true;
        }
        if (drag == null) return false;
        if (Math.abs(mx - pressX) > CLICK_SLOP_PX || Math.abs(my - pressY) > CLICK_SLOP_PX) moved = true;
        updatePreview(mx, my);
        return true;
    }

    private void updatePreview(double mx, double my) {
        preview = drag.rectAt(view.blockX(mx), view.blockZ(my));
        previewProblem = model.check(dragRegion, preview, dragCountry);
    }

    boolean mouseReleased(double mx, double my) {
        if (panning) { panning = false; return true; }
        if (drag == null) return false;
        Drag d = drag;
        drag = null;
        if (moved) {
            updatePreviewFrom(d, mx, my);
            if (previewProblem.isEmpty()) {
                if (dragRegion == null) model.addRegion(preview);
                else model.reshapeRegion(dragRegion, preview);
                model.status(true, "borderlink.dash.hint.unsaved");
            } else {
                var p = previewProblem.get();
                model.status(false, "borderlink.dash.err." + p.rejection().name().toLowerCase(Locale.ROOT), p.detail());
            }
        }
        preview = null;
        previewProblem = Optional.empty();
        dragRegion = null;
        return true;
    }

    private void updatePreviewFrom(Drag d, double mx, double my) {
        preview = d.rectAt(view.blockX(mx), view.blockZ(my));
        previewProblem = model.check(dragRegion, preview, dragCountry);
    }

    boolean mouseScrolled(double mx, double my, double delta) {
        if (!view.inViewport(mx, my) || delta == 0) return false;
        view.zoomAt(mx, my, Math.pow(1.25, delta));
        return true;
    }

    void zoom(double factor) {
        view.zoomAt(view.viewX() + view.viewWidth() / 2.0, view.viewY() + view.viewHeight() / 2.0, factor);
    }

    void mouseMoved(double mx, double my) {
        hoverEquipment = null;
        hoverRegion = null;
        hoverHandle = Handle.NONE;
        if (!view.inViewport(mx, my)) return;
        hoverEquipment = equipmentAt(mx, my);
        if (hoverEquipment != null) return;
        Optional<DraftMap.Item> selected = model.selectedRegionId().flatMap(model.draft()::item).filter(i -> i.dimension().equals(model.dimension()));
        if (selected.isPresent()) hoverHandle = Drag.hit(view, selected.get().rect(), mx, my, HIT_PX);
        DraftMap.Item hit = topRegionAt(view.blockX(mx), view.blockZ(my));
        if (hit != null) hoverRegion = hit.id();
    }

    private DraftMap.Item topRegionAt(int bx, int bz) {
        DraftMap.Item found = null;
        for (DraftMap.Item i : model.visibleItems()) if (i.rect().contains(bx, bz)) found = i;     // later = drawn on top
        return found;
    }

    private EquipmentInfo equipmentAt(double mx, double my) {
        EquipmentInfo best = null;
        double bestD = 8 * 8;
        for (EquipmentInfo e : model.equipmentHere()) {
            double dx = view.toScreenX(e.x() + 0.5) - mx, dy = view.toScreenY(e.z() + 0.5) - my;
            double d = dx * dx + dy * dy;
            if (d <= bestD) { bestD = d; best = e; }
        }
        return best;
    }

    // ------------------------------------------------------------------ drawing

    void render(GuiGraphics g, int mx, int my) {
        Font font = Minecraft.getInstance().font;
        int x0 = view.viewX(), y0 = view.viewY(), x1 = x0 + view.viewWidth(), y1 = y0 + view.viewHeight();
        g.fill(x0, y0, x1, y1, Palette.MAP_BG);
        g.enableScissor(x0, y0, x1, y1);
        drawGrid(g, font);
        List<DraftMap.Item> items = model.visibleItems();
        String selId = model.selectedRegionId().orElse(null);
        for (DraftMap.Item i : items) if (!i.id().equals(selId)) drawRegion(g, font, i, false);
        for (DraftMap.Item i : items) if (i.id().equals(selId)) drawRegion(g, font, i, true);
        drawPlayer(g);
        for (EquipmentInfo e : model.equipmentHere()) drawEquipment(g, font, e);
        if (drag != null && preview != null) drawPreview(g, font);
        if (items.isEmpty() && drag == null) drawEmptyHint(g, font);
        g.disableScissor();
        g.renderOutline(x0 - 1, y0 - 1, view.viewWidth() + 2, view.viewHeight() + 2, Palette.PANEL_EDGE);
        drawScaleAndCoords(g, font, mx, my);
        if (drag == null && hoverEquipment != null && view.inViewport(mx, my)) drawEquipmentTooltip(g, font, mx, my);
    }

    private void drawGrid(GuiGraphics g, Font font) {
        long step = view.gridStep(48);
        int x0 = view.viewX(), y0 = view.viewY(), x1 = x0 + view.viewWidth(), y1 = y0 + view.viewHeight();
        long minX = (long) Math.floor(view.toWorldX(x0) / step) * step, maxX = (long) Math.ceil(view.toWorldX(x1) / step) * step;
        long minZ = (long) Math.floor(view.toWorldZ(y0) / step) * step, maxZ = (long) Math.ceil(view.toWorldZ(y1) / step) * step;
        int guard = 0;
        for (long wx = minX; wx <= maxX && guard++ < 400; wx += step) {
            int sx = (int) Math.round(view.toScreenX(wx));
            g.fill(sx, y0, sx + 1, y1, wx == 0 ? Palette.GRID_MAJOR : Palette.GRID);
            g.drawString(font, Long.toString(wx), sx + 2, y0 + 2, Palette.TEXT_DIM, false);
        }
        guard = 0;
        for (long wz = minZ; wz <= maxZ && guard++ < 400; wz += step) {
            int sy = (int) Math.round(view.toScreenY(wz));
            g.fill(x0, sy, x1, sy + 1, wz == 0 ? Palette.GRID_MAJOR : Palette.GRID);
            g.drawString(font, Long.toString(wz), x0 + 2, sy + 2, Palette.TEXT_DIM, false);
        }
    }

    private int[] screenRect(Rect r) {
        int l = (int) Math.round(view.toScreenX(r.minX())), t = (int) Math.round(view.toScreenY(r.minZ()));
        int rr = (int) Math.round(view.toScreenX(r.maxX() + 1.0)), b = (int) Math.round(view.toScreenY(r.maxZ() + 1.0));
        return new int[]{l, t, Math.max(rr, l + 1), Math.max(b, t + 1)};
    }

    private void drawRegion(GuiGraphics g, Font font, DraftMap.Item i, boolean selected) {
        int[] s = screenRect(i.rect());
        int colour = model.country(i.countryId()).map(CountryInfo::colour).orElse(0x888888);
        g.fill(s[0], s[1], s[2], s[3], Palette.alpha(colour, selected ? 0x77 : 0x55));
        g.renderOutline(s[0], s[1], s[2] - s[0], s[3] - s[1], Palette.opaque(colour));
        if (i.changed()) g.renderOutline(s[0] + 1, s[1] + 1, Math.max(0, s[2] - s[0] - 2), Math.max(0, s[3] - s[1] - 2), 0x99FFFFFF);   // unsaved
        int w = s[2] - s[0];
        if (w > 28 && s[3] - s[1] > 12) {
            String label = model.country(i.countryId()).map(c -> w > 90 ? c.name() : c.code()).orElse("?");
            int tw = font.width(label);
            if (tw < w - 4) g.drawString(font, label, (s[0] + s[2] - tw) / 2, (s[1] + s[3] - 8) / 2, Palette.TEXT, true);
        }
        if (selected) {
            g.renderOutline(s[0] - 1, s[1] - 1, s[2] - s[0] + 2, s[3] - s[1] + 2, 0xFFFFFFFF);
            int[][] grips = {{s[0], s[1]}, {s[2], s[1]}, {s[0], s[3]}, {s[2], s[3]}, {(s[0] + s[2]) / 2, s[1]}, {(s[0] + s[2]) / 2, s[3]}, {s[0], (s[1] + s[3]) / 2}, {s[2], (s[1] + s[3]) / 2}};
            for (int[] p : grips) {
                g.fill(p[0] - 2, p[1] - 2, p[0] + 3, p[1] + 3, 0xFFFFFFFF);
                g.fill(p[0] - 1, p[1] - 1, p[0] + 2, p[1] + 2, Palette.opaque(colour));
            }
        }
    }

    private void drawPreview(GuiGraphics g, Font font) {
        int[] s = screenRect(preview);
        boolean ok = previewProblem.isEmpty();
        int edge = ok ? 0xFFFFFFFF : Palette.BAD;
        g.fill(s[0], s[1], s[2], s[3], ok ? 0x33FFFFFF : 0x44FF3030);
        g.renderOutline(s[0], s[1], s[2] - s[0], s[3] - s[1], edge);
        String label = DashboardModel.sizeLabel(preview);
        if (!ok) label += "  " + Component.translatable("borderlink.dash.err." + previewProblem.get().rejection().name().toLowerCase(Locale.ROOT), previewProblem.get().detail()).getString();
        int tw = font.width(label);
        int tx = Math.max(view.viewX() + 2, Math.min(s[0], view.viewX() + view.viewWidth() - tw - 6)), ty = s[1] - 12 < view.viewY() + 2 ? s[3] + 3 : s[1] - 12;
        g.fill(tx - 2, ty - 2, tx + tw + 2, ty + 10, 0xDD000000);
        g.drawString(font, label, tx, ty, ok ? Palette.TEXT : Palette.BAD, false);
    }

    private void drawPlayer(GuiGraphics g) {
        var snap = model.snapshot();
        if (!snap.dimension().equals(model.dimension())) return;
        int sx = (int) Math.round(view.toScreenX(snap.playerX() + 0.5)), sy = (int) Math.round(view.toScreenY(snap.playerZ() + 0.5));
        g.fill(sx - 4, sy, sx + 5, sy + 1, 0xFFFFFFFF);
        g.fill(sx, sy - 4, sx + 1, sy + 5, 0xFFFFFFFF);
    }

    static int statusColour(Status s) {
        switch (s) {
            case CROSSING: return Palette.OK;
            case HOME: return Palette.ACCENT;
            case NEEDS_DIRECTION: case INVALID_SETTING: return Palette.WARN;
            case UNKNOWN_TYPE: return 0xFFB04CD9;
            default: return 0xFF8A8F98;
        }
    }

    private void drawEquipment(GuiGraphics g, Font font, EquipmentInfo e) {
        int cx = (int) Math.round(view.toScreenX(e.x() + 0.5)), cy = (int) Math.round(view.toScreenY(e.z() + 0.5));
        int colour = statusColour(e.status());
        boolean gate = e.type().endsWith(":gate");
        int r = 5;
        if (gate) {
            for (int dy = -r; dy <= r; dy++) { int w = r - Math.abs(dy); g.fill(cx - w - 1, cy + dy, cx + w + 2, cy + dy + 1, 0xFF000000); }
            for (int dy = -r + 1; dy <= r - 1; dy++) { int w = r - 1 - Math.abs(dy); g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, colour); }
        } else {
            g.fill(cx - r + 1, cy - r + 1, cx + r, cy + r, 0xFF000000);
            g.fill(cx - r + 2, cy - r + 2, cx + r - 1, cy + r - 1, colour);
        }
        if (e.status() == Status.NEEDS_DIRECTION || e.status() == Status.INVALID_SETTING) g.drawString(font, "!", cx - 2, cy - 4, 0xFF000000, false);
    }

    private void drawEquipmentTooltip(GuiGraphics g, Font font, int mx, int my) {
        EquipmentInfo e = hoverEquipment;
        List<Component> lines = new ArrayList<>();
        lines.add(typeName(e.type()));
        lines.add(Component.literal(e.x() + ", " + e.y() + ", " + e.z()).withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(describe(e));
        if (e.status() == Status.NEEDS_DIRECTION || e.status() == Status.INVALID_SETTING || e.type().endsWith(":gate")) lines.add(Component.translatable("borderlink.dash.eq.click_to_set").withStyle(net.minecraft.ChatFormatting.YELLOW));
        g.renderComponentTooltip(font, lines, mx, my);
    }

    static Component typeName(String type) {
        String key = "borderlink.equipment.type." + type.replace(':', '.');
        return net.minecraft.client.resources.language.I18n.exists(key) ? Component.translatable(key) : Component.literal(type);
    }

    Component describe(EquipmentInfo e) {
        switch (e.status()) {
            case CROSSING:
                return Component.translatable("borderlink.dash.eq.crossing." + e.clearance().name().toLowerCase(Locale.ROOT),
                        name(e.origin()), name(e.destination()), name(e.authority()));
            case HOME: return Component.translatable("borderlink.dash.eq.home", name(e.location()));
            case NEEDS_DIRECTION: return Component.translatable("borderlink.dash.eq.needs_direction", name(e.location()));
            case INVALID_SETTING: return Component.translatable("borderlink.dash.eq.invalid_setting", name(e.location()));
            case UNKNOWN_TYPE: return Component.translatable("borderlink.dash.eq.unknown_type");
            default: return Component.translatable("borderlink.dash.eq.outside");
        }
    }

    private String name(String countryId) {
        return model.country(countryId).map(CountryInfo::name).orElse(countryId);
    }

    private void drawEmptyHint(GuiGraphics g, Font font) {
        String key = model.snapshot().countries().isEmpty() ? "borderlink.dash.hint.add_first" : "borderlink.dash.hint.draw";
        Component text = Component.translatable(key, model.selectedCountry().map(CountryInfo::name).orElse(""));
        int w = font.width(text);
        int cx = view.viewX() + view.viewWidth() / 2, cy = view.viewY() + view.viewHeight() / 2 + 20;
        g.fill(cx - w / 2 - 6, cy - 5, cx + w / 2 + 6, cy + 13, 0xAA000000);
        g.drawString(font, text, cx - w / 2, cy, Palette.TEXT, false);
    }

    private void drawScaleAndCoords(GuiGraphics g, Font font, int mx, int my) {
        int x0 = view.viewX(), y1 = view.viewY() + view.viewHeight();
        long bar = view.gridStep(60);
        int px = (int) Math.round(bar * view.scale());
        g.fill(x0 + 6, y1 - 8, x0 + 6 + px, y1 - 7, Palette.TEXT);
        g.fill(x0 + 6, y1 - 11, x0 + 7, y1 - 6, Palette.TEXT);
        g.fill(x0 + 6 + px, y1 - 11, x0 + 7 + px, y1 - 6, Palette.TEXT);
        g.drawString(font, bar + " m", x0 + 10 + px, y1 - 13, Palette.TEXT, true);
        if (view.inViewport(mx, my)) {
            String c = "X " + view.blockX(mx) + "   Z " + view.blockZ(my);
            g.drawString(font, c, x0 + view.viewWidth() - font.width(c) - 6, y1 - 12, Palette.TEXT, true);
        }
    }
}
