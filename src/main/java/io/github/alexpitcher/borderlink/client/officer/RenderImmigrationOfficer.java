package io.github.alexpitcher.borderlink.client.officer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.client.officer.OfficerPath.Vec;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import io.github.alexpitcher.borderlink.item.PassportLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the officer and, while an inspection runs, the cosmetic passport it handles: carried from the passenger's hand to the counter
 * and on to the officer's hand, opened, paged through, stamped with the lane's verdict, closed and handed back. All of it is a pure
 * function of the entity's synced inspection data and the game clock ({@link ImmigrationOfficer#frame}); nothing is decided here.
 *
 * <p>Geometry (officer faces the passenger; the desk centre is 0.75 in front of it): the counter edge is 0.4 beyond the desk centre,
 * the officer's hand/pad 0.15 short of it. The passport lies flat; its "page space" has +x to the officer's right and -z away from him.
 */
public final class RenderImmigrationOfficer extends MobRenderer<ImmigrationOfficer, OfficerModel> {

    private static final ResourceLocation TEXTURE = new ResourceLocation(Init.MOD_ID, "textures/entity/immigration_officer.png");
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");
    /** The administrator-chosen appearances (same uniform, a different face): index 0 is {@link #TEXTURE}. */
    private static final ResourceLocation[] VARIANTS = java.util.stream.IntStream.range(0, io.github.alexpitcher.borderlink.core.booth.BoothSettings.APPEARANCES)
            .mapToObj(i -> i == 0 ? TEXTURE : new ResourceLocation(Init.MOD_ID, "textures/entity/immigration_officer_" + i + ".png")).toArray(ResourceLocation[]::new);

    private static final float SCALE = 0.9375F;
    private static final double DESK = 0.75, COUNTER_EDGE = 0.4, HAND_BACK = 0.15, COUNTER_Y = 0.93, HAND_Y = 0.97;
    /** Page size in blocks (about 5x7 model pixels at the item's scale), and the thickness of the stacked flat layers. */
    private static final float HALF_W = 0.30F, HALF_D = 0.21F, LAYER = 0.004F;

    private static final int CREAM = 0xF0E8D0, FLAP = 0xE4DCC2, INK = 0x3C3846, PHOTO = 0x96969C, GREEN = 0x2EAA54, RED = 0xC8302F, WHITE_RGB = 0xFFFFFF;

    public RenderImmigrationOfficer(EntityRendererProvider.Context context) {
        super(context, new OfficerModel(context.bakeLayer(OfficerModel.LAYER)), 0.4F);
    }

    @Override
    public ResourceLocation getTextureLocation(ImmigrationOfficer officer) {
        int a = officer.appearance();
        return a <= 0 || a >= VARIANTS.length ? TEXTURE : VARIANTS[a];
    }

    @Override
    protected void scale(ImmigrationOfficer officer, PoseStack pose, float partialTick) { pose.scale(SCALE, SCALE, SCALE); }

    @Override
    public void render(ImmigrationOfficer officer, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Choreography.Frame frame = officer.frame(partialTick);
        model.frame = frame;
        super.render(officer, yaw, partialTick, pose, buffers, light);
        if (frame.visible()) renderProxy(officer, frame, partialTick, pose, buffers, light);
    }

