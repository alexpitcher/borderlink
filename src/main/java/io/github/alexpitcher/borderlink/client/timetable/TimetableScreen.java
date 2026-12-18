package io.github.alexpitcher.borderlink.client.timetable;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/**
 * Railway Services: the timetable around the dashboard block, with scheduled and expected times side by side, search and station / route /
 * platform filters, and cancel / reinstate for the passenger information of one service at a time. Part of the country dashboard.
 *
 * <p>Cancelling here changes what passenger information displays show. It does not stop, hold or alter the MTR train, and the screen says so.
 * Nothing here decides anything: the list is what the server last sent, and a cancel or reinstate names the service and the server finds it again
 * in a fresh read of the timetable before it changes anything.
 */
final class TimetableScreen extends Screen {

    private static final int MARGIN = 8, ROW_H = 11, HEAD_H = 12;
    private static final int REFRESH_TICKS = 100;

    private final Screen parent;
    private TimetableView view;
    private EditBox search, station, route, platform, reason;
    private Button cancelBtn, reinstateBtn;
    private String selected = "";
    private int scroll;
    private int listTop, listBottom, listLeft, listRight;
    private Component message = Component.empty();
    private boolean messageOk = true;
    private int sinceRefresh, filterDelay = -1;
    private boolean closing;

    TimetableScreen(Screen parent, TimetableView view) {
        super(Component.translatable("borderlink.timetable.title"));
        this.parent = parent;
        this.view = view;
    }

