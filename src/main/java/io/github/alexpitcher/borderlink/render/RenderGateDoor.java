package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPart;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.GateStyle;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a gate door cell's glass leaves, lit indicators and national accent stripe, for every {@link GateStyle}. Leaves are baked
 * models cut from the same Blockbench scene as the static housing; each swings about a hinge inside its housing, driven only by
 * the synchronised {@code PHASE}, so every client animates the same server-authoritative state.
 *
 * <p>The wide gate's leaf is a two-panel bi-fold: panel {@code a} swings about the outer hinge into the housing, panel {@code b}
 * folds back against it about the free end of {@code a}, so a leaf that spans a whole cell fits a 12 px deep housing and the
 * motion stays continuous and phase-driven.
 */
public final class RenderGateDoor implements BlockEntityRenderer<BlockEntityGateDoor> {

    public static final List<ResourceLocation> MODELS = allModels();

    private static List<ResourceLocation> allModels() {
        List<ResourceLocation> l = new ArrayList<>();
        for (GateStyle s : GateStyle.values()) for (String m : s.rendererModels()) l.add(model(m));
        return List.copyOf(l);
    }

    private static ResourceLocation model(String name) {
        return new ResourceLocation(Init.MOD_ID, "block/" + name);
    }

    private static final ResourceLocation PIXEL = new ResourceLocation(Init.MOD_ID, "textures/screen/pixel.png");
    private static final float HINGE_Z = (float) (GateStyle.LEAF_Z / 16);

    public RenderGateDoor(BlockEntityRendererProvider.Context ctx) {}

    private static int doorTicks() {
        try {
            return BorderLinkConfig.timings().doorTicks();
        } catch (RuntimeException notLoaded) { // server config not synced yet: default length
            return 10;
        }
    }

    /** Pure: the rotation of leaf panel a and, for a bi-fold, of panel b relative to a, in degrees, for an open fraction (see class doc). */
    public static float[] foldAngles(DoorPart part, float open) {
        float angle = 90F * open;
        // left leaf swings towards +z (rotation about +y by -angle); the right one mirrors it. b folds back by twice a's angle.
        float sign = part == DoorPart.RIGHT ? 1F : -1F;
        return new float[]{sign * angle, -2F * sign * angle};
    }