    private void renderProxy(ImmigrationOfficer officer, Choreography.Frame f, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack proxy = officer.proxy();
        Minecraft mc = Minecraft.getInstance();
        if (proxy.isEmpty() || mc.level == null) return;
        Entity passenger = mc.level.getEntity(officer.passengerId());
        if (passenger == null) return;

        // The pose stack is at the officer's interpolated feet, so everything below is relative to them.
        double ox = Mth.lerp(partialTick, officer.xo, officer.getX()), oy = Mth.lerp(partialTick, officer.yo, officer.getY()), oz = Mth.lerp(partialTick, officer.zo, officer.getZ());
        float bodyYaw = Mth.rotLerp(partialTick, officer.yBodyRotO, officer.yBodyRot);
        double fx = -Mth.sin(bodyYaw * Mth.DEG_TO_RAD), fz = Mth.cos(bodyYaw * Mth.DEG_TO_RAD);

        float py = passenger.getViewYRot(partialTick);
        double lx = -Mth.sin(py * Mth.DEG_TO_RAD), lz = Mth.cos(py * Mth.DEG_TO_RAD);
        Vec3 eye = passenger.getEyePosition(partialTick);
        Vec s = new Vec(eye.x + lx * 0.35 - ox, eye.y - 0.45 - oy, eye.z + lz * 0.35 - oz);
        Vec c = new Vec(fx * (DESK + COUNTER_EDGE), COUNTER_Y, fz * (DESK + COUNTER_EDGE));
        Vec h = new Vec(fx * (DESK - HAND_BACK), HAND_Y, fz * (DESK - HAND_BACK));
        Vec p = OfficerPath.at(f.carry(), s, c, h);

        int lit = lightAt(mc, ox + p.x(), oy + p.y(), oz + p.z(), light);
        pose.pushPose();
        pose.translate(p.x(), p.y(), p.z());
        pose.mulPose(Axis.YP.rotationDegrees(180F - bodyYaw));   // page space: +x to the officer's right, -z away from him

        if (f.pages() > 0.15F) {
            renderOpen(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE)), PassportLook.of(proxy).cover(), f, officer.verdict(), lit);
        } else {
            pose.translate(0, 0.02, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-90F));          // cover up, top edge away from the officer
            mc.getItemRenderer().renderStatic(proxy, ItemDisplayContext.GROUND, lit, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        }
        pose.popPose();
    }

    /** The lightmap at the passport: the brighter of the officer's own light and the open air just above it (the desk block itself is dark). */
    private static int lightAt(Minecraft mc, double x, double y, double z, int fallback) {
        int here = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, y + 1.0, z));
        return LightTexture.pack(Math.max(LightTexture.block(fallback), LightTexture.block(here)), Math.max(LightTexture.sky(fallback), LightTexture.sky(here)));
    }

    // ---------------------------------------------------------------------------------------------------- the open passport

    private void renderOpen(PoseStack pose, VertexConsumer vc, int cover, Choreography.Frame f, Choreography.Verdict verdict, int light) {
        float open = Mth.clamp(f.pages(), 0F, 1F);
        pose.scale(open, 1F, 1F);                                  // the booklet opens from the spine outwards
        float y = 0F;
        rect(pose, vc, -HALF_W - 0.015F, -HALF_D - 0.015F, HALF_W + 0.015F, HALF_D + 0.015F, y, cover, light);   // cover seen behind the pages
        y += LAYER;
        rect(pose, vc, -HALF_W, -HALF_D, -0.004F, HALF_D, y, CREAM, light);
        rect(pose, vc, 0.004F, -HALF_D, HALF_W, HALF_D, y, CREAM, light);
        rect(pose, vc, -0.004F, -HALF_D, 0.004F, HALF_D, y, FLAP, light);   // the gutter
        y += LAYER;

        // data page (left): photo and ink lines
        rect(pose, vc, -0.27F, -0.16F, -0.14F, -0.01F, y, PHOTO, light);
        for (int i = 0; i < 4; i++) rect(pose, vc, -0.115F, -0.16F + i * 0.04F, -0.115F + 0.15F - (i % 2) * 0.04F, -0.145F + i * 0.04F, y, INK, light);
        for (int i = 0; i < 3; i++) rect(pose, vc, -0.27F, 0.04F + i * 0.05F, -0.03F - (i * 0.05F) % 0.1F, 0.055F + i * 0.05F, y, INK, light);
        // visa page (right): faint ruled lines
        for (int i = 0; i < 5; i++) rect(pose, vc, 0.04F, -0.17F + i * 0.075F, 0.26F, -0.163F + i * 0.075F, y, FLAP, light);

        if (f.flip() > 0F) {
            float a = f.flip() * Mth.PI;                           // one leaf swinging over the spine from the right page to the left
            float ex = HALF_W * Mth.cos(a), ey = y + 0.001F + HALF_W * Mth.sin(a);
            quad(pose, vc, 0F, y + 0.001F, -HALF_D, ex, ey, -HALF_D, ex, ey, HALF_D, 0F, y + 0.001F, HALF_D, FLAP, light);
        }

        if (f.marked() && verdict != Choreography.Verdict.PENDING) {
            y += LAYER;
            pose.pushPose();
            pose.translate(0.15F, 0F, 0.06F);
            pose.mulPose(Axis.YP.rotationDegrees(-9F));
            stamp(pose, vc, y + 0.001F, verdict == Choreography.Verdict.APPROVED, light);
            pose.popPose();
        }
    }

    /** A rounded square (a plus of two rectangles) with a white check or cross. */
    private void stamp(PoseStack pose, VertexConsumer vc, float y, boolean approved, int light) {
        float r = 0.075F, cut = 0.02F;
        int colour = approved ? GREEN : RED;
        rect(pose, vc, -r + cut, -r, r - cut, r, y, colour, light);
        rect(pose, vc, -r, -r + cut, r, r - cut, y, colour, light);
        float z = y + 0.0015F;
        if (approved) {
            bar(pose, vc, -0.042F, 0.002F, -0.012F, 0.038F, 0.014F, z, light);
            bar(pose, vc, -0.012F, 0.038F, 0.045F, -0.04F, 0.014F, z, light);
        } else {
            bar(pose, vc, -0.04F, -0.04F, 0.04F, 0.04F, 0.014F, z, light);
            bar(pose, vc, -0.04F, 0.04F, 0.04F, -0.04F, 0.014F, z, light);
        }
    }

    /** A white line from (x0,z0) to (x1,z1) of the given thickness, as a flat quad. */
    private static void bar(PoseStack pose, VertexConsumer vc, float x0, float z0, float x1, float z1, float width, float y, int light) {
        float dx = x1 - x0, dz = z1 - z0, len = Mth.sqrt(dx * dx + dz * dz);
        float nx = -dz / len * width / 2F, nz = dx / len * width / 2F;
        quad(pose, vc, x0 + nx, y, z0 + nz, x1 + nx, y, z1 + nz, x1 - nx, y, z1 - nz, x0 - nx, y, z0 - nz, WHITE_RGB, light);
    }

    private static void rect(PoseStack pose, VertexConsumer vc, float x0, float z0, float x1, float z1, float y, int rgb, int light) {
        quad(pose, vc, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, rgb, light);
    }

    /** One flat-coloured, upward-facing quad (vertex order of the entity cutout format); the white texture takes the vertex colour. */
    private static void quad(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, int rgb, int light) {
        var last = pose.last();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        float[][] v = {{x0, y0, z0}, {x1, y1, z1}, {x2, y2, z2}, {x3, y3, z3}};
        for (float[] p : v) {
            vc.vertex(last.pose(), p[0], p[1], p[2]).color(r, g, b, 255).uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(last.normal(), 0, 1, 0).endVertex();
        }
    }
}
