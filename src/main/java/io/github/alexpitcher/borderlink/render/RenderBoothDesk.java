package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The lit rim of a booth desk's document tray, in the colour of the moment: cyan while the booth is open, brightening and breathing when
 * someone steps up to the window, amber while the officer inspects, then green or red as the stamp shows the decision. Dark when no officer
 * is at the desk. Presentation only: it reads the officer's synchronised animation state, never a decision of its own.
 */
public final class RenderBoothDesk implements BlockEntityRenderer<BlockEntityBoothDesk> {

    private static final int CYAN = 0x58D6E8;
    /** The tray's rim strips and front lip, in the desk's own frame (authored FACING = NORTH, the passenger side at z = 0), 1/16 block units. */
    private static final float[][] STRIPS = {
            {4.0F, -1.6F, 4.2F, 4.6F},     // left rim
            {11.8F, -1.6F, 12.0F, 4.6F},   // right rim
            {4.0F, -1.8F, 12.0F, -1.6F},   // front lip
    };
    private static final float Y = 14.33F;

    public RenderBoothDesk(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BlockEntityBoothDesk be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        Vec3 post = be.post();
        List<ImmigrationOfficer> officers = be.getLevel().getEntitiesOfClass(ImmigrationOfficer.class, new AABB(post, post).inflate(0.6, 1.0, 0.6));
        if (officers.isEmpty()) return;   // nobody to hand the passport to: the tray stays dark
        ImmigrationOfficer o = officers.get(0);
        long now = System.currentTimeMillis();
        int rgb;
        float bright;
        if (o.inspecting()) {
            Choreography.Verdict v = o.frame(partialTick).marked() ? o.verdict() : Choreography.Verdict.PENDING;
            rgb = v == Choreography.Verdict.APPROVED ? GateLed.GREEN : v == Choreography.Verdict.REFUSED ? GateLed.RED : GateLed.AMBER;
            bright = v == Choreography.Verdict.PENDING ? GateLed.pulse(now) : 1F;
        } else {
            rgb = CYAN;
            bright = someoneAtTheWindow(be) ? 0.75F + 0.25F * (float) Math.sin(now / 1000.0 * Math.PI * 2 / 1.2) : 0.55F;
        }
        int argb = 0xFF000000 | scale(rgb, bright);

        Direction facing = be.getBlockState().getValue(BlockBoothDesk.FACING);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));   // authored for FACING = NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1F / 16F, 1F / 16F, 1F / 16F);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        for (float[] s : STRIPS) top(vc, m, s[0], s[1], s[2], s[3], argb);
        pose.popPose();
    }

    /** Someone stands in front of the window, close enough to hand over a passport. */
    private static boolean someoneAtTheWindow(BlockEntityBoothDesk be) {
        Direction side = be.getBlockState().getValue(BlockBoothDesk.FACING);
        Vec3 front = Vec3.atCenterOf(be.getBlockPos()).add(side.getStepX() * 1.2, 0, side.getStepZ() * 1.2);
        for (Player p : be.getLevel().players()) if (!p.isSpectator() && p.position().distanceToSqr(front.x, p.getY(), front.z) < 1.6 * 1.6) return true;
        return false;
    }

    private static int scale(int rgb, float k) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * k)), g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * k)), b = Math.min(255, Math.round((rgb & 0xFF) * k));
        return (r << 16) | (g << 8) | b;
    }

    /** A flat strip facing up, drawn both ways round so it shows whatever the culling. */
    private static void top(VertexConsumer vc, Matrix4f m, float x0, float z0, float x1, float z1, int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF, l = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x0, Y, z0).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x0, Y, z1).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x1, Y, z1).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x1, Y, z0).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x1, Y, z0).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x1, Y, z1).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x0, Y, z1).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
        vc.vertex(m, x0, Y, z0).color(r, g, b, a).uv(0.5F, 0.5F).uv2(l).endVertex();
    }
}
