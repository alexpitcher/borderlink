package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.CountryForm;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.PlayerInfo;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Creates or edits a country without touching a datapack or a config file: name, demonym, code, colour, flag, languages,
 * passport rules, entry rules, and (for an existing country) its administrators. Four tabs keep every page on one screen at
 * any window size. The form checks itself as the administrator types ({@link CountryForm}); the server checks again and any
 * refusal (a taken name, say) is shown here, with the form still filled in.
 */
final class CountryScreen extends Screen {

    private enum Tab { IDENTITY, FLAG, PASSPORT, RULES, ADMINS }

    private static final int[] SWATCHES = {
            0xE5484D, 0xF76808, 0xFFB224, 0xF5D90A, 0x99D52A, 0x30A46C, 0x12A594, 0x00A2C7,
            0x4FA3FF, 0x3E63DD, 0x6E56CF, 0xAB4ABA, 0xE93D82, 0x8B8D98, 0xEDEEF0, 0x1B1F24};
    private static final int[] COVER_SWATCHES = {
            0x681828, 0x6E1620, 0xA81418, 0x101E38, 0x1A2E4C, 0x163C2B, 0x2B241E, 0x363D47};
    private static final String[] LANGS = {"en", "fr", "de"};

    private final Screen parent;
    private final DashboardModel model;
    private final CountryForm form;
    private final Optional<CountryInfo> editing;
    private Tab tab = Tab.IDENTITY;
    private int slot;                       // selected flag colour slot
    private String langSelected = "";
    private boolean codeTouched;
    private boolean waiting;
    private String serverError = "";
    private double adminScroll;

    private EditBox name, demonym, code, hex, validity, extraLang;
    private Button save;
    private int px, py, pw, ph;

