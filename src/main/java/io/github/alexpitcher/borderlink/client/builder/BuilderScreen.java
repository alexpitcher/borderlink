package io.github.alexpitcher.borderlink.client.builder;

import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The checkpoint builder's lane chooser: standard or accessible, which layout, how long, which side the reader stands on. Each button
 * asks the server to change the held item; the labels follow the item, so what is shown is what the server holds.
 */
public final class BuilderScreen extends Screen {

    private Button variant, layout, mirror, staffed;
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
        int w = 200, x = (width - w) / 2, y = height / 2 - 62;
        variant = addRenderableWidget(Button.builder(Component.empty(), b -> send("variant")).bounds(x, y, w, 20).build());
        layout = addRenderableWidget(Button.builder(Component.empty(), b -> send("layout")).bounds(x, y + 24, w, 20).build());
        shorter = addRenderableWidget(Button.builder(Component.literal("-"), b -> send("depth_down")).bounds(x, y + 48, 40, 20).build());
        longer = addRenderableWidget(Button.builder(Component.literal("+"), b -> send("depth_up")).bounds(x + w - 40, y + 48, 40, 20).build());
        mirror = addRenderableWidget(Button.builder(Component.empty(), b -> send("mirror")).bounds(x, y + 72, w, 20).build());
        staffed = addRenderableWidget(Button.builder(Component.empty(), b -> send("staffed")).bounds(x, y + 96, w, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x, y + 124, w, 20).build());
        refresh();
    }

    private void refresh() {
        ItemStack stack = held();
        if (stack.isEmpty()) { onClose(); return; }
        CheckpointPlan.Spec s = ItemCheckpointBuilder.spec(stack);
        variant.setMessage(Component.translatable("borderlink.builder.button.variant", Component.translatable("borderlink.builder.variant." + s.variant().name().toLowerCase())));
        layout.setMessage(Component.translatable("borderlink.builder.button.layout", Component.translatable("borderlink.builder.layout." + s.layout().name().toLowerCase())));
        mirror.setMessage(Component.translatable("borderlink.builder.button.side", Component.translatable(s.mirror() ? "borderlink.builder.side.left" : "borderlink.builder.side.right")));
        staffed.setMessage(Component.translatable("borderlink.builder.button.staffed", Component.translatable(s.hasDesk() ? "options.on" : "options.off")));
        staffed.active = s.layout() == CheckpointPlan.Layout.CHAMBER && s.variant() == CheckpointPlan.Variant.STANDARD;
        shorter.active = s.depth() > CheckpointPlan.MIN_DEPTH;
        longer.active = s.depth() < CheckpointPlan.MAX_DEPTH;
    }

    @Override
    public void tick() { refresh(); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
        int x = width / 2, y = height / 2 - 62;
        g.drawCenteredString(font, title, x, y - 26, 0xFFFFFF);
        ItemStack stack = held();
        if (!stack.isEmpty()) g.drawCenteredString(font, Component.translatable("borderlink.builder.length", ItemCheckpointBuilder.spec(stack).depth()), x, y + 54, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("borderlink.builder.help"), x, y + 150, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
