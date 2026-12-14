package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityLight;
import io.github.alexpitcher.borderlink.block.BlockSecurityCeilingLight;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * Draws the security light's diffuser: the one emissive surface of the fixture. Idle it is a neutral white ceiling light; while its server-synced red
 * window runs the whole diffuser is red and flashes bright/dim on the shared game-time clock (default one cycle a second). It is drawn at full light, so
 * it is bright with and without a shader pack; any coloured light or bloom around it is the shader's doing, vanilla lighting does not colour the room.
 * The diffuser rectangle matches the model's recess, see {@link #X0}..{@link #Z1}.
 */
public final class RenderSecurityLight implements BlockEntityRenderer<BlockEntitySecurityLight> {

    /** The diffuser window in 1/16 block, authored for FACING=NORTH under the ceiling: x 2.5..13.5, z 5.5..10.5, plane at y 14.5 (matches the model). */
    public static final float X0 = 2.5F, X1 = 13.5F, Z0 = 5.5F, Z1 = 10.5F, Y = 14.5F;

    private static final int WHITE = 0xF2F5FA, RED = 0xFF2A22;

    public RenderSecurityLight(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BlockEntitySecurityLight be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        long now = be.getLevel().getGameTime();
        boolean red = be.red(now);
        int rgb = red ? RED : WHITE;
        float k = !red ? 1F : be.bright(io.github.alexpitcher.borderlink.client.AnimationClock.now(partialTick)) ? 1F : 0.28F;   // dim red, never fully off, so the fixture still reads as lit
        Direction facing = be.getBlockState().getValue(BlockSecurityCeilingLight.FACING);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));   // authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        int r = (int) (((rgb >> 16) & 0xFF) * k), g = (int) (((rgb >> 8) & 0xFF) * k), b = (int) ((rgb & 0xFF) * k);
        int l = LightTexture.FULL_BRIGHT;
        // facing down: counter-clockwise seen from below
        vc.vertex(m, X0, Y, Z0).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, X1, Y, Z0).color(r, g, b, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, X1, Y, Z1).color(r, g, b, 255).uv(1, 1).uv2(l).endVertex();
        vc.vertex(m, X0, Y, Z1).color(r, g, b, 255).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, X0, Y, Z1).color(r, g, b, 255).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, X1, Y, Z1).color(r, g, b, 255).uv(1, 1).uv2(l).endVertex();
        vc.vertex(m, X1, Y, Z0).color(r, g, b, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, X0, Y, Z0).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();   // both windings: visible from below whatever the winding convention
        pose.popPose();
    }
}
