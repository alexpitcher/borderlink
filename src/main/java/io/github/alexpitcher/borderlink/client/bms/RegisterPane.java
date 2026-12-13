package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The entry, departure, refusal and interrupted registers and the visitor register: one pane, five filters of the same server query.
 * Filters (player, passport, checkpoint, country, period) are sent to the server, which returns exactly one page.
 */
final class RegisterPane extends Pane {

    enum Kind {
        ENTRIES(Set.of(Outcome.CLEARED), Clearance.ENTRY), DEPARTURES(Set.of(Outcome.CLEARED), Clearance.DEPARTURE),
        REFUSALS(Set.of(Outcome.REFUSED), null), INTERRUPTED(Set.of(Outcome.INTERRUPTED, Outcome.ABANDONED), null), VISITORS(Set.of(), null);
        final Set<Outcome> outcomes;
        final Clearance clearance;
        Kind(Set<Outcome> o, Clearance c) { outcomes = o; clearance = c; }
    }

    private static final long DAY = 86_400_000L;
    private static final int[] PERIOD_DAYS = {0, 1, 7, 30};

    private final Kind kind;
    private final Table<BorderEvent> table = new Table<>();
    private Map<String, String> names = Map.of();
    private int total, offset;
    private EditBox player, passport, checkpoint;
    private Button country, period, prev, next, export, clear, profile;
    private String playerText = "", passportText = "", checkpointText = "", countryFilter = "";
    private int periodIdx;
    private long dirtyAt = -1;
    private StringBuilder exportBuf;
    private int detailW;

    RegisterPane(BmsScreen s, Kind kind) {
        super(s);
        this.kind = kind;
        table.emptyKey = kind == Kind.VISITORS ? "borderlink.bms.empty.visitors" : "borderlink.bms.empty";
        table.leadWidth = 11;
        table.lead = (g, e, x, y, size) -> Skins.face(g, e.playerId(), e.playerName(), x, y - 1, size);
        table.cols.add(new Table.Col<>("borderlink.bms.col.player", 1.7f, e -> Component.literal(Fmt.orDash(e.playerName())), e -> Palette.TEXT));
        table.cols.add(new Table.Col<>("borderlink.bms.col.time", 1.95f, e -> Component.literal(Fmt.compactTime(e.epochMillisUtc())), e -> Palette.TEXT_DIM));
        if (kind == Kind.VISITORS) {
            table.cols.add(new Table.Col<>("borderlink.bms.col.status", 2.4f, RegisterPane::visitorStatus, e -> Fmt.colour(e.outcome())));
        } else {
            table.cols.add(new Table.Col<>("borderlink.bms.col.outcome", 1.5f, e -> Fmt.outcome(e.outcome()), e -> Fmt.colour(e.outcome())));
            table.cols.add(new Table.Col<>("borderlink.bms.col.checkpoint", 1.8f, e -> Component.literal(Fmt.orDash(e.checkpointName())), e -> Palette.TEXT));
            if (kind == Kind.REFUSALS || kind == Kind.INTERRUPTED) table.cols.add(new Table.Col<>("borderlink.bms.col.reason", 2.2f, Fmt::reason, e -> Palette.TEXT_DIM));
            else table.cols.add(new Table.Col<>("borderlink.bms.col.passport", 1.2f, e -> Component.literal(Fmt.orDash(e.passportSerial())), e -> Palette.TEXT_DIM));
        }
    }

    /** What the authority last did about a person: the visitor register's "status" (never a live location). */
    private static Component visitorStatus(BorderEvent e) {
        String key = "borderlink.bms.visitor." + e.outcome().name().toLowerCase(java.util.Locale.ROOT) + "." + e.clearance().name().toLowerCase(java.util.Locale.ROOT);
        return Component.translatable(key, Fmt.orDash(e.checkpointName()));
    }

