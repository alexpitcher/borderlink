package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Border Management System. A tab column on the left, the active tab on the right, a status line at the bottom. Nothing here
 * decides or stores anything: every list is one page the server sent (the table's height decides the page size), every action is a
 * request the server re-checks, and what the viewer may see was already decided there.
 */
public final class BmsScreen extends Screen {

    public enum Tab { OVERVIEW, ENTRIES, DEPARTURES, REFUSALS, INTERRUPTED, VISITORS, PEOPLE, PASSPORTS, TRAVEL, CHECKPOINTS, AUDIT, SETTINGS }

    private static final int MARGIN = 6, TAB_W = 92, MAX_TAB_H = 16, MIN_TAB_H = 10, TOP = 24, BOTTOM = 18;

    /** The height of one tab so that every tab fits the window (a short window squeezes the tabs instead of hiding the last ones). */
    static int tabHeight(int windowHeight, int tabs) {
        int room = windowHeight - TOP - BOTTOM - 4;
        return Math.max(MIN_TAB_H, Math.min(MAX_TAB_H, room / tabs - 2));
    }

    private int tabH() { return tabHeight(height, Tab.values().length); }

    private final Map<Tab, Pane> panes = new EnumMap<>(Tab.class);
    private Tab active = Tab.OVERVIEW;
    private BmsResponse.Overview overview;
    private long overviewReceivedAt;
    private Component status = Component.empty();
    private int statusColour = Palette.TEXT_DIM;
    private long statusUntil;
    private boolean closing, started;

    public BmsScreen() {
        super(Component.translatable("borderlink.bms.title"));
        panes.put(Tab.OVERVIEW, new OverviewPane(this));
        panes.put(Tab.ENTRIES, new RegisterPane(this, RegisterPane.Kind.ENTRIES));
        panes.put(Tab.DEPARTURES, new RegisterPane(this, RegisterPane.Kind.DEPARTURES));
        panes.put(Tab.REFUSALS, new RegisterPane(this, RegisterPane.Kind.REFUSALS));
        panes.put(Tab.INTERRUPTED, new RegisterPane(this, RegisterPane.Kind.INTERRUPTED));
        panes.put(Tab.VISITORS, new RegisterPane(this, RegisterPane.Kind.VISITORS));
        panes.put(Tab.PEOPLE, new PeoplePane(this));
        panes.put(Tab.PASSPORTS, new PassportsPane(this));
        panes.put(Tab.TRAVEL, new TravelPane(this));
        panes.put(Tab.CHECKPOINTS, new GatesPane(this));
        panes.put(Tab.AUDIT, new AuditPane(this));
        panes.put(Tab.SETTINGS, new SettingsPane(this));
    }

    // ------------------------------------------------------------------ services for the panes

    void rebuild() { rebuildWidgets(); }

    <T extends AbstractWidget> T add(T widget) { return addRenderableWidget(widget); }

    net.minecraft.client.gui.Font font() { return font; }

    private boolean suspended;

    void request(BmsRequest r) { BmsClient.send(r); }

    BmsResponse.Overview overview() { return overview; }

    /** Display names of the countries the viewer may see (empty until the overview has arrived). */
    Map<String, String> countries() { return overview == null ? Map.of() : overview.countries(); }

    boolean canAdminister(String countryId) { return overview != null && (overview.viewer().global() || overview.viewer().countries().contains(countryId)); }

    /** The server's clock, advanced by the time since it was read. */
    long nowMillis() { return overview == null ? System.currentTimeMillis() : overview.nowMillis() + (System.currentTimeMillis() - overviewReceivedAt); }

    void say(Component text, boolean ok) {
        status = text;
        statusColour = ok ? Palette.OK : Palette.BAD;
        statusUntil = System.currentTimeMillis() + 6000;
    }

    void confirm(Component title, Component message, Runnable yes) {
        suspended = true;   // the session must survive the dialog: removed() is called when another screen takes over
        minecraft.setScreen(new ConfirmScreen(accepted -> {
            suspended = false;
            minecraft.setScreen(this);
            if (accepted) yes.run();
        }, title, message));
    }

    void openProfile(UUID player) {
        show(Tab.PEOPLE);
        ((PeoplePane) panes.get(Tab.PEOPLE)).select(player);
    }

    public Tab activeTab() { return active; }

    public void show(Tab tab) {
        active = tab;
        rebuildWidgets();
        panes.get(tab).onOpen();
    }

    /** For the dev showcase: click the i-th visible table row of the active tab through the real click handler. */
    public boolean clickRow(int i) {
        Pane p = panes.get(active);
        Table<?> t = p.table();
        return t != null && p.mouseClicked(t.x + 8, t.y + Table.HEAD_H + Table.ROW_H * i + 2, 0);
    }

    /** For the dev showcase: how many rows the active tab currently shows. */
    public int visibleRows() {
        Table<?> t = panes.get(active).table();
        return t == null ? 0 : t.rows.size();
    }

    /** For the dev showcase and tests: the pane behind a tab. */
    Pane pane(Tab t) { return panes.get(t); }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        int cx = MARGIN + TAB_W + MARGIN;
        panes.get(active).init(cx, TOP, width - cx - MARGIN, height - TOP - BOTTOM - 4);
        if (!started) {   // first open: learn who is looking and which countries may be named, then fill the first tab
            started = true;
            if (active != Tab.OVERVIEW) request(new BmsRequest.Overview());
            panes.get(active).onOpen();
        }
    }

    public void onResponse(BmsResponse r) {
        if (r instanceof BmsResponse.Overview o) {
            overview = o;
            overviewReceivedAt = System.currentTimeMillis();
        }
        if (r instanceof BmsResponse.Ack a) {
            say(Component.translatable(a.key(), a.args().toArray()), a.ok());
        }
        for (Pane p : panes.values()) if (p.onResponse(r)) return;
    }

    public void onServerClosed(BmsResponse reason) {
        closing = true;
        if (reason instanceof BmsResponse.Ack a) say(Component.translatable(a.key(), a.args().toArray()), false);
        minecraft.setScreen(null);
        if (reason instanceof BmsResponse.Ack a && minecraft.player != null) minecraft.player.displayClientMessage(Component.translatable(a.key(), a.args().toArray()), true);
    }

    @Override
    public void tick() {
        super.tick();
        panes.get(active).tick();
    }

    @Override
    public void onClose() {
        if (!closing) {
            closing = true;
            BmsClient.send(new BmsRequest.Close());
        }
        BmsClient.finished(this);
        super.onClose();
    }

    @Override
    public void removed() {
        if (suspended) return;
        if (!closing) { closing = true; BmsClient.send(new BmsRequest.Close()); }
        BmsClient.finished(this);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ input and drawing

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int ty = TOP, th = tabH();
        for (Tab t : Tab.values()) {
            if (mx >= MARGIN && mx < MARGIN + TAB_W && my >= ty && my < ty + th) {
                if (t != active) show(t);
                return true;
            }
            ty += th + 2;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        return panes.get(active).mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(0, 0, width, height, 0xC0101419);
        g.drawString(font, title, MARGIN, 8, Palette.TEXT, false);
        Component who = overview == null ? Component.translatable("borderlink.bms.loading")
                : overview.viewer().global() ? Component.translatable("borderlink.bms.viewer.global")
                : Component.translatable("borderlink.bms.viewer.country", String.join(", ", overview.viewer().countries().stream().map(id -> overview.countries().getOrDefault(id, id)).sorted().toList()));
        g.drawString(font, Fmt.clip(font, who, width - font.width(title) - 3 * MARGIN), width - MARGIN - Math.min(font.width(who), width - font.width(title) - 3 * MARGIN), 8, Palette.TEXT_DIM, false);

        int ty = TOP, th = tabH();
        for (Tab t : Tab.values()) {
            boolean on = t == active, hover = mx >= MARGIN && mx < MARGIN + TAB_W && my >= ty && my < ty + th;
            g.fill(MARGIN, ty, MARGIN + TAB_W, ty + th, on ? Palette.ROW_SELECTED : hover ? Palette.ROW_HOVER : 0x22000000);
            if (on) g.fill(MARGIN, ty, MARGIN + 2, ty + th, Palette.ACCENT);
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.bms.tab." + t.name().toLowerCase(java.util.Locale.ROOT)), TAB_W - 10), MARGIN + 6, ty + (th - 8) / 2 + 0, on ? Palette.TEXT : Palette.TEXT_DIM, false);
            ty += th + 2;
        }
        g.fill(MARGIN + TAB_W + 2, TOP, MARGIN + TAB_W + 3, height - BOTTOM - 4, Palette.PANEL_EDGE);

        panes.get(active).render(g, mx, my);
        super.render(g, mx, my, pt);

        Component line = System.currentTimeMillis() < statusUntil ? status : Component.translatable("borderlink.bms.footer");
        g.drawString(font, Fmt.clip(font, line, width - 2 * MARGIN), MARGIN, height - BOTTOM + 4, System.currentTimeMillis() < statusUntil ? statusColour : Palette.TEXT_DIM, false);
    }
}
