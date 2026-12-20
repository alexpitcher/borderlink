package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A country's immigration: its policy (edited as a draft, explained in plain words, tried on an example passenger before saving),
 * its agreements, the authorizations it has issued and the people it has restricted. Part of the country dashboard (it is opened from a
 * country's form and returns to it).
 *
 * <p>Nothing here decides anything. The draft is only a proposal: saving sends it to the server, which re-checks that the player
 * administers this country, that nobody saved in between, and that the policy is valid. Every list is what the server last sent.
 */
public final class ImmigrationScreen extends Screen {

    public enum TabId { SUMMARY, RULES, GROUPS, OFFERS, CITIZENSHIP, AGREEMENTS, ISSUED, HISTORY, SERVICES }

    private static final int MARGIN = 6, TAB_W = 84, TAB_H = 15, TOP = 26, BOTTOM = 24;

    private final Screen parent;
    private ImmView view;
    private ImmigrationPolicy draft;
    private final Map<TabId, Tab> tabs = new EnumMap<>(TabId.class);
    private TabId active = TabId.SUMMARY;
    private Component status = Component.empty();
    private int statusColour = Palette.TEXT_DIM;
    private long statusUntil;
    private boolean suspended, closing, saving;
    private Button save, revert, countryButton;
    CompoundTag lastPreview;

    ImmigrationScreen(Screen parent, ImmView view) {
        super(Component.translatable("borderlink.imm.title"));
        this.parent = parent;
        this.view = view;
        this.draft = view.policy();
        tabs.put(TabId.SUMMARY, new SummaryTab(this));
        tabs.put(TabId.RULES, new RulesTab(this));
        tabs.put(TabId.GROUPS, new GroupsTab(this));
        tabs.put(TabId.OFFERS, new OffersTab(this));
        tabs.put(TabId.CITIZENSHIP, new CitizenTab(this));
        tabs.put(TabId.AGREEMENTS, new AgreementsTab(this));
        tabs.put(TabId.ISSUED, new IssuedTab(this));
        tabs.put(TabId.HISTORY, new HistoryTab(this));
        tabs.put(TabId.SERVICES, new ServicesTab(this));
    }

    // ------------------------------------------------------------------ services for the tabs

    <T extends AbstractWidget> T add(T widget) { return addRenderableWidget(widget); }

    net.minecraft.client.gui.Font font() { return font; }

    ImmView view() { return view; }

    void rebuild() { rebuildWidgets(); }

    net.minecraft.client.Minecraft minecraft() { return minecraft; }

    ImmigrationPolicy draft() { return draft; }

    boolean dirty() { return view.policy() != null && !draft.equals(view.policy()); }

    /** Apply an edit to the draft; the preset label follows the rules (editing back to a preset's rules shows its name again). */
    void edit(UnaryOperator<ImmigrationPolicy> change) {
        draft = change.apply(draft).relabelled(view.country());
        rebuildWidgets();
        requestPreview();
    }

    /** Replace the draft wholesale (a preset, or a version restored from the history). */
    void setDraft(ImmigrationPolicy p) {
        draft = p;
        tabs.get(active).refresh();
        requestPreview();
    }

    void say(Component text, boolean ok) {
        status = text;
        statusColour = ok ? Palette.OK : Palette.BAD;
        statusUntil = System.currentTimeMillis() + 7000;
    }

    void send(String op, CompoundTag args) {
        args.putString("country", view.country());
        ImmClient.send(op, args);
    }

    void confirm(Component title, Component message, Runnable yes) {
        suspended = true;
        minecraft.setScreen(new ConfirmScreen(accepted -> {
            suspended = false;
            minecraft.setScreen(this);
            if (accepted) yes.run();
        }, title, message));
    }

    /** The server's clock, as of the last view (the screens never read the client's own clock for a decision). */
    long now() { return view.now(); }

    void requestPreview() {
        if (view.empty() || !(tabs.get(TabId.SUMMARY) instanceof SummaryTab t)) return;
        t.sendPreview();
    }

    /** For the dev showcase: switch tab like a click on the tab list. */
    public void showTab(TabId id) { show(id); }

    /** For the dev showcase: select the first agreement, as a click on the list would. */
    public void selectFirstAgreement() { if (tabs.get(TabId.AGREEMENTS) instanceof AgreementsTab t) t.select(0); }

    void show(TabId id) {
        active = id;
        rebuildWidgets();
    }

    public TabId activeTab() { return active; }

    /** For the dev showcase and tests: the tab behind an id. */
    Tab tab(TabId id) { return tabs.get(id); }

    // ------------------------------------------------------------------ server input

    void onView(ImmView v) {
        boolean sameCountry = v.country().equals(view.country());
        boolean wasDirty = sameCountry && dirty();
        view = v;
        if (v.empty()) { rebuildWidgets(); return; }
        if (!wasDirty || saving) draft = v.policy();
        saving = false;
        rebuildWidgets();
        requestPreview();
    }

    void onPreview(CompoundTag t) {
        lastPreview = t;
        tabs.get(TabId.SUMMARY).onPreview(t);
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        int cx = MARGIN + TAB_W + MARGIN;
        int bottomY = height - BOTTOM + 2;
        if (view.empty()) return;
        countryButton = null;
        if (view.mine().size() > 1) {
            int bw = Math.min(130, width / 3);
            countryButton = add(Button.builder(Component.literal(view.nameOf(view.country())), b -> nextCountry()).bounds(width - MARGIN - bw, 3, bw, 16).build());
        }
        save = add(Button.builder(Component.translatable("borderlink.imm.save"), b -> save()).bounds(width - MARGIN - 80, bottomY, 80, 18).build());
        revert = add(Button.builder(Component.translatable("borderlink.imm.revert"), b -> { draft = view.policy(); tabs.get(active).refresh(); requestPreview(); }).bounds(width - MARGIN - 164, bottomY, 80, 18).build());
        Button back = add(Button.builder(Component.translatable("borderlink.imm.back"), b -> onClose()).bounds(cx, bottomY, 70, 18).build());
        save.active = dirty();
        revert.active = dirty();
        boolean policyTab = active.ordinal() <= TabId.CITIZENSHIP.ordinal();
        save.visible = policyTab;
        revert.visible = policyTab;
        tabs.get(active).init(cx, TOP, width - cx - MARGIN, height - TOP - BOTTOM - 4);
        if (lastPreview == null && !previewAsked) { previewAsked = true; requestPreview(); }   // the example passenger is answered as soon as the screen opens
    }

    private boolean previewAsked;

    private void save() {
        saving = true;
        CompoundTag t = new CompoundTag();
        t.putLong("revision", view.revision());
        t.put("policy", io.github.alexpitcher.borderlink.persist.ImmigrationNbt.write(draft));
        send("save_policy", t);
    }

    private void nextCountry() {
        var mine = view.mine();
        int i = 0;
        for (; i < mine.size(); i++) if (mine.get(i).id().equals(view.country())) break;
        String next = mine.get((i + 1) % mine.size()).id();
        Runnable go = () -> { CompoundTag t = new CompoundTag(); t.putString("country", next); ImmClient.send("view", t); };
        if (dirty()) confirm(Component.translatable("borderlink.imm.discard_title"), Component.translatable("borderlink.imm.discard_body"), go);
        else go.run();
    }

    @Override
    public void onClose() {
        if (dirty() && !closing) {
            confirm(Component.translatable("borderlink.imm.discard_title"), Component.translatable("borderlink.imm.discard_body"), this::leave);
            return;
        }
        leave();
    }

    private void leave() {
        closing = true;
        ImmClient.send("close", new CompoundTag());
        ImmClient.finished(this);
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        if (suspended) return;
        if (!closing) { closing = true; ImmClient.send("close", new CompoundTag()); }
        ImmClient.finished(this);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ input and drawing

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int ty = TOP;
        for (TabId t : TabId.values()) {
            if (mx >= MARGIN && mx < MARGIN + TAB_W && my >= ty && my < ty + TAB_H) {
                if (t != active) show(t);
                return true;
            }
            ty += TAB_H + 2;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        return !view.empty() && tabs.get(active).click(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        return (!view.empty() && tabs.get(active).wheel(mx, my, delta)) || super.mouseScrolled(mx, my, delta);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(0, 0, width, height, 0xC0101419);
        g.drawString(font, title, MARGIN, 8, Palette.TEXT, false);
        if (view.empty()) {
            g.drawCenteredString(font, Component.translatable("borderlink.imm.none"), width / 2, height / 2, Palette.TEXT_DIM);
            super.render(g, mx, my, pt);
            return;
        }
        int titleW = font.width(title);
        int right = countryButton != null ? width - MARGIN - countryButton.getWidth() - 6 : width - MARGIN;
        Component head = countryButton != null ? revisionLabel() : Component.literal(view.nameOf(view.country())).append(" · ").append(revisionLabel());
        int avail = right - (MARGIN + titleW + 10);
        if (avail > 30) g.drawString(font, Fmt.clip(font, head, avail), right - Math.min(font.width(head), avail), 8, dirty() ? Palette.WARN : Palette.TEXT_DIM, false);

        int ty = TOP;
        for (TabId t : TabId.values()) {
            boolean on = t == active, hover = mx >= MARGIN && mx < MARGIN + TAB_W && my >= ty && my < ty + TAB_H;
            g.fill(MARGIN, ty, MARGIN + TAB_W, ty + TAB_H, on ? Palette.ROW_SELECTED : hover ? Palette.ROW_HOVER : 0x22000000);
            if (on) g.fill(MARGIN, ty, MARGIN + 2, ty + TAB_H, Palette.ACCENT);
            g.drawString(font, Fmt.clip(font, Component.translatable("borderlink.imm.tab." + t.name().toLowerCase(java.util.Locale.ROOT)), TAB_W - 10), MARGIN + 6, ty + 4, on ? Palette.TEXT : Palette.TEXT_DIM, false);
            ty += TAB_H + 2;
        }
        g.fill(MARGIN + TAB_W + 2, TOP, MARGIN + TAB_W + 3, height - BOTTOM - 4, Palette.PANEL_EDGE);
        tabs.get(active).render(g, mx, my);
        super.render(g, mx, my, pt);

        boolean show = System.currentTimeMillis() < statusUntil;
        int sx = MARGIN + TAB_W + MARGIN + 76, sw = width - sx - 170 - MARGIN;
        Component line = show ? status : dirty() ? Component.translatable("borderlink.imm.unsaved") : Component.translatable("borderlink.imm.footer");
        // Up to two lines: a long message (fr/de) wraps instead of being cut off at the buttons.
        if (sw > 40) {
            var lines = font.split(line, sw);
            int colour = show ? statusColour : dirty() ? Palette.WARN : Palette.TEXT_DIM;
            int ly = lines.size() > 1 ? height - BOTTOM + 3 : height - BOTTOM + 7;
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), sx, ly + i * 10, colour, false);
        }
    }

    private Component revisionLabel() {
        return view.revision() == 0 ? Component.translatable("borderlink.imm.revision_default") : Component.translatable("borderlink.imm.revision", view.revision());
    }

    /** The people the screens may name (the server supplied them). */
    Map<UUID, String> people() { return view.people(); }
}
