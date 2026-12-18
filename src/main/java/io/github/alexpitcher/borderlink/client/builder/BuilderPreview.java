package io.github.alexpitcher.borderlink.client.builder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Shows, before anything is placed, where a checkpoint would stand and which way it would run: doors, reader and indicator outlined
 * where they would go, the chamber in green, red where something is in the way, and a one-line reason. It runs the same survey the
 * server runs (without the permission check, which only the server can make), so a green preview is not a promise of authority.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class BuilderPreview {

    private BuilderPreview() {}

    private static ItemStack held(Minecraft mc) {
        if (mc.player == null) return ItemStack.EMPTY;
        if (mc.player.getMainHandItem().getItem() instanceof ItemCheckpointBuilder) return mc.player.getMainHandItem();
        return mc.player.getOffhandItem().getItem() instanceof ItemCheckpointBuilder ? mc.player.getOffhandItem() : ItemStack.EMPTY;
    }

    private static CheckpointPrefab.Survey survey(Minecraft mc, ItemStack stack) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || mc.level == null || mc.player == null) return null;
        BlockPos anchor = CheckpointPrefab.anchorOf(mc.level, hit);
        return CheckpointPrefab.survey(mc.level, anchor, mc.player.getDirection(), ItemCheckpointBuilder.spec(stack), null);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.END || mc.player == null || mc.screen != null || mc.player.tickCount % 4 != 0) return;
        ItemStack stack = held(mc);
        if (stack.isEmpty()) return;
        if (!mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && mc.level != null
                && io.github.alexpitcher.borderlink.admin.EquipmentInspector.isInspectable(mc.level, hit.getBlockPos())) {
            Component blockName = mc.level.getBlockState(hit.getBlockPos()).getBlock().getName();
            mc.gui.setOverlayMessage(Component.translatable("borderlink.builder.preview.inspect", blockName), false);
            return;
        }
        CheckpointPrefab.Survey s = survey(mc, stack);
        if (s == null) return;
        Component what = ItemCheckpointBuilder.summary(s.spec());
        Component status = s.ok() ? Component.translatable("borderlink.builder.preview.ok")
                : Component.translatable("borderlink.builder.problem." + s.issues().get(0).problem().code, s.issues().get(0).pos().getX(),
                        s.issues().get(0).pos().getY(), s.issues().get(0).pos().getZ(), s.issues().get(0).detail());
        mc.gui.setOverlayMessage(Component.empty().append(what).append(" - ").append(status), false);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        ItemStack stack = held(mc);
        if (stack.isEmpty()) return;
        if (mc.player != null && !mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && mc.level != null
                && io.github.alexpitcher.borderlink.admin.EquipmentInspector.isInspectable(mc.level, hit.getBlockPos())) {
            return;
        }
        CheckpointPrefab.Survey s = survey(mc, stack);
        if (s == null) return;
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (var p : CheckpointPlan.chamber(s.spec())) {
            BlockPos pos = CheckpointPrefab.pos(s.anchor(), s.facing(), s.spec(), p);
            boolean bad = s.issues().stream().anyMatch(i -> i.pos().equals(pos));
            box(pose, lines, new AABB(pos).deflate(0.12).setMaxY(pos.getY() + 2).inflate(0, 0, 0), bad ? 1f : 0.2f, bad ? 0.2f : 0.9f, 0.3f);
        }
        for (CheckpointPrefab.Cell c : s.cells()) {
            float[] col = colour(c);
            AABB b = new AABB(c.pos());
            if (c.piece().kind() == CheckpointPlan.Kind.PARTITION) b = b.deflate(0.3, 0, 0.3).setMaxY(c.pos().getY() + 1.5);
            else if (c.piece().kind() == CheckpointPlan.Kind.CANOPY) b = b.deflate(0.05, 0, 0.05).setMaxY(c.pos().getY() + 0.2);
            else if (c.piece().kind() != CheckpointPlan.Kind.DISPLAY) b = b.deflate(0.05).setMaxY(c.pos().getY() + 1.5);
            box(pose, lines, b, col[0], col[1], col[2]);
        }
        // the direction of travel: a line from the entry line to the exit line along the lane's first column
        var first = CheckpointPrefab.pos(s.anchor(), s.facing(), s.spec(), new CheckpointPlan.Piece(CheckpointPlan.Kind.DOOR, 0, 1, 0));
        var last = CheckpointPrefab.pos(s.anchor(), s.facing(), s.spec(), new CheckpointPlan.Piece(CheckpointPlan.Kind.DOOR, s.spec().depth() + 1, 1, 0));
        var m = pose.last();
        lines.vertex(m.pose(), first.getX() + 0.5f, first.getY() + 0.02f, first.getZ() + 0.5f).color(1f, 1f, 1f, 1f).normal(m.normal(), 0, 1, 0).endVertex();
        lines.vertex(m.pose(), last.getX() + 0.5f, last.getY() + 0.02f, last.getZ() + 0.5f).color(1f, 1f, 1f, 1f).normal(m.normal(), 0, 1, 0).endVertex();
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static float[] colour(CheckpointPrefab.Cell c) {
        if (!c.ok()) return c.optional() ? new float[]{0.45f, 0.45f, 0.45f} : new float[]{1f, 0.2f, 0.2f};
        return switch (c.piece().kind()) {
            case READER -> new float[]{1f, 0.75f, 0.2f};
            case DISPLAY -> new float[]{0.7f, 0.4f, 1f};
            case PARTITION -> new float[]{0.7f, 0.85f, 1f};
            default -> new float[]{0.3f, 0.8f, 1f};
        };
    }

    private static void box(PoseStack pose, VertexConsumer lines, AABB b, float r, float g, float bl) {
        LevelRenderer.renderLineBox(pose, lines, b, r, g, bl, 1f);
    }
}
