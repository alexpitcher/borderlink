package io.github.alexpitcher.borderlink.client.security;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The authorised controls of one security light, sounder or beacon (#65): what it is bound to and whether that works, test / silence / reset / unbind, and the
 * lanes and checkpoints this player may bind it to. Every button only asks; the server decides (authority over what the device serves, distance, the block still being there)
 * and answers with the new view, so what is shown is what the server holds.
 */
final class SecurityScreen extends Screen {

    private static final int PAGE = 5;

    private record Target(String id, String label) {}

    private final BlockPos pos;
    private String device = "", binding = "", status = "", ack = "";
    private boolean control;
    private List<Target> lanes = new ArrayList<>(), checkpoints = new ArrayList<>();
    private int lanePage, cpPage;

    SecurityScreen(CompoundTag body) {
        super(Component.translatable("borderlink.security.screen.title"));
        this.pos = BlockPos.of(body.getLong("pos"));
        parse(body);
    }

    private void parse(CompoundTag t) {
        device = t.getString("device");
        binding = t.getString("binding");
        status = t.getString("status");
        ack = t.getString("ack");
        control = t.getBoolean("control");
        lanes = targets(t, "lanes");
        checkpoints = targets(t, "checkpoints");
    }

    private static List<Target> targets(CompoundTag t, String key) {
        List<Target> out = new ArrayList<>();
        for (Tag x : t.getList(key, Tag.TAG_COMPOUND)) out.add(new Target(((CompoundTag) x).getString("id"), ((CompoundTag) x).getString("label")));
        return out;
    }

    void update(CompoundTag body) {
        parse(body);
        rebuildWidgets();
    }

    private void send(String op, String id) {
        CompoundTag a = new CompoundTag();
        a.putString("id", id);
        BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.SecurityRequestMessage(pos, op, a));
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 20), x = (width - w) / 2, y = height / 2 - 100;
        int q = (w - 12) / 4;
        Button test = addRenderableWidget(Button.builder(Component.translatable("borderlink.security.screen.test"), b -> send("test", "")).bounds(x, y + 38, q, 20).build());
        Button silence = addRenderableWidget(Button.builder(Component.translatable("borderlink.security.screen.silence"), b -> send("silence", "")).bounds(x + q + 4, y + 38, q, 20).build());
        Button reset = addRenderableWidget(Button.builder(Component.translatable("borderlink.security.screen.reset"), b -> send("reset", "")).bounds(x + 2 * (q + 4), y + 38, q, 20).build());
        Button unbind = addRenderableWidget(Button.builder(Component.translatable("borderlink.security.screen.unbind"), b -> send("clear", "")).bounds(x + 3 * (q + 4), y + 38, q, 20).build());
        test.active = silence.active = reset.active = control;
        unbind.active = !binding.isEmpty();
        int half = (w - 4) / 2;
        list(x, y + 82, half, lanes, lanePage, "bind_lane", p -> { lanePage = p; rebuildWidgets(); });
        list(x + half + 4, y + 82, half, checkpoints, cpPage, "bind_checkpoint", p -> { cpPage = p; rebuildWidgets(); });
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x, y + 82 + PAGE * 22 + 26, w, 20).build());
    }

    private void list(int x, int y, int w, List<Target> all, int page, String op, java.util.function.IntConsumer setPage) {
        int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE), p = Math.min(page, pages - 1);
        for (int i = 0; i < PAGE; i++) {
            int idx = p * PAGE + i;
            if (idx >= all.size()) break;
            Target t = all.get(idx);
            String label = font.plainSubstrByWidth(t.label(), w - 8);
            addRenderableWidget(Button.builder(Component.literal(label), b -> send(op, t.id())).bounds(x, y + i * 22, w, 20).build());
        }
        Button prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> setPage.accept(p - 1)).bounds(x, y + PAGE * 22, 20, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> setPage.accept(p + 1)).bounds(x + w - 20, y + PAGE * 22, 20, 20).build());
        prev.active = p > 0;
        next.active = p < pages - 1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
        int w = Math.min(320, width - 20), x = (width - w) / 2, y = height / 2 - 100;
        g.drawCenteredString(font, Component.translatable(device.isEmpty() ? "borderlink.security.screen.title" : device), width / 2, y, 0xFFFFFF);
        Component bound = binding.isEmpty() ? Component.translatable("borderlink.security.unbound") : Component.literal(binding);
        g.drawString(font, Component.translatable("borderlink.security.screen.binding", bound, Component.translatable(status)), x, y + 16, 0xE0E0E0, false);
        g.drawString(font, Component.translatable("borderlink.security.screen.lanes"), x, y + 70, 0xA0A0A0, false);
        g.drawString(font, Component.translatable("borderlink.security.screen.checkpoints"), x + (w - 4) / 2 + 4, y + 70, 0xA0A0A0, false);
        if (!ack.isEmpty()) {
            String key = ack.contains("|") ? ack.substring(0, ack.indexOf('|')) : ack;
            Component msg = ack.contains("|") ? Component.translatable(key, ack.substring(ack.indexOf('|') + 1)) : Component.translatable(key);
            g.drawCenteredString(font, msg, width / 2, y + 82 + PAGE * 22 + 50, key.contains(".err.") ? 0xFF6060 : 0x80FF80);
        }
    }

    @Override
    public void onClose() {
        BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.SecurityRequestMessage(pos, "close", new CompoundTag()));
        SecurityClient.closed(this);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