    @Override
    protected void init() {
        int w = width - MARGIN * 2;
        int fw = (w - 3 * 4) / 4;
        int y = 22;
        search = box(MARGIN, y, fw, "borderlink.timetable.search", search);
        station = box(MARGIN + (fw + 4), y, fw, "borderlink.timetable.station", station);
        route = box(MARGIN + (fw + 4) * 2, y, fw, "borderlink.timetable.route", route);
        platform = box(MARGIN + (fw + 4) * 3, y, fw, "borderlink.timetable.platform", platform);
        listLeft = MARGIN;
        listRight = width - MARGIN;
        listTop = y + 24 + HEAD_H;
        int changesH = Math.min(52, Math.max(30, height / 6));
        int barY = height - 26;
        listBottom = barY - changesH - 6;
        reason = new EditBox(font, MARGIN, barY, Math.max(80, w / 3), 18, Component.translatable("borderlink.timetable.reason"));
        reason.setMaxLength(80);
        reason.setHint(Component.translatable("borderlink.timetable.reason"));
        addRenderableWidget(reason);
        int bx = MARGIN + reason.getWidth() + 4;
        cancelBtn = addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.cancel"), b -> act("cancel")).bounds(bx, barY, 118, 18).build());
        reinstateBtn = addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.reinstate"), b -> act("reinstate")).bounds(bx + 122, barY, 80, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.refresh"), b -> requestView()).bounds(width - MARGIN - 130, barY, 62, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose()).bounds(width - MARGIN - 64, barY, 64, 18).build());
        updateButtons();
    }

    private EditBox box(int x, int y, int w, String key, EditBox old) {
        EditBox b = new EditBox(font, x, y, w, 18, Component.translatable(key));
        b.setMaxLength(40);
        b.setHint(Component.translatable(key));
        if (old != null) b.setValue(old.getValue());
        b.setResponder(s -> filterDelay = 8);
        addRenderableWidget(b);
        return b;
    }

    private CompoundTag filterArgs() {
        CompoundTag t = new CompoundTag();
        t.putString("text", search.getValue());
        t.putString("station", station.getValue());
        t.putString("route", route.getValue());
        t.putString("platform", platform.getValue());
        return t;
    }

    private void requestView() { sinceRefresh = 0; TimetableClient.send("view", filterArgs()); }

    private TimetableView.Row selectedRow() {
        for (var r : view.rows()) if (r.key().equals(selected)) return r;
        return null;
    }

    private void act(String op) {
        var r = selectedRow();
        if (r == null) return;
        CompoundTag t = filterArgs();
        t.putLong("pl", r.platformId());
        t.putLong("rt", r.routeId());
        t.putLong("sched", r.scheduled());
        if (op.equals("cancel")) t.putString("reason", reason.getValue());
        sinceRefresh = 0;
        TimetableClient.send(op, t);
    }

    void onView(TimetableView v) { view = v; updateButtons(); }

    void say(Component text, boolean ok) { message = text; messageOk = ok; }

    private void updateButtons() {
        if (cancelBtn == null) return;
        var r = selectedRow();
        cancelBtn.active = r != null && r.manage() && !r.cancelled() && !r.orphan();
        reinstateBtn.active = r != null && r.manage() && (r.cancelled() || r.orphan());
    }

    @Override
    public void tick() {
        if (filterDelay >= 0 && --filterDelay < 0) requestView();
        else if (++sinceRefresh >= REFRESH_TICKS) requestView();
    }

    private String time(long sourceMs) {
        var t = Instant.ofEpochMilli(sourceMs + view.shift()).atZone(ZoneId.systemDefault()).toLocalTime();
        return String.format("%02d:%02d:%02d", t.getHour(), t.getMinute(), t.getSecond());
    }

    private String clock(long wallMs) {
        var t = Instant.ofEpochMilli(wallMs).atZone(ZoneId.systemDefault()).toLocalTime();
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.drawString(font, title, MARGIN, 8, Palette.TEXT, false);
        Component banner = Component.translatable("borderlink.timetable.info_only");
        g.drawString(font, banner, width - MARGIN - font.width(banner), 8, Palette.WARN, false);
        if (!view.mtr()) g.drawCenteredString(font, Component.translatable("borderlink.timetable.no_mtr"), width / 2, (listTop + listBottom) / 2, Palette.TEXT_DIM);

        int cTime = listLeft + 4, cExp = cTime + 58, cRoute = cExp + 58, cDest = cRoute + 62, cStation = cDest + (listRight - listLeft) / 4, cPlat = cStation + (listRight - listLeft) / 5, cStatus = cPlat + 36;
        int hy = listTop - HEAD_H;
        g.fill(listLeft, hy, listRight, listTop, Palette.PANEL_EDGE);
        g.drawString(font, Component.translatable("borderlink.timetable.col.scheduled"), cTime, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.expected"), cExp, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.route"), cRoute, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.to"), cDest, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.station"), cStation, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.platform"), cPlat, hy + 2, Palette.TEXT_DIM, false);
        g.drawString(font, Component.translatable("borderlink.timetable.col.status"), cStatus, hy + 2, Palette.TEXT_DIM, false);
        g.fill(listLeft, listTop, listRight, listBottom, Palette.PANEL);

        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, view.rows().size() - visible)));
        g.enableScissor(listLeft, listTop, listRight, listBottom);
        for (int i = 0; i < visible && scroll + i < view.rows().size(); i++) {
            var r = view.rows().get(scroll + i);
            int y = listTop + i * ROW_H;
            boolean hover = mx >= listLeft && mx < listRight && my >= y && my < y + ROW_H;
            if (r.key().equals(selected)) g.fill(listLeft, y, listRight, y + ROW_H, Palette.ROW_SELECTED);
            else if (hover) g.fill(listLeft, y, listRight, y + ROW_H, Palette.ROW_HOVER);
            int col = r.cancelled() || r.orphan() ? Palette.BAD : Palette.TEXT;
            g.fill(listLeft, y + 1, listLeft + 2, y + ROW_H - 1, Palette.opaque(r.colour()));
            g.drawString(font, time(r.scheduled()), cTime, y + 1, col, false);
            g.drawString(font, r.live() ? time(r.expected()) : "—", cExp, y + 1, r.deviation() > 60_000 ? Palette.WARN : col, false);
            g.drawString(font, font.plainSubstrByWidth(r.route(), 58), cRoute, y + 1, col, false);
            g.drawString(font, font.plainSubstrByWidth(r.destination(), cStation - cDest - 4), cDest, y + 1, col, false);
            g.drawString(font, font.plainSubstrByWidth(r.station(), cPlat - cStation - 4), cStation, y + 1, Palette.TEXT_DIM, false);
            g.drawString(font, font.plainSubstrByWidth(r.platform(), 32), cPlat, y + 1, Palette.TEXT_DIM, false);
            g.drawString(font, Component.translatable("borderlink.timetable.status." + r.status().toLowerCase()), cStatus, y + 1, col, false);
        }
        g.disableScissor();
        if (view.rows().isEmpty() && view.mtr()) g.drawCenteredString(font, Component.translatable("borderlink.timetable.none"), width / 2, listTop + 8, Palette.TEXT_DIM);
        if (view.truncated()) g.drawString(font, Component.translatable("borderlink.timetable.truncated"), listLeft + 4, listBottom + 1, Palette.WARN, false);

        var sel = selectedRow();
        Component hint = sel == null ? Component.translatable("borderlink.timetable.hold", Long.toString(view.holdMinutes()))
                : sel.cancelled() || sel.orphan() ? Component.translatable("borderlink.timetable.selected_cancelled", sel.cancelledBy(), sel.reason().isEmpty() ? "—" : sel.reason())
                : sel.manage() ? Component.translatable("borderlink.timetable.hold", Long.toString(view.holdMinutes())) : Component.translatable("borderlink.timetable.not_yours");
        g.drawString(font, hint, listLeft, listBottom + 12, Palette.TEXT_DIM, false);
        if (!message.getString().isEmpty()) g.drawString(font, message, listRight - font.width(message), listBottom + 12, messageOk ? Palette.OK : Palette.BAD, false);

        int cy = listBottom + 24;
        g.drawString(font, Component.translatable("borderlink.timetable.recent"), listLeft, cy, Palette.TEXT, false);
        List<TimetableView.Change> ch = view.changes();
        int lines = Math.max(0, (height - 30 - cy - 10) / 10);
        for (int i = 0; i < Math.min(lines, ch.size()); i++) {
            var c = ch.get(i);
            g.drawString(font, font.plainSubstrByWidth(clock(c.at()) + "  " + c.by() + ": " + c.what(), listRight - listLeft), listLeft, cy + 10 + i * 10, Palette.TEXT_DIM, false);
        }
        super.render(g, mx, my, partial);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && mx >= listLeft && mx < listRight && my >= listTop && my < listBottom) {
            int i = scroll + (int) ((my - listTop) / ROW_H);
            if (i >= 0 && i < view.rows().size()) { selected = view.rows().get(i).key(); updateButtons(); return true; }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll -= (int) Math.signum(delta) * 3;
        return true;
    }

    @Override
    public void onClose() {
        if (!closing) { closing = true; TimetableClient.send("close", new CompoundTag()); }
        TimetableClient.finished(this);
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        if (!closing) { closing = true; TimetableClient.send("close", new CompoundTag()); }
        TimetableClient.finished(this);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
