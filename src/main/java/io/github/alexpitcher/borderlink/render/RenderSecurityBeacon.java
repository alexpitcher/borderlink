package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityBeacon;
import io.github.alexpitcher.borderlink.block.BlockSecurityBeacon;
import io.github.alexpitcher.borderlink.client.AnimationClock;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * Draws the security beacon's lens: dark (lit only by the world's light, so it reads as an unlit red lens) until the bound lane or checkpoint has an incident, then
 * bright red flashing bright/dim on the server-derived phase, drawn at full light so it is visible with and without a shader pack. The lens rectangle matches the
 * model's recess, see {@link #X0}..{@link #Z}.
 */
public final class RenderSecurityBeacon implements BlockEntityRenderer<BlockEntitySecurityBeacon> {

    /** The lens window in 1/16 block, authored for FACING=NORTH (front at z=0, mounted at z=16): x 5..11, y 8.5..12, plane z 11.6 (matches the model). */
    public static final float X0 = 5F, X1 = 11F, Y0 = 8.5F, Y1 = 12F, Z = 11.6F;

    private static final int DARK = 0x4A0F12, RED = 0xFF2A22;

    public RenderSecurityBeacon(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BlockEntitySecurityBeacon be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        boolean red = be.red(be.getLevel().getGameTime());
        float k = !red ? 1F : be.bright(AnimationClock.now(partialTick)) ? 1F : 0.28F;
        int rgb = red ? RED : DARK;
        int l = red ? LightTexture.FULL_BRIGHT : light;
        Direction facing = be.getBlockState().getValue(BlockSecurityBeacon.FACING);

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        switch (facing) {   // the same turns the blockstate applies to the model (authored for NORTH)
            case SOUTH -> pose.mulPose(Axis.YP.rotationDegrees(-180));
            case EAST -> pose.mulPose(Axis.YP.rotationDegrees(-90));
            case WEST -> pose.mulPose(Axis.YP.rotationDegrees(-270));
            case UP -> pose.mulPose(Axis.XP.rotationDegrees(-270));
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(-90));
            default -> { }
        }
        pose.translate(-0.5, -0.5, -0.5);
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        int r = (int) (((rgb >> 16) & 0xFF) * k), g = (int) (((rgb >> 8) & 0xFF) * k), b = (int) ((rgb & 0xFF) * k);
        vc.vertex(m, X0, Y0, Z).color(r, g, b, 255).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, X1, Y0, Z).color(r, g, b, 255).uv(1, 1).uv2(l).endVertex();
        vc.vertex(m, X1, Y1, Z).color(r, g, b, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, X0, Y1, Z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, X0, Y1, Z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, X1, Y1, Z).color(r, g, b, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, X1, Y0, Z).color(r, g, b, 255).uv(1, 1).uv2(l).endVertex();
        vc.vertex(m, X0, Y0, Z).color(r, g, b, 255).uv(0, 1).uv2(l).endVertex();   // both windings: visible whatever the winding convention
        pose.popPose();
    }
}