    CountryScreen(Screen parent, DashboardModel model, CountryInfo existing) {
        super(Component.translatable(existing == null ? "borderlink.dash.form.title_new" : "borderlink.dash.form.title_edit"));
        this.parent = parent;
        this.model = model;
        this.editing = Optional.ofNullable(existing);
        this.form = existing == null ? CountryForm.blank() : CountryForm.of(existing.country());
        this.codeTouched = existing != null;
        if (existing == null) { form.colour = SWATCHES[(model.snapshot().countries().size() * 5) % SWATCHES.length]; form.flagColours.set(0, form.colour); }
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        pw = Math.min(width - 16, 420);
        ph = Math.min(height - 16, 258);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        clearWidgets();
        int x = px + 12, w = pw - 24, y = py + 44;

        int tabs = visibleTabs().size(), tw = (pw - 24 - (tabs - 1) * 3) / tabs, tx = px + 12;
        for (Tab t : visibleTabs()) {
            Button b = Button.builder(Component.translatable("borderlink.dash.form.tab." + t.name().toLowerCase(Locale.ROOT)), btn -> { tab = t; init(); })
                    .bounds(tx, py + 22, tw, 16).build();
            b.active = t != tab;
            addRenderableWidget(b);
            tx += tw + 3;
        }

        switch (tab) {
            case IDENTITY -> initIdentity(x, y, w);
            case FLAG -> initFlag(x, y, w);
            case PASSPORT -> initPassport(x, y, w);
            case RULES -> initRules(x, y, w);
            default -> initAdmins(x, y, w);
        }

        int bw = Math.min(90, (w - 4) / 2);
        save = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.form.save"), b -> save()).bounds(px + pw - 12 - bw * 2 - 4, py + ph - 26, bw, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.cancel"), b -> onClose()).bounds(px + pw - 12 - bw, py + ph - 26, bw, 18).build());
        refreshSave();
    }

    private List<Tab> visibleTabs() {
        List<Tab> t = new ArrayList<>(List.of(Tab.IDENTITY, Tab.FLAG, Tab.PASSPORT, Tab.RULES));
        if (editing.isPresent()) t.add(Tab.ADMINS);
        return t;
    }

    private EditBox box(int x, int y, int w, String value, int max, String hintKey, java.util.function.Consumer<String> onChange) {
        EditBox e = new EditBox(font, x, y, w, 16, Component.translatable(hintKey));
        e.setMaxLength(max);
        e.setHint(Component.translatable(hintKey).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        e.setValue(value);
        e.setResponder(s -> { onChange.accept(s); serverError = ""; refreshSave(); });
        return addRenderableWidget(e);
    }

    private void initIdentity(int x, int y, int w) {
        int half = (w - 6) / 2;
        name = box(x, y + 10, w, form.name, CountryForm.MAX_NAME, "borderlink.dash.form.name", s -> {
            form.name = s;
            if (!codeTouched && code != null) { String sug = CountryForm.suggestCode(s); form.setCode(sug); code.setValue(form.code); }
        });
        demonym = box(x, y + 40, half, form.demonym, CountryForm.MAX_DEMONYM, "borderlink.dash.form.demonym", s -> form.demonym = s);
        code = box(x + half + 6, y + 40, half, form.code, 4, "borderlink.dash.form.code", s -> { form.setCode(s); codeTouched = true; });
        hex = box(x, y + 96, 70, CountryForm.hex(form.colour), 7, "borderlink.dash.form.hex", s -> { int c = CountryForm.parseColour(s); if (c >= 0) form.colour = c; });
        setInitialFocus(name);
    }

    private void initFlag(int x, int y, int w) {
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.form.flag.pattern." + form.flagPattern.name().toLowerCase(Locale.ROOT)), b -> { form.cycleFlagPattern(); slot = Math.min(slot, form.flagColours.size() - 1); init(); })
                .bounds(x, y + 4, 130, 18).tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.flag.pattern.tip"))).build());
        Button add = addRenderableWidget(Button.builder(Component.literal("+"), b -> { form.addFlagColour(form.colour); slot = form.flagColours.size() - 1; init(); }).bounds(x + 136, y + 4, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.flag.add"))).build());
        add.active = form.flagColours.size() < CountryForm.MAX_FLAG_COLOURS;
        Button rem = addRenderableWidget(Button.builder(Component.literal("−"), b -> { form.removeFlagColour(slot); slot = Math.min(slot, form.flagColours.size() - 1); init(); }).bounds(x + 158, y + 4, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.flag.remove"))).build());
        rem.active = form.flagColours.size() > 1;
        hex = box(x, y + 100, 70, CountryForm.hex(form.flagColours.get(Math.min(slot, form.flagColours.size() - 1))), 7, "borderlink.dash.form.hex",
                s -> { int c = CountryForm.parseColour(s); if (c >= 0) form.setFlagColour(slot, c); });
    }

    private void initPassport(int x, int y, int w) {
        hex = box(x, y + 28, 70, CountryForm.hex(form.effectivePassportCover()), 7, "borderlink.dash.form.hex",
                s -> { int c = CountryForm.parseColour(s); if (c >= 0) form.passportCover = c; });
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.form.passport.use_map_colour"), b -> {
            form.passportCover = io.github.alexpitcher.borderlink.core.model.PassportDesign.INHERIT_COLOUR;
            init();
        }).bounds(x + 76, y + 27, 108, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.form.passport.emblem." + form.passportEmblem.name().toLowerCase(Locale.ROOT)), b -> {
            form.cyclePassportEmblem();
            init();
        }).bounds(x, y + 52, 118, 18).build());
        addRenderableWidget(Button.builder(Component.translatable(form.passportBiometric ? "borderlink.dash.form.passport.bio.on" : "borderlink.dash.form.passport.bio.off"), b -> {
            form.passportBiometric = !form.passportBiometric;
            init();
        }).bounds(x + 124, y + 52, 118, 18).build());
        int colW = (w - 110) / 2 - 3;
        box(x, y + 84, colW, form.passportHeader, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_HEADER, "borderlink.dash.form.passport.header", s -> form.passportHeader = s);
        box(x + colW + 6, y + 84, colW, form.passportWord, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_WORD, "borderlink.dash.form.passport.word", s -> form.passportWord = s);
        box(x, y + 114, w - 110, form.passportTitle, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_TITLE, "borderlink.dash.form.passport.title", s -> form.passportTitle = s);
    }

    private void initRules(int x, int y, int w) {
        int bw = 52;
        for (int i = 0; i < LANGS.length; i++) {
            String l = LANGS[i];
            addRenderableWidget(Button.builder(languageLabel(l), b -> { form.toggleLanguage(l); langSelected = l; init(); }).bounds(x + i * (bw + 3), y + 12, bw, 18).build());
        }
        extraLang = box(x + 3 * (bw + 3), y + 13, 36, "", 3, "borderlink.dash.form.lang_other", s -> {});
        addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            String l = extraLang.getValue().trim().toLowerCase(Locale.ROOT);
            if (l.matches("[a-z]{2,3}") && !form.languages.contains(l)) { form.toggleLanguage(l); langSelected = l; init(); }
        }).bounds(x + 3 * (bw + 3) + 40, y + 12, 18, 18).tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.lang_other.tip"))).build());
        Button up = addRenderableWidget(Button.builder(Component.literal("▲"), b -> { form.moveLanguageUp(langSelected); init(); }).bounds(x + w - 40, y + 12, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.lang_up"))).build());
        Button down = addRenderableWidget(Button.builder(Component.literal("▼"), b -> { form.moveLanguageDown(langSelected); init(); }).bounds(x + w - 20, y + 12, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.lang_down"))).build());
        up.active = form.languages.contains(langSelected) && form.languages.indexOf(langSelected) > 0;
        down.active = form.languages.contains(langSelected) && form.languages.indexOf(langSelected) < form.languages.size() - 1;

        validity = box(x, y + 52, 50, form.validityText, 4, "borderlink.dash.form.validity", s -> form.validityText = s);
        addRenderableWidget(Button.builder(Component.translatable(form.selfService ? "borderlink.dash.form.self_service.on" : "borderlink.dash.form.self_service.off"), b -> { form.selfService = !form.selfService; init(); })
                .bounds(x + 90, y + 50, w - 90, 18).tooltip(Tooltip.create(Component.translatable("borderlink.dash.form.self_service.tip"))).build());
        Button imm = addRenderableWidget(Button.builder(Component.translatable("borderlink.dash.form.immigration"), b -> openImmigration())
                .bounds(x, y + 98, w, 18).tooltip(Tooltip.create(Component.translatable(editing.isPresent() ? "borderlink.dash.form.immigration.tip" : "borderlink.dash.form.immigration.tip_new"))).build());
        imm.active = editing.isPresent();
    }

    /** The immigration screens are part of the dashboard: they open on this country, and closing them comes back here. */
    private void openImmigration() {
        if (editing.isEmpty()) return;
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putString("country", editing.get().id());
        io.github.alexpitcher.borderlink.net.BorderLinkNet.CHANNEL.sendToServer(new io.github.alexpitcher.borderlink.net.ImmRequestMessage("open_admin", t));
    }

    private Component languageLabel(String l) {
        int i = form.languages.indexOf(l);
        String mark = i < 0 ? "" : (i + 1) + ". ";
        return Component.literal(mark).append(Component.translatable("borderlink.dash.lang." + l)).withStyle(i < 0 ? net.minecraft.ChatFormatting.GRAY : net.minecraft.ChatFormatting.WHITE);
    }

    private static final int ADMIN_ROW = 16;

    private void initAdmins(int x, int y, int w) { /* rows are drawn and hit-tested by hand: they scroll */ }

    // ------------------------------------------------------------------ state

    private void refreshSave() {
        if (save == null) return;
        var checked = form.check();
        boolean changed = editing.isEmpty() || form.differsFrom(editing.get().country());
        save.active = checked.ok() && changed && !waiting && !model.busy();
        Component tip = !checked.ok() ? Component.translatable("borderlink.dash.form.err." + checked.problems().get(0).name().toLowerCase(Locale.ROOT))
                : !changed ? Component.translatable("borderlink.dash.form.unchanged") : null;
        save.setTooltip(tip == null ? null : Tooltip.create(tip));
    }

    private void save() {
        var checked = form.check();
        if (!checked.ok()) return;
        waiting = true;
        serverError = "";
        model.saveCountry(form.existingId(), checked.country()).ifPresent(DashboardClient::send);
        refreshSave();
    }

    /** The server answered the Save (or an admin change made from this screen). */
    void onReply(Reply reply) {
        if (reply == null) return;
        boolean wasSave = waiting;
        waiting = false;
        if (reply.ok()) {
            if (wasSave) minecraft.setScreen(parent);
        } else {
            serverError = Component.translatable(reply.key(), reply.args().toArray()).getString();
        }
        refreshSave();
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;
        int x = px + 12, y = py + 44;
        if (tab == Tab.IDENTITY) {
            int sw = swatchAt(mx, my, x, y + 62, 10);
            if (sw >= 0) { form.colour = SWATCHES[sw]; if (form.flagColours.size() == 1) form.flagColours.set(0, form.colour); hex.setValue(CountryForm.hex(form.colour)); return true; }
        } else if (tab == Tab.FLAG) {
            int sw = swatchAt(mx, my, x, y + 68, 10);
            if (sw >= 0) { form.setFlagColour(slot, SWATCHES[sw]); hex.setValue(CountryForm.hex(SWATCHES[sw])); return true; }
            for (int i = 0; i < form.flagColours.size(); i++) {
                int sx = x + i * 26;
                if (mx >= sx && mx < sx + 22 && my >= y + 26 && my < y + 44) { slot = i; hex.setValue(CountryForm.hex(form.flagColours.get(i))); return true; }
            }
        } else if (tab == Tab.PASSPORT) {
            for (int i = 0; i < COVER_SWATCHES.length; i++) {
                int sx = x + i * 16, sy = y + 11;
                if (mx >= sx && mx < sx + 14 && my >= sy && my < sy + 14) {
                    form.passportCover = COVER_SWATCHES[i];
                    hex.setValue(CountryForm.hex(form.passportCover));
                    refreshSave();
                    return true;
                }
            }
        } else if (tab == Tab.RULES) {
            for (int i = 0; i < form.languages.size(); i++) { }
        } else if (tab == Tab.ADMINS) {
            return adminClick(mx, my);
        }
        return false;
    }

    /** Index of the 16-colour palette swatch under the mouse (8 per row, 12px cells), or -1. */
    private static int swatchAt(double mx, double my, int x, int y, int size) {
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + (i % 8) * (size + 4), sy = y + (i / 8) * (size + 4);
            if (mx >= sx && mx < sx + size + 2 && my >= sy && my < sy + size + 2) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ administrators

    private record Row(boolean admin, PlayerInfo player) {}

    private List<Row> adminRows() {
        List<Row> rows = new ArrayList<>();
        CountryInfo c = editing.get();
        for (PlayerInfo p : c.admins()) rows.add(new Row(true, p));
        for (PlayerInfo p : model.snapshot().players()) if (c.admins().stream().noneMatch(a -> a.id().equals(p.id()))) rows.add(new Row(false, p));
        return rows;
    }

    private int adminTop() { return py + 44 + 14; }

    private int adminBottom() { return py + ph - 32; }

    private boolean canManage() { return editing.isPresent() && model.snapshot().viewer().canAdminister(editing.get().id()); }

    private boolean adminClick(double mx, double my) {
        if (!canManage() || my < adminTop() || my >= adminBottom()) return false;
        List<Row> rows = adminRows();
        int y = adminTop() - (int) adminScroll;
        for (Row r : rows) {
            if (my >= y && my < y + ADMIN_ROW && mx >= px + pw - 12 - 70) {
                if (model.busy()) return true;
                (r.admin() ? model.removeAdmin(editing.get().id(), r.player().id()) : model.addAdmin(editing.get().id(), r.player().id())).ifPresent(DashboardClient::send);
                waiting = false;
                return true;
            }
            y += ADMIN_ROW;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (tab == Tab.ADMINS) {
            double max = Math.max(0, adminRows().size() * ADMIN_ROW - (adminBottom() - adminTop()));
            adminScroll = Math.max(0, Math.min(max, adminScroll - delta * ADMIN_ROW));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        parent.render(g, -1, -1, delta);
        g.flush();          // the parent's text is batched separately from its fills; send it now so it cannot draw over this screen
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);   // text is depth-tested above fills drawn at the same depth, so lift this whole screen over its parent
        g.fill(0, 0, width, height, 0x99000000);
        g.fill(px, py, px + pw, py + ph, Palette.PANEL);
        g.renderOutline(px, py, pw, ph, Palette.PANEL_EDGE);
        g.drawString(font, title, px + 12, py + 8, Palette.TEXT, true);
        FlagRenderer.draw(g, form.flagPreview(), px + pw - 40, py + 6, 28, 18);
        int x = px + 12, y = py + 44, w = pw - 24;
        switch (tab) {
            case IDENTITY -> drawIdentity(g, x, y, w);
            case FLAG -> drawFlag(g, x, y, w);
            case PASSPORT -> drawPassportTab(g, x, y, w);
            case RULES -> drawRules(g, x, y, w);
            default -> drawAdmins(g, mx, my, x, w);
        }
        drawFooter(g);
        super.render(g, mx, my, delta);
        g.pose().popPose();
    }

    private void label(GuiGraphics g, String key, int x, int y) { g.drawString(font, Component.translatable(key), x, y, Palette.TEXT_DIM, false); }

    private void swatches(GuiGraphics g, int x, int y, int selected) {
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + (i % 8) * 14, sy = y + (i / 8) * 14;
            g.fill(sx, sy, sx + 12, sy + 12, Palette.opaque(SWATCHES[i]));
            g.renderOutline(sx - 1, sy - 1, 14, 14, SWATCHES[i] == selected ? 0xFFFFFFFF : 0x66000000);
        }
    }

    private void drawIdentity(GuiGraphics g, int x, int y, int w) {
        label(g, "borderlink.dash.form.name", x, y);
        label(g, "borderlink.dash.form.demonym", x, y + 30);
        label(g, "borderlink.dash.form.code", x + (w - 6) / 2 + 6, y + 30);
        label(g, "borderlink.dash.form.colour", x, y + 60);
        swatches(g, x, y + 72, form.colour);
        // preview card
        int cx = x + 130, cy = y + 66, cw = w - 130;
        g.fill(cx, cy, cx + cw, cy + 50, 0xFF1B2229);
        g.renderOutline(cx, cy, cw, 50, Palette.opaque(form.colour));
        FlagRenderer.draw(g, form.flagPreview(), cx + 8, cy + 9, 36, 24);
        String n = form.name.isBlank() ? Component.translatable("borderlink.dash.form.name").getString() : form.name.trim();
        g.drawString(font, font.plainSubstrByWidth(n, cw - 60), cx + 52, cy + 9, Palette.TEXT, true);
        g.drawString(font, (form.code.isEmpty() ? "--" : form.code) + " · " + form.demonym.trim(), cx + 52, cy + 22, Palette.TEXT_DIM, false);
        g.fill(cx + 52, cy + 36, cx + cw - 8, cy + 40, Palette.opaque(form.colour));
        label(g, "borderlink.dash.form.colour.tip", x, y + 110);
    }

    private void drawFlag(GuiGraphics g, int x, int y, int w) {
        label(g, "borderlink.dash.form.flag.colours", x, y + 28 - 12);
        for (int i = 0; i < form.flagColours.size(); i++) {
            int sx = x + i * 26;
            g.fill(sx, y + 26, sx + 22, y + 44, Palette.opaque(form.flagColours.get(i)));
            g.renderOutline(sx - 1, y + 25, 24, 20, i == slot ? 0xFFFFFFFF : 0x66000000);
        }
        label(g, "borderlink.dash.form.colour", x, y + 54);
        swatches(g, x, y + 68, form.flagColours.get(Math.min(slot, form.flagColours.size() - 1)));
        int fx = x + 130, fy = y + 28, fw = w - 130, fh = Math.min(70, fw * 2 / 3);
        FlagRenderer.draw(g, form.flagPreview(), fx + (fw - fh * 3 / 2) / 2, fy, fh * 3 / 2, fh);
        label(g, "borderlink.dash.form.flag.where", x, y + 124);
    }

    private void drawPassportTab(GuiGraphics g, int x, int y, int w) {
        label(g, "borderlink.dash.form.passport.cover", x, y);
        int cur = form.effectivePassportCover();
        for (int i = 0; i < COVER_SWATCHES.length; i++) {
            int sx = x + i * 16, sy = y + 11;
            g.fill(sx, sy, sx + 13, sy + 13, Palette.opaque(COVER_SWATCHES[i]));
            g.renderOutline(sx - 1, sy - 1, 15, 15, COVER_SWATCHES[i] == cur ? 0xFFFFFFFF : 0x66000000);
        }
        int colW = (w - 110) / 2 - 3;
        label(g, "borderlink.dash.form.passport.header", x, y + 74);
        label(g, "borderlink.dash.form.passport.word", x + colW + 6, y + 74);
        label(g, "borderlink.dash.form.passport.title", x, y + 104);

        // Live cover preview card on the right
        int bx = x + w - 96, by = y + 6, bw = 92, bh = 126;
        int foil = Palette.opaque(io.github.alexpitcher.borderlink.item.PassportLook.foilFor(cur));
        g.fill(bx + 2, by + 2, bx + bw + 3, by + bh + 1, 0xFFEDE2C4);
        g.fill(bx, by, bx + bw, by + bh, Palette.opaque(cur));
        g.renderOutline(bx + 3, by + 3, bw - 6, bh - 6, foil);
        String topTxt = form.passportHeader.trim();
        String midTxt = !form.passportTitle.trim().isEmpty() ? form.passportTitle.trim() : (form.name.isBlank() ? form.code : form.name.trim()).toUpperCase(Locale.ROOT);
        String botTxt = !form.passportWord.trim().isEmpty() ? form.passportWord.trim() : "PASSPORT";
        if (!topTxt.isEmpty()) g.drawCenteredString(font, font.plainSubstrByWidth(topTxt, bw - 12), bx + bw / 2, by + 10, foil);
        g.drawCenteredString(font, font.plainSubstrByWidth(midTxt, bw - 12), bx + bw / 2, by + (topTxt.isEmpty() ? 16 : 22), foil);
        if (form.passportEmblem == io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG) {
            FlagRenderer.draw(g, form.flagPreview(), bx + (bw - 36) / 2, by + 48, 36, 24);
        } else {
            g.renderOutline(bx + (bw - 26) / 2, by + 46, 26, 28, foil);
            g.fill(bx + (bw - 14) / 2, by + 59, bx + (bw + 14) / 2, by + 61, foil);
        }
        g.drawCenteredString(font, font.plainSubstrByWidth(botTxt, bw - 12), bx + bw / 2, by + (form.passportBiometric ? 92 : 98), foil);
        if (form.passportBiometric) g.renderOutline(bx + bw / 2 - 7, by + 108, 14, 8, foil);
    }

    private void drawRules(GuiGraphics g, int x, int y, int w) {
        label(g, "borderlink.dash.form.languages", x, y);
        label(g, "borderlink.dash.form.validity", x, y + 40);
        g.drawString(font, Component.translatable("borderlink.dash.form.days"), x + 54, y + 56, Palette.TEXT_DIM, false);
        label(g, "borderlink.dash.form.entry", x, y + 75);
        int ly = y + 120;
        for (var line : font.getSplitter().splitLines(Component.translatable("borderlink.dash.form.immigration.about"), w, net.minecraft.network.chat.Style.EMPTY)) {
            if (ly > y + 150) break;
            g.drawString(font, line.getString(), x, ly, Palette.TEXT_DIM, false);
            ly += 10;
        }
        if (form.languages.size() > 1 || !form.languages.isEmpty()) {
            StringBuilder order = new StringBuilder();
            for (String l : form.languages) order.append(order.length() == 0 ? "" : " › ").append(l.toUpperCase(Locale.ROOT));
            g.drawString(font, order.toString(), x + 40, y + 1, Palette.TEXT, false);
        }
    }

    private void drawAdmins(GuiGraphics g, int mx, int my, int x, int w) {
        CountryInfo c = editing.get();
        g.drawString(font, Component.translatable("borderlink.dash.form.admins.title", c.name()), x, py + 44, Palette.TEXT_DIM, false);
        if (!canManage()) { g.drawWordWrap(font, Component.translatable("borderlink.dash.form.admins.none_allowed"), x, adminTop() + 4, w, Palette.TEXT_DIM); return; }
        List<Row> rows = adminRows();
        double max = Math.max(0, rows.size() * ADMIN_ROW - (adminBottom() - adminTop()));
        adminScroll = Math.max(0, Math.min(max, adminScroll));
        g.enableScissor(px + 1, adminTop(), px + pw - 1, adminBottom());
        int y = adminTop() - (int) adminScroll;
        for (Row r : rows) {
            boolean hover = my >= y && my < y + ADMIN_ROW && my >= adminTop() && my < adminBottom();
            g.fill(x, y, x + w, y + ADMIN_ROW - 1, hover ? Palette.ROW_HOVER : r.admin() ? 0x2250A0FF : 0x11FFFFFF);
            g.drawString(font, font.plainSubstrByWidth(r.player().name(), w - 150), x + 4, y + 4, Palette.TEXT, false);
            g.drawString(font, Component.translatable(r.admin() ? "borderlink.dash.form.admins.is_admin" : "borderlink.dash.form.admins.online"), x + w - 150 + 10, y + 4, r.admin() ? Palette.ACCENT : Palette.TEXT_DIM, false);
            Component act = Component.translatable(r.admin() ? "borderlink.dash.form.admins.remove" : "borderlink.dash.form.admins.add");
            int bx = x + w - 70;
            g.fill(bx, y + 1, x + w, y + ADMIN_ROW - 2, hover && mx >= bx ? 0xFF3A4654 : 0xFF2B333D);
            g.drawCenteredString(font, act, bx + 35, y + 4, r.admin() ? Palette.BAD : Palette.OK);
            y += ADMIN_ROW;
        }
        g.disableScissor();
        if (rows.isEmpty()) g.drawWordWrap(font, Component.translatable("borderlink.dash.form.admins.empty"), x, adminTop() + 4, w, Palette.TEXT_DIM);
    }

    private void drawFooter(GuiGraphics g) {
        int y = py + ph - 24;
        var checked = form.check();
        String msg;
        int colour = Palette.BAD;
        if (!serverError.isEmpty()) msg = serverError;
        else if (waiting) { msg = Component.translatable("borderlink.dash.form.saving").getString(); colour = Palette.TEXT_DIM; }
        else if (!checked.ok() && tab != Tab.ADMINS) msg = Component.translatable("borderlink.dash.form.err." + checked.problems().get(0).name().toLowerCase(Locale.ROOT)).getString();
        else msg = "";
        g.drawString(font, font.plainSubstrByWidth(msg, pw - 200), px + 12, y + 5, colour, false);
    }
}
