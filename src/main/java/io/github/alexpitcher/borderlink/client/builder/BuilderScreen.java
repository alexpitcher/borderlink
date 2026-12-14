package io.github.alexpitcher.borderlink.client.builder;

import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * The checkpoint builder's e-gate and staffed booth chooser. Each button
 * asks the server to change the held item; the labels follow the item, so what is shown is what the server holds.
 */
public final class BuilderScreen extends Screen {

    private Button gate, booth, variant, layout, mirror;
    private Button shorter, longer;

    private BuilderScreen() { super(Component.translatable("borderlink.builder.title")); }

    public static void open() { Minecraft.getInstance().setScreen(new BuilderScreen()); }

    static ItemStack held() {
        var p = Minecraft.getInstance().player;
        if (p == null) return ItemStack.EMPTY;
        if (p.getMainHandItem().getItem() instanceof ItemCheckpointBuilder) return p.getMainHandItem();
        return p.getOffhandItem().getItem() instanceof ItemCheckpointBuilder ? p.getOffhandItem() : ItemStack.EMPTY;
    }

    private static void send(String op) { BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.BuilderRequestMessage(op)); }

    @Override
    protected void init() {
        int w = 256, x = (width - w) / 2, y = height / 2 - 78;
        gate = addRenderableWidget(Button.builder(Component.empty(), b -> send("egate")).bounds(x, y, 126, 20).build());
        booth = addRenderableWidget(Button.builder(Component.empty(), b -> send("booth")).bounds(x + 130, y, 126, 20).build());
        variant = addRenderableWidget(Button.builder(Component.empty(), b -> send("variant")).bounds(x, y + 28, w, 20).build());
        layout = addRenderableWidget(Button.builder(Component.empty(), b -> send("layout")).bounds(x, y + 52, w, 20).build());
        shorter = addRenderableWidget(Button.builder(Component.literal("-"), b -> send("depth_down")).bounds(x, y + 76, 34, 20).build());
        longer = addRenderableWidget(Button.builder(Component.literal("+"), b -> send("depth_up")).bounds(x + w - 34, y + 76, 34, 20).build());
        mirror = addRenderableWidget(Button.builder(Component.empty(), b -> send("mirror")).bounds(x, y + 100, w, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x, y + 128, w, 20).build());
        refresh();
    }

    private static void choice(Button button, String key, boolean selected) {
        button.active = !selected;
        Component name = Component.translatable(key);
        button.setMessage(selected ? Component.literal("✔ ").append(name).withStyle(ChatFormatting.GREEN) : name);
    }

    private void refresh() {
        ItemStack stack = held();
        if (stack.isEmpty()) { onClose(); return; }
        CheckpointPlan.Spec s = ItemCheckpointBuilder.spec(stack);
        choice(gate, "borderlink.builder.egate", !s.hasDesk());
        choice(booth, "borderlink.builder.booth", s.hasDesk());
        variant.visible = layout.visible = !s.hasDesk();
        variant.setMessage(Component.translatable("borderlink.builder.button.variant", Component.translatable("borderlink.builder.variant." + s.variant().name().toLowerCase(Locale.ROOT))));
        layout.setMessage(Component.translatable("borderlink.builder.button.layout", Component.translatable("borderlink.builder.layout." + s.layout().name().toLowerCase(Locale.ROOT))));
        mirror.setMessage(Component.translatable(s.hasDesk() ? "borderlink.builder.button.booth_side" : "borderlink.builder.button.side", ItemCheckpointBuilder.side(s)));
        shorter.active = s.depth() > (s.hasDesk() ? CheckpointPlan.STAFFED_MIN_DEPTH : CheckpointPlan.MIN_DEPTH);
        longer.active = s.depth() < CheckpointPlan.MAX_DEPTH;
    }

    @Override
    public void tick() { refresh(); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
        int x = width / 2, y = gate.getY();
        g.drawCenteredString(font, title, x, y - 21, 0xFFFFFF);
        if (!variant.visible) {
            g.drawCenteredString(font, Component.translatable("borderlink.builder.booth.contents"), x, y + 40, 0xFFFFFF);
            g.drawCenteredString(font, Component.translatable("borderlink.builder.booth.layout"), x, y + 56, 0xCCCCCC);
        }
        ItemStack stack = held();
        if (!stack.isEmpty()) g.drawCenteredString(font, Component.translatable("borderlink.builder.length", ItemCheckpointBuilder.spec(stack).depth()), x, y + 82, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("borderlink.builder.help"), x, y + 158, 0xCCCCCC);
        g.drawCenteredString(font, Component.translatable("borderlink.builder.place"), x, y + 169, 0xCCCCCC);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