    @Override
    public void render(BlockEntityGateDoor be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        if (level == null) return;
        var state = be.getBlockState();
        if (!(state.getBlock() instanceof BlockGateDoor door)) return;
        GateStyle style = door.style();
        DoorPart part = door.part(state);
        DoorPhase phase = state.getValue(BlockGateDoor.PHASE);
        Direction facing = state.getValue(BlockGateDoor.FACING);
        float open = be.progress(phase, level.getGameTime() + partialTick, doorTicks());

        var mm = Minecraft.getInstance().getModelManager();
        var renderer = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        String stateName = phase == DoorPhase.OPEN ? "open" : phase == DoorPhase.CLOSED ? "closed" : "moving";
        BakedModel lit = style == GateStyle.BOOTH ? null : mm.getModel(model(indicatorModel(style, part, stateName)));

        pose.pushPose();
        // Models are authored for FACING=NORTH; the blockstate rotates them clockwise by this many degrees.
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));
        pose.translate(-0.5, 0, -0.5);

        var glass = buffers.getBuffer(Sheets.translucentCullBlockSheet());
        if (style == GateStyle.WIDE) {
            wideLeaf(pose, glass, renderer, mm, part, open, light);
        } else {
            String p = style == GateStyle.STANDARD ? "gate_leaf_" : style.modelPrefix() + "_leaf_";
            leaf(pose, glass, renderer, mm.getModel(model(p + "l")), (float) style.hingeLeftX() / 16, -90F * open, light);
            leaf(pose, glass, renderer, mm.getModel(model(p + "r")), (float) style.hingeRightX() / 16, 90F * open, light);
        }

        // Indicators are emissive: full brightness regardless of the surrounding light.
        if (lit != null) {
            renderer.renderModel(pose.last(), buffers.getBuffer(Sheets.solidBlockSheet()), null, lit, 1F, 1F, 1F,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        } else {
            ledStrips(pose, buffers, be.led(), phase);
            if (be.isExit()) noEntrySign(pose, buffers);
        }

        if (be.accent() >= 0) accentStripes(pose, buffers, style, part, be.accent(), light);
        pose.popPose();
    }

    /**
     * The booth's status LED: a slim, flush, emissive strip in the dark channel on each pier's front and back, with a faint halo. Colour and pulse
     * come from {@link GateLed} (green passage, amber occupied/processing with a gentle pulse while the passport is checked, red closed/refused).
     */
    private static void ledStrips(PoseStack pose, MultiBufferSource buffers, int mode, DoorPhase phase) {
        GateLed.Colour c = GateLed.colour(mode, phase);
        float k = c.pulse() ? GateLed.pulse(System.currentTimeMillis()) : 1F;
        int rgb = c.rgb();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        pose.pushPose();
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        for (boolean mirror : new boolean[]{false, true}) {
            for (boolean front : new boolean[]{true, false}) {
                float z = front ? 15.285F : 0.715F, zh = front ? 15.272F : 0.728F;
                strip(vc, m, mirror, 0.45F, 1.55F, 6.4F, 21.1F, zh, rgb, (int) (46 * k));      // halo
                strip(vc, m, mirror, 0.85F, 1.15F, 7.0F, 20.5F, z, rgb, (int) (255 * k));       // core
            }
        }
        pose.popPose();
    }

    /**
     * The exit line's rear-facing sign, on two slim posts over the pier caps, high enough to clear a player's head (1.875 blocks): a red no-entry disc with a
     * white bar on a dark plate, facing back towards anyone who walks the lane the wrong way. Models are authored with the traveller arriving from +z, so the
     * far side of the exit (the side the sign faces) is -z. The entrance-facing overhead display is a separate block and keeps showing the lane's real state.
     */
    private static void noEntrySign(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        pose.pushPose();
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        int dark = 0xFF1B2024, steel = 0xFF8C959B, red = 0xFFE0242B, white = 0xFFF4F6F7, full = LightTexture.FULL_BRIGHT;
        // posts (on the caps, 24..30 px), then the plate (30..37.5 px) 0.7 px thick at the far (-z) face
        box(vc, m, 1.0F, 24F, 1.0F, 1.8F, 30F, 1.8F, steel, LightTexture.pack(15, 15));
        box(vc, m, 14.2F, 24F, 1.0F, 15.0F, 30F, 1.8F, steel, LightTexture.pack(15, 15));
        box(vc, m, 0.5F, 30F, 0.55F, 15.5F, 37.5F, 1.25F, dark, LightTexture.pack(15, 15));
        float cx = 8F, cy = 33.75F, r = 3.1F, z = 0.53F;
        int n = 20;
        for (int i = 0; i < n; i++) {                       // the disc as a fan of thin triangles-as-quads (both windings)
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            float x0 = cx + (float) Math.cos(a0) * r, y0 = cy + (float) Math.sin(a0) * r, x1 = cx + (float) Math.cos(a1) * r, y1 = cy + (float) Math.sin(a1) * r;
            for (int side = 0; side < 2; side++) {
                vc.vertex(m, cx, cy, z).color(red).uv(0, 0).uv2(full).endVertex();
                vc.vertex(m, side == 0 ? x0 : x1, side == 0 ? y0 : y1, z).color(red).uv(0, 0).uv2(full).endVertex();
                vc.vertex(m, side == 0 ? x1 : x0, side == 0 ? y1 : y0, z).color(red).uv(0, 0).uv2(full).endVertex();
                vc.vertex(m, cx, cy, z).color(red).uv(0, 0).uv2(full).endVertex();
            }
        }
        float zz = z - 0.02F;
        for (int side = 0; side < 2; side++) {
            float xa = side == 0 ? cx - 2.4F : cx + 2.4F, xb = side == 0 ? cx + 2.4F : cx - 2.4F;
            vc.vertex(m, xa, cy - 0.7F, zz).color(white).uv(0, 0).uv2(full).endVertex();
            vc.vertex(m, xa, cy + 0.7F, zz).color(white).uv(0, 0).uv2(full).endVertex();
            vc.vertex(m, xb, cy + 0.7F, zz).color(white).uv(0, 0).uv2(full).endVertex();
            vc.vertex(m, xb, cy - 0.7F, zz).color(white).uv(0, 0).uv2(full).endVertex();
        }
        pose.popPose();
    }

    /** A flat-coloured box (all six faces, both windings are unnecessary: faces are emitted outward). */
    private static void box(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
        float[][] f = {
                {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0}, {x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1},
                {x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0}, {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1},
                {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0}, {x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1}};
        for (float[] q : f) for (int k = 0; k < 4; k++) vc.vertex(m, q[k * 3], q[k * 3 + 1], q[k * 3 + 2]).color(argb).uv(0, 0).uv2(light).endVertex();
    }

    private static void strip(VertexConsumer vc, Matrix4f m, boolean mirror, float x0, float x1, float y0, float y1, float z, int rgb, int a) {
        float a0 = mirror ? 16 - x1 : x0, a1 = mirror ? 16 - x0 : x1;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF, l = LightTexture.FULL_BRIGHT;
        for (int side = 0; side < 2; side++) {   // both windings: visible from either side of the face
            float xa = side == 0 ? a0 : a1, xb = side == 0 ? a1 : a0;
            vc.vertex(m, xa, y0, z).color(r, g, b, a).uv(0, 0).uv2(l).endVertex();
            vc.vertex(m, xa, y1, z).color(r, g, b, a).uv(0, 1).uv2(l).endVertex();
            vc.vertex(m, xb, y1, z).color(r, g, b, a).uv(1, 1).uv2(l).endVertex();
            vc.vertex(m, xb, y0, z).color(r, g, b, a).uv(1, 0).uv2(l).endVertex();
        }
    }

    private static String indicatorModel(GateStyle style, DoorPart part, String state) {
        return switch (style) {
            case STANDARD -> "gate_indicator_" + state;
            case WIDE -> "gate_wide_" + (part == DoorPart.RIGHT ? "r" : "l") + "_indicator_" + state;
            default -> style.modelPrefix() + "_indicator_" + state;
        };
    }

    private static void leaf(PoseStack pose, VertexConsumer glass, net.minecraft.client.renderer.block.ModelBlockRenderer renderer, BakedModel m,
                             float hingeX, float degrees, int light) {
        pose.pushPose();
        pose.translate(hingeX, 0, HINGE_Z);
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
        pose.translate(-hingeX, 0, -HINGE_Z);
        renderer.renderModel(pose.last(), glass, null, m, 1F, 1F, 1F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    private static void wideLeaf(PoseStack pose, VertexConsumer glass, net.minecraft.client.renderer.block.ModelBlockRenderer renderer,
                                 net.minecraft.client.resources.model.ModelManager mm, DoorPart part, float open, int light) {
        boolean right = part == DoorPart.RIGHT;
        String side = right ? "r" : "l";
        float[] a = foldAngles(part, open);
        float hingeX = (float) (right ? GateStyle.WIDE.hingeRightX() : GateStyle.WIDE.hingeLeftX()) / 16;
        float jointX = (float) GateStyle.WIDE_JOINT_X / 16;
        pose.pushPose();
        pose.translate(hingeX, 0, HINGE_Z);
        pose.mulPose(Axis.YP.rotationDegrees(a[0]));
        pose.translate(-hingeX, 0, -HINGE_Z);
        renderer.renderModel(pose.last(), glass, null, mm.getModel(model("gate_wide_leaf_" + side + "_a")), 1F, 1F, 1F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.translate(jointX, 0, HINGE_Z);
        pose.mulPose(Axis.YP.rotationDegrees(a[1]));
        pose.translate(-jointX, 0, -HINGE_Z);
        renderer.renderModel(pose.last(), glass, null, mm.getModel(model("gate_wide_leaf_" + side + "_b")), 1F, 1F, 1F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    /** The country's restrained accent on the housing ribs: flat, lit like the block (never emissive), so it can't be mistaken for a status lamp. */
    private static void accentStripes(PoseStack pose, MultiBufferSource buffers, GateStyle style, DoorPart part, int rgb, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.text(PIXEL));
        Matrix4f m = pose.last().pose();
        double[] s = style.accentStripe();
        boolean left = part != DoorPart.RIGHT, right = part != DoorPart.LEFT;
        for (int side = 0; side < 2; side++) {
            if (side == 0 && !left || side == 1 && !right) continue;
            float x0 = (float) (side == 0 ? s[0] : 16 - s[1]) / 16, x1 = (float) (side == 0 ? s[1] : 16 - s[0]) / 16;
            float y0 = (float) s[2] / 16, y1 = (float) s[3] / 16;
            quadBothSides(vc, m, x0, y0, x1, y1, (float) s[4] / 16 + 0.0005F, true, rgb, light);
            quadBothSides(vc, m, x0, y0, x1, y1, (float) s[5] / 16 - 0.0005F, false, rgb, light);
        }
    }

    private static void quadBothSides(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, boolean facingSouth, int rgb, int light) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float[][] xy = facingSouth ? new float[][]{{x1, y0}, {x1, y1}, {x0, y1}, {x0, y0}} : new float[][]{{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (float[] p : xy) vc.vertex(m, p[0], p[1], z).color(r, g, b, 255).uv(0, 0).uv2(light).endVertex();
        for (int i = 3; i >= 0; i--) vc.vertex(m, xy[i][0], xy[i][1], z).color(r, g, b, 255).uv(0, 0).uv2(light).endVertex(); // the back of the quad too
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
