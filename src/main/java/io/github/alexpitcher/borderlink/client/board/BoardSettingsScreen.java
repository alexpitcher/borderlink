package io.github.alexpitcher.borderlink.client.board;

import io.github.alexpitcher.borderlink.core.board.BoardRules;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech;
import io.github.alexpitcher.borderlink.net.BoardMessages;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** One board's settings: which platform it serves, and what it may announce. Saved by the server, which checks the player again. */
public final class BoardSettingsScreen extends Screen {

    private static final int W = 260, ROW = 22;

    private final BlockPos pos;
    private final Component board;
    private final Map<Long, String> platforms = new java.util.LinkedHashMap<>();
    private final Map<BoardSpeech.Kind, Boolean> says = new EnumMap<>(BoardSpeech.Kind.class);
    private long platform;
    private boolean on;
    private int volume, quiet;
    private boolean onePlatform;

    private BoardSettingsScreen(BlockPos pos, CompoundTag t) {
        super(Component.translatable("borderlink.board.settings"));
        this.pos = pos;
        var level = Minecraft.getInstance().level;
        board = level == null ? Component.empty() : level.getBlockState(pos).getBlock().getName();
        if (level != null && level.getBlockState(pos).getBlock() instanceof io.github.alexpitcher.borderlink.block.BlockStationBoard b) onePlatform = b.style().onePlatform;
        platform = t.getLong("platform");
        on = t.getBoolean("speech");
        volume = t.getInt("volume");
        quiet = t.getInt("quiet");
        ListTag k = t.getList("says", Tag.TAG_STRING);
        for (BoardSpeech.Kind x : BoardSpeech.Kind.values()) says.put(x, k.contains(StringTag.valueOf(x.name())));
        for (Tag p : t.getList("platforms", Tag.TAG_COMPOUND)) platforms.put(((CompoundTag) p).getLong("id"), BoardRules.track(((CompoundTag) p).getString("name"), 0));
    }

    public static void open(BoardMessages.Open m) { Minecraft.getInstance().setScreen(new BoardSettingsScreen(m.pos(), m.body())); }

    private int top() { return Math.max(34, (height - (onePlatform ? 9 : 7) * ROW) / 2 + 14); }

    @Override
    protected void init() {
        int x = (width - W) / 2, y = top();
        if (onePlatform) {
            List<Long> ids = new ArrayList<>(List.of(0L));
            ids.addAll(platforms.keySet());
            if (!ids.contains(platform)) ids.add(platform);
            addRenderableWidget(CycleButton.<Long>builder(id -> id == 0 ? Component.translatable("borderlink.board.nearest") : Component.literal(platforms.getOrDefault(id, "?")))
                    .withValues(ids).withInitialValue(platform).create(x, y, W, 20, Component.translatable("borderlink.board.platform"), (b, v) -> platform = v));
            y += ROW;
        }
        addRenderableWidget(CycleButton.onOffBuilder(on).create(x, y, W, 20, Component.translatable("borderlink.board.announcements"), (b, v) -> { on = v; rebuildWidgets(); }));
        y += ROW + 4;
        for (BoardSpeech.Kind k : BoardSpeech.Kind.values()) {
            if (k == BoardSpeech.Kind.NO_TRAINS && !onePlatform) continue;
            var b = CycleButton.onOffBuilder(says.get(k)).create(x, y, W, 20, Component.translatable("borderlink.board.say." + k.name().toLowerCase(Locale.ROOT)), (w, v) -> says.put(k, v));
            b.active = on;
            addRenderableWidget(b);
            y += ROW;
        }
        int half = onePlatform ? W / 2 - 2 : W;
        slider(x, y, half, "borderlink.board.volume", 0, 100, 5, volume, v -> volume = v);
        if (onePlatform) slider(x + W / 2 + 2, y, half, "borderlink.board.quiet", 1, 30, 1, quiet, v -> quiet = v);
        y += ROW + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> { save(); onClose(); }).bounds(x, y, W / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(x + W / 2 + 2, y, W / 2 - 2, 20).build());
    }

    private void slider(int x, int y, int w, String key, int min, int max, int step, int value, java.util.function.IntConsumer set) {
        var s = new AbstractSliderButton(x, y, w, 20, Component.translatable(key, value), (value - min) / (double) (max - min)) {
            private int now() { return min + (int) Math.round(value * (max - min) / step) * step; }
            @Override protected void updateMessage() { setMessage(Component.translatable(key, now())); }
            @Override protected void applyValue() { set.accept(now()); }
        };
        s.active = on;
        addRenderableWidget(s);
    }

    private void save() {
        CompoundTag t = new CompoundTag();
        t.putLong("platform", platform);
        t.putBoolean("speech", on);
        t.putInt("volume", volume);
        t.putInt("quiet", quiet);
        ListTag k = new ListTag();
        says.forEach((x, v) -> { if (v) k.add(StringTag.valueOf(x.name())); });
        t.put("says", k);
        BorderLinkNet.CHANNEL.sendToServer(new BoardMessages.Save(pos, t));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, top() - 26, 0xFFFFFF);
        g.drawCenteredString(font, board, width / 2, top() - 14, 0xA0A8B4);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