    // ------------------------------------------------------------------ layout

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        detailW = w >= 430 ? Math.min(190, w * 30 / 100) : 0;
        int tw = w - detailW - (detailW > 0 ? 6 : 0);
        int fy = y;
        int fw = Math.max(56, (tw - 3 * 4) / 4);
        player = box(x, fy, fw, "borderlink.bms.filter.player", playerText, t -> { playerText = t; dirty(); });
        passport = box(x + (fw + 4), fy, fw, "borderlink.bms.filter.passport", passportText, t -> { passportText = t; dirty(); });
        checkpoint = box(x + 2 * (fw + 4), fy, fw, "borderlink.bms.filter.checkpoint", checkpointText, t -> { checkpointText = t; dirty(); });
        if (kind == Kind.VISITORS) passport.visible = false;
        country = s.add(Button.builder(countryLabel(), b -> { cycleCountry(); }).bounds(x + 3 * (fw + 4), fy, fw, 16).build());
        int by = y + 20;
        // Buttons are as wide as their longest label in the current language (fr/de are longer than en); nothing is cut off.
        int pw = 14, cw = fit(Component.translatable("borderlink.bms.filter.clear")), ew = fit(Component.translatable("borderlink.bms.export"));
        for (int d : PERIOD_DAYS) pw = Math.max(pw, fit(Component.translatable("borderlink.bms.period.filter." + d)));
        period = s.add(Button.builder(periodLabel(), b -> { periodIdx = (periodIdx + 1) % PERIOD_DAYS.length; period.setMessage(periodLabel()); reload(0); }).bounds(x, by, pw, 16).build());
        clear = s.add(Button.builder(Component.translatable("borderlink.bms.filter.clear"), b -> clearFilters()).bounds(x + pw + 4, by, cw, 16).build());
        export = s.add(Button.builder(Component.translatable("borderlink.bms.export"), b -> startExport()).bounds(x + pw + cw + 8, by, ew, 16).build());
        if (kind == Kind.VISITORS) export.visible = false;
        int py = y + h - 16;
        prev = s.add(Button.builder(Component.literal("◀"), b -> reload(Math.max(0, offset - table.capacity()))).bounds(x, py, 20, 14).build());
        next = s.add(Button.builder(Component.literal("▶"), b -> reload(offset + table.capacity())).bounds(x + 24, py, 20, 14).build());
        table.bounds(x, y + 40, tw, h - 40 - 20);
        profile = s.add(Button.builder(Component.translatable("borderlink.bms.open_profile"), b -> {
            BorderEvent e = table.selectedRow();
            if (e != null) s.openProfile(e.playerId());
        }).bounds(x + tw + 6, y + h - 16, Math.max(60, detailW), 14).build());
        profile.visible = detailW > 0;
        updatePager();
    }

    private int fit(Component c) { return s.font().width(c) + 12; }

    private EditBox box(int bx, int by, int bw, String hintKey, String value, java.util.function.Consumer<String> onChange) {
        EditBox b = new EditBox(s.font(), bx, by, bw, 16, Component.translatable(hintKey));
        b.setHint(Component.translatable(hintKey).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        b.setMaxLength(EventQuery.MAX_TEXT);
        b.setValue(value);
        b.setResponder(onChange);
        return s.add(b);
    }

    private Component countryLabel() {
        return countryFilter.isEmpty() ? Component.translatable("borderlink.bms.filter.all_countries") : Component.literal(Fmt.country(s.countries(), countryFilter));
    }

    private Component periodLabel() { return Component.translatable("borderlink.bms.period.filter." + PERIOD_DAYS[periodIdx]); }

    private void cycleCountry() {
        List<String> ids = new ArrayList<>(s.countries().keySet());
        ids.sort(String.CASE_INSENSITIVE_ORDER);
        int i = countryFilter.isEmpty() ? -1 : ids.indexOf(countryFilter);
        countryFilter = i + 1 >= ids.size() ? "" : ids.get(i + 1);
        country.setMessage(countryLabel());
        reload(0);
    }

    private void clearFilters() {
        playerText = passportText = checkpointText = countryFilter = "";
        periodIdx = 0;
        player.setValue(""); passport.setValue(""); checkpoint.setValue("");
        country.setMessage(countryLabel());
        period.setMessage(periodLabel());
        reload(0);
    }

    private void dirty() { dirtyAt = System.currentTimeMillis() + 350; }

    // ------------------------------------------------------------------ data

    private EventQuery query(int off, int limit) {
        EventQuery q = new EventQuery(kind.outcomes, kind.clearance, EventQuery.NO_BOUND, EventQuery.NO_BOUND, countryFilter, playerText, passportText, checkpointText, off, limit);
        if (PERIOD_DAYS[periodIdx] > 0) q = q.withTime(s.nowMillis() - PERIOD_DAYS[periodIdx] * DAY, EventQuery.NO_BOUND);
        return q;
    }

    private void reload(int off) {
        offset = off;
        dirtyAt = -1;
        BmsRequest r = kind == Kind.VISITORS ? new BmsRequest.Visitors(query(off, table.capacity())) : new BmsRequest.Events(query(off, table.capacity()));
        s.request(r);
    }

    @Override
    void onOpen() { reload(offset); }

    @Override
    void tick() { if (dirtyAt > 0 && System.currentTimeMillis() >= dirtyAt) reload(0); }

    @Override
    boolean onResponse(BmsResponse r) {
        if (kind == Kind.VISITORS && r instanceof BmsResponse.Visitors v) { accept(v.page().rows(), v.page().total(), v.page().offset(), v.countries()); return true; }
        if (kind != Kind.VISITORS && r instanceof BmsResponse.Events e) {
            // Several register tabs share one response type; only the tab on screen asked, so only it takes the answer.
            if (s.activeTab() != tabOf(kind)) return false;
            accept(e.page().rows(), e.page().total(), e.page().offset(), e.countries());
            return true;
        }
        if (r instanceof BmsResponse.ExportChunk c && exportBuf != null) { chunk(c); return true; }
        return false;
    }

    private static BmsScreen.Tab tabOf(Kind k) {
        return switch (k) { case ENTRIES -> BmsScreen.Tab.ENTRIES; case DEPARTURES -> BmsScreen.Tab.DEPARTURES; case REFUSALS -> BmsScreen.Tab.REFUSALS;
            case INTERRUPTED -> BmsScreen.Tab.INTERRUPTED; case VISITORS -> BmsScreen.Tab.VISITORS; };
    }

    private void accept(List<BorderEvent> rows, int total, int off, Map<String, String> names) {
        this.names = names;
        this.total = total;
        this.offset = off;
        table.set(rows);
        updatePager();
    }

    private void updatePager() {
        if (prev == null) return;
        prev.active = offset > 0;
        next.active = offset + table.capacity() < total;
        export.active = total > 0 && exportBuf == null;
    }

    // ------------------------------------------------------------------ export

    private void startExport() {
        exportBuf = new StringBuilder();
        s.say(Component.translatable("borderlink.bms.export.started"), true);
        s.request(new BmsRequest.Export(query(0, 1), 0));
    }

    private void chunk(BmsResponse.ExportChunk c) {
        exportBuf.append(c.csv());
        if (!c.done()) { s.request(new BmsRequest.Export(query(0, 1), c.next())); return; }
        boolean capped = c.capped();
        String text = exportBuf.toString();
        exportBuf = null;
        try {
            Path dir = net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("borderlink-exports");
            Files.createDirectories(dir);
            Path file = dir.resolve("bms-" + kind.name().toLowerCase(java.util.Locale.ROOT) + "-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now(ZoneOffset.UTC)) + ".csv");
            Files.writeString(file, "﻿" + text, StandardCharsets.UTF_8);   // BOM so spreadsheets read the accents correctly
            // Like a screenshot: an underlined, clickable name in chat. It opens the folder (the file would open a spreadsheet app).
            // The path is built here from the game directory, never taken from the server.
            Component where = Component.literal("borderlink-exports/" + file.getFileName())
                    .withStyle(st -> st.withUnderlined(true)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.OPEN_FILE, dir.toAbsolutePath().toString()))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("borderlink.bms.export.open_folder"))));
            Component done = Component.translatable(capped ? "borderlink.bms.export.done_capped" : "borderlink.bms.export.done", c.total(), where);
            s.say(done, true);   // the screen's status line (not clickable)
            net.minecraft.client.Minecraft.getInstance().gui.getChat().addMessage(done);   // chat keeps it, with the link, after the screen closes
            lastExport = file;
        } catch (IOException e) {
            s.say(Component.translatable("borderlink.bms.export.failed", e.getMessage() == null ? "" : e.getMessage()), false);
        }
        updatePager();
    }

    /** The last file written (for the showcase evidence). */
    Path lastExport;

    // ------------------------------------------------------------------ drawing

    @Override
    boolean mouseClicked(double mx, double my, int button) { return table.click(mx, my); }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        table.render(g, font, mx, my);
        int shownTo = Math.min(total, offset + table.rows.size());
        Component pos = total == 0 ? Component.translatable("borderlink.bms.pager.none") : Component.translatable("borderlink.bms.pager", offset + 1, shownTo, total);
        g.drawString(font, pos, x + 50, y + h - 13, Palette.TEXT_DIM, false);
        if (detailW > 0) detail(g, x + table.w + 6, y, detailW, h - 20);
    }

    private void detail(GuiGraphics g, int dx, int dy, int dw, int dh) {
        var font = s.font();
        g.fill(dx, dy, dx + dw, dy + dh, Palette.MAP_BG);
        g.renderOutline(dx, dy, dw, dh, Palette.PANEL_EDGE);
        BorderEvent e = table.selectedRow();
        if (e == null) {
            g.drawWordWrap(font, Component.translatable(kind == Kind.VISITORS ? "borderlink.bms.visitor.note" : "borderlink.bms.detail.hint"), dx + 6, dy + 8, dw - 12, Palette.TEXT_DIM);
            return;
        }
        Skins.face(g, e.playerId(), e.playerName(), dx + 6, dy + 6, 28);
        g.drawString(font, Fmt.clip(font, Component.literal(Fmt.orDash(e.playerName())), dw - 46), dx + 40, dy + 8, Palette.TEXT, false);
        g.drawString(font, Fmt.clip(font, Fmt.outcome(e.outcome()).copy().append(" · ").append(Fmt.clearance(e)), dw - 46), dx + 40, dy + 20, Fmt.colour(e.outcome()), false);
        int ly = dy + 38;
        rowLimit = dy + dh - 11;
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.time", Fmt.time(e.epochMillisUtc()));
        if (!e.reason().isEmpty()) ly = row(g, dx, ly, dw, "borderlink.bms.detail.reason", Fmt.reason(e));
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.checkpoint", Component.literal(Fmt.orDash(e.checkpointName())));
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.authority", Component.literal(Fmt.country(names, e.authorityCountryId())));
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.journey", Component.literal(Fmt.country(names, e.fromCountryId()) + " → " + Fmt.country(names, e.toCountryId())));
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.passport", Component.literal(Fmt.orDash(e.passportSerial()) + (e.passportCountryId().isEmpty() ? "" : " · " + Fmt.country(names, e.passportCountryId()))));
        if (e.outcome() == io.github.alexpitcher.borderlink.core.border.Outcome.CLEARED && !e.basis().isEmpty()) ly = row(g, dx, ly, dw, "borderlink.bms.detail.basis", Fmt.basis(e.basis()));
        if (e.policyRevision() > 0) ly = row(g, dx, ly, dw, "borderlink.bms.detail.policy", Component.translatable("borderlink.bms.detail.policy_rev", e.policyRevision()));
        if (e.authorizationId() != null) ly = row(g, dx, ly, dw, "borderlink.bms.detail.authorization", Component.literal(e.authorizationId().toString().substring(0, 8)));
        if (e.stayUntilMillis() > 0) ly = row(g, dx, ly, dw, "borderlink.bms.detail.stay_until", Fmt.time(e.stayUntilMillis()));
        if (!e.journeyId().isEmpty()) ly = row(g, dx, ly, dw, "borderlink.bms.detail.journey_id", Component.literal(e.journeyId()));
        ly = row(g, dx, ly, dw, "borderlink.bms.detail.event_id", Component.literal(e.id().toString().substring(0, 8)));
        if (e.txId() != null) ly = row(g, dx, ly, dw, "borderlink.bms.detail.tx_id", Component.literal(e.txId().toString().substring(0, 8)));
        if (e.equipmentId() != null) ly = row(g, dx, ly, dw, "borderlink.bms.detail.equipment", Component.literal(e.equipmentId().toString().substring(0, 8)));
        if (e.legacy() && ly <= rowLimit - 10) g.drawWordWrap(font, Component.translatable("borderlink.bms.detail.legacy"), dx + 6, ly + 2, dw - 12, Palette.WARN);
    }

    private int rowLimit = Integer.MAX_VALUE;

    /** One label/value pair: on one line when both fit, otherwise the value drops under its label (wrapped to two lines) so nothing is cut off. */
    private int row(GuiGraphics g, int dx, int ly, int dw, String labelKey, Component value) {
        var font = s.font();
        if (ly > rowLimit) return ly;   // a short window: never draw past the panel, the rest is in the CSV export
        Component label = Component.translatable(labelKey);
        int labelW = font.width(label) + 8;
        if (labelW + font.width(value) + 12 <= dw) {
            g.drawString(font, label, dx + 6, ly, Palette.TEXT_DIM, false);
            g.drawString(font, value, dx + 6 + labelW, ly, Palette.TEXT, false);
            return ly + 11;
        }
        g.drawString(font, Fmt.clip(font, label, dw - 12), dx + 6, ly, Palette.TEXT_DIM, false);
        var lines = font.split(value, dw - 12);
        int n = Math.min(2, lines.size());
        for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), dx + 6, ly + 10 + i * 10, Palette.TEXT, false);
        return ly + 11 + n * 10;
    }

    @Override
    Table<?> table() { return table; }
}
