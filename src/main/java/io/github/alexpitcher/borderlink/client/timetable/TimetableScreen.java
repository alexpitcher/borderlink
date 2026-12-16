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
    private long selPl, selRt, selSched;
    private boolean hasSel;
    private int scroll;
    private int listTop, listBottom, listLeft, listRight;
    private Component message = Component.empty();
    private boolean messageOk = true;
    private int sinceRefresh, filterDelay = -1;
    private boolean closing, inDialogue;
    private String keptReason;

    TimetableScreen(Screen parent, TimetableView view) {
        super(Component.translatable("borderlink.timetable.title"));
        this.parent = parent;
        this.view = view;
    }

    @Override
    protected void init() {
        if (reason != null) keptReason = reason.getValue();   // the dialogue re-opens this screen: keep what was typed
        int w = width - MARGIN * 2;
        int fw = (w - 3 * 4) / 4;
        int y = 38;
        search = box(MARGIN, y, fw, "borderlink.timetable.search", search);
        station = box(MARGIN + (fw + 4), y, fw, "borderlink.timetable.station", station);
        route = box(MARGIN + (fw + 4) * 2, y, fw, "borderlink.timetable.route", route);
        platform = box(MARGIN + (fw + 4) * 3, y, fw, "borderlink.timetable.platform", platform);
        listLeft = MARGIN;
        listRight = width - MARGIN;
        listTop = y + 24 + HEAD_H;
        int changesH = Math.min(46, Math.max(24, height / 7));
        int buttonsY = height - 22, reasonY = buttonsY - 22;
        listBottom = reasonY - changesH - 26;
        reason = new EditBox(font, MARGIN, reasonY, w, 18, Component.translatable("borderlink.timetable.reason"));
        reason.setMaxLength(80);
        reason.setHint(Component.translatable("borderlink.timetable.reason"));
        if (keptReason != null) reason.setValue(keptReason);
        addRenderableWidget(reason);
        int bw = (w - 3 * 4) / 4;
        cancelBtn = addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.cancel"), b -> act("cancel")).bounds(MARGIN, buttonsY, bw, 18).build());
        reinstateBtn = addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.reinstate"), b -> act("reinstate")).bounds(MARGIN + (bw + 4), buttonsY, bw, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.timetable.refresh"), b -> requestView()).bounds(MARGIN + (bw + 4) * 2, buttonsY, bw, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose()).bounds(MARGIN + (bw + 4) * 3, buttonsY, bw, 18).build());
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

    /** The scheduled time MTR reports for a service wobbles by a millisecond between reads, so a row is "the selected one" by the server's own rule: same platform and route, within the key tolerance. */
    private TimetableView.Row selectedRow() {
        if (!hasSel) return null;
        for (var r : view.rows()) if (r.platformId() == selPl && r.routeId() == selRt && Math.abs(r.scheduled() - selSched) <= io.github.alexpitcher.borderlink.core.timetable.ServiceKey.TOLERANCE_MS) return r;
        return null;
    }

    private void select(TimetableView.Row r) { selPl = r.platformId(); selRt = r.routeId(); selSched = r.scheduled(); hasSel = true; updateButtons(); }

    /** For the dev showcase. */
    void select(long platformId, long routeId, long scheduled) { selPl = platformId; selRt = routeId; selSched = scheduled; hasSel = true; updateButtons(); }

    private static String first(String multi) { int i = multi.indexOf('|'); return i < 0 ? multi : multi.substring(0, i); }   // MTR names carry every language, "A|B"

    private void act(String op) {
        var r = selectedRow();
        if (r == null) return;
        CompoundTag t = filterArgs();
        t.putLong("pl", r.platformId());
        t.putLong("rt", r.routeId());
        t.putLong("sched", r.scheduled());
        if (op.equals("cancel")) t.putString("reason", reason.getValue());
        if (op.equals("cancel")) {   // a dialogue first: this changes what passengers are told
            String what = (r.route().isEmpty() ? "" : first(r.route()) + " ") + "→ " + first(r.destination()) + "  " + time(r.scheduled()) + (r.platform().isEmpty() ? "" : "  (" + r.platform() + ")");
            String why = reason.getValue();
            inDialogue = true;   // replacing this screen with the dialogue must not end the server session
            it.unimi.dsi.fastutil.booleans.BooleanConsumer answer = yes -> {
                inDialogue = false;
                minecraft.setScreen(this);
                if (yes) { sinceRefresh = 0; TimetableClient.send("cancel", t); }
            };
            minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(answer::accept, Component.translatable("borderlink.timetable.confirm.title"),
                    Component.translatable("borderlink.timetable.confirm.body", what, why.isEmpty() ? "—" : why),
                    Component.translatable("borderlink.timetable.confirm.yes"), Component.translatable("borderlink.timetable.confirm.no")) {
                @Override public void onClose() { answer.accept(false); }   // Esc means Keep, and returns here
            });
            return;
        }
        sinceRefresh = 0;
        TimetableClient.send(op, t);
    }

    void onView(TimetableView v) {
        view = v;
        var r = selectedRow();
        if (r != null) selSched = r.scheduled();   // follow the wobble so a long-open screen keeps its selection
        updateButtons();
    }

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
        g.drawString(font, title, MARGIN, 5, Palette.TEXT, false);
        var warn = font.split(Component.translatable("borderlink.timetable.info_only"), width - MARGIN * 2);
        for (int i = 0; i < Math.min(2, warn.size()); i++) g.drawString(font, warn.get(i), MARGIN, 16 + i * 10, Palette.WARN, false);
        if (!view.mtr()) g.drawCenteredString(font, Component.translatable("borderlink.timetable.no_mtr"), width / 2, (listTop + listBottom) / 2, Palette.TEXT_DIM);

        int tw = Math.max(font.width("00:00:00"), font.width(Component.translatable("borderlink.timetable.col.expected"))) + 6, rest = listRight - listLeft - 8 - tw * 2;
        int cTime = listLeft + 4, cExp = cTime + tw, cRoute = cExp + tw, cDest = cRoute + rest * 15 / 100, cStation = cDest + rest * 25 / 100, cPlat = cStation + rest * 20 / 100, cStatus = cPlat + Math.max(font.width("Pl."), rest * 7 / 100);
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
            if (selectedRow() == r) g.fill(listLeft, y, listRight, y + ROW_H, Palette.ROW_SELECTED);
            else if (hover) g.fill(listLeft, y, listRight, y + ROW_H, Palette.ROW_HOVER);
            int col = r.cancelled() || r.orphan() ? Palette.BAD : Palette.TEXT;
            g.fill(listLeft, y + 1, listLeft + 2, y + ROW_H - 1, Palette.opaque(r.colour()));
            g.drawString(font, time(r.scheduled()), cTime, y + 1, col, false);
            g.drawString(font, r.live() ? time(r.expected()) : "—", cExp, y + 1, r.deviation() > 60_000 ? Palette.WARN : col, false);
            g.drawString(font, font.plainSubstrByWidth(first(r.route()), cDest - cRoute - 4), cRoute, y + 1, col, false);
            g.drawString(font, font.plainSubstrByWidth(first(r.destination()), cStation - cDest - 4), cDest, y + 1, col, false);
            g.drawString(font, font.plainSubstrByWidth(first(r.station()), cPlat - cStation - 4), cStation, y + 1, Palette.TEXT_DIM, false);
            g.drawString(font, font.plainSubstrByWidth(r.platform(), cStatus - cPlat - 2), cPlat, y + 1, Palette.TEXT_DIM, false);
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("borderlink.timetable.status." + r.status().toLowerCase()).getString(), listRight - cStatus - 2), cStatus, y + 1, col, false);
        }
        g.disableScissor();
        if (view.rows().isEmpty() && view.mtr()) g.drawCenteredString(font, Component.translatable("borderlink.timetable.none"), width / 2, listTop + 8, Palette.TEXT_DIM);


        var sel = selectedRow();
        Component hint = sel == null ? Component.translatable("borderlink.timetable.hold", Long.toString(view.holdMinutes()))
                : sel.cancelled() || sel.orphan() ? Component.translatable("borderlink.timetable.selected_cancelled", sel.cancelledBy(), sel.reason().isEmpty() ? "—" : sel.reason())
                : sel.manage() ? Component.translatable("borderlink.timetable.hold", Long.toString(view.holdMinutes())) : Component.translatable("borderlink.timetable.not_yours");
        g.drawString(font, hint, listLeft, listBottom + 12, Palette.TEXT_DIM, false);
        if (!message.getString().isEmpty()) g.drawString(font, font.plainSubstrByWidth(message.getString(), listRight - listLeft), listLeft, listBottom + 2, messageOk ? Palette.OK : Palette.BAD, false);
        else if (view.truncated()) g.drawString(font, Component.translatable("borderlink.timetable.truncated"), listLeft, listBottom + 2, Palette.WARN, false);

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
            if (i >= 0 && i < view.rows().size()) { select(view.rows().get(i)); return true; }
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
        if (inDialogue) return;
        if (!closing) { closing = true; TimetableClient.send("close", new CompoundTag()); }
        TimetableClient.finished(this);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
