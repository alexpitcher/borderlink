package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockDecorFlag;
import io.github.alexpitcher.borderlink.block.BlockEntityDecorFlag;
import io.github.alexpitcher.borderlink.client.FlagGeometry;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.model.FlagRaster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws the cloth of a decorative flag from the governing country's {@link Flag} (rasterised by {@link FlagRaster}, so presets and
 * custom countries use the same path). A flagstaff's cloth ripples gently away from the hoist; a wall flag hangs flat. Lit by the
 * world (not emissive), so night looks like night. A flag outside every country is a plain graphite cloth.
 */
public final class RenderDecorFlag implements BlockEntityRenderer<BlockEntityDecorFlag> {

    private static final int TEX_W = 96, TEX_H = 64;
    private static final Map<Flag, ResourceLocation> TEXTURES = new HashMap<>();
    private static final Flag NEUTRAL = new Flag(Flag.Pattern.HORIZONTAL, java.util.List.of(FlagGeometry.UNASSIGNED));

    public RenderDecorFlag(BlockEntityRendererProvider.Context ctx) {}

    private static ResourceLocation texture(Flag flag) {
        return TEXTURES.computeIfAbsent(flag, f -> {
            NativeImage img = new NativeImage(TEX_W, TEX_H, false);
            int[] px = FlagRaster.raster(f, TEX_W, TEX_H);
            for (int y = 0; y < TEX_H; y++) for (int x = 0; x < TEX_W; x++) {
                int rgb = px[y * TEX_W + x];
                img.setPixelRGBA(x, y, 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF)); // ABGR
            }
            return Minecraft.getInstance().getTextureManager().register("borderlink_flag_" + TEXTURES.size(), new DynamicTexture(img));
        });
    }

    @Override
    public void render(BlockEntityDecorFlag be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockDecorFlag block = (BlockDecorFlag) be.getBlockState().getBlock();
        var facing = be.getBlockState().getValue(BlockDecorFlag.FACING);
        Flag flag = be.look() != null ? be.look().flag() : NEUTRAL;
        boolean wall = block.isWall();
        float x0 = wall ? FlagGeometry.WALL_X0 : FlagGeometry.POLE_X0, x1 = wall ? FlagGeometry.WALL_X1 : FlagGeometry.POLE_X1;
        float y0 = wall ? FlagGeometry.WALL_Y0 : FlagGeometry.POLE_Y0, y1 = wall ? FlagGeometry.WALL_Y1 : FlagGeometry.POLE_Y1;
        float z = wall ? FlagGeometry.WALL_Z : FlagGeometry.POLE_Z;

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));   // authored for FACING=SOUTH
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture(flag)));
        double time = (Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0) + partialTick;
        int slices = wall ? 10 : 16;
        for (int i = 0; i < slices; i++) {
            float a = (float) i / slices, b = (float) (i + 1) / slices;
            float za = wall ? pleat(a, time, z) : wave(a, time, z), zb = wall ? pleat(b, time, z) : wave(b, time, z);
            // cloth shading from the fold slope, so the surface reads as fabric rather than a plank
            int sh = Math.round(255 * Math.max(0.74F, Math.min(1F, 1F - (zb - za) * 0.9F)));
            float xa = x0 + (x1 - x0) * a, xb = x0 + (x1 - x0) * b;
            // front (read from the south, +z): hoist on the left. The two faces sit 0.06 px apart so they never z-fight.
            za += 0.03F; zb += 0.03F;
            vert(vc, m, n, xa, y1, za, a, 0, light, overlay, 0, 0, 1, sh);
            vert(vc, m, n, xa, y0, za, a, 1, light, overlay, 0, 0, 1, sh);
            vert(vc, m, n, xb, y0, zb, b, 1, light, overlay, 0, 0, 1, sh);
            vert(vc, m, n, xb, y1, zb, b, 0, light, overlay, 0, 0, 1, sh);
            // back: the mirror image, as on real cloth (a wall flag has its back against the wall)
            if (!wall) {
                za -= 0.06F; zb -= 0.06F;
                vert(vc, m, n, xb, y1, zb, 1 - b, 0, light, overlay, 0, 0, -1, sh);
                vert(vc, m, n, xb, y0, zb, 1 - b, 1, light, overlay, 0, 0, -1, sh);
                vert(vc, m, n, xa, y0, za, 1 - a, 1, light, overlay, 0, 0, -1, sh);
                vert(vc, m, n, xa, y1, za, 1 - a, 0, light, overlay, 0, 0, -1, sh);
            }
        }
        pose.popPose();
    }

    /** Ripple that grows from the hoist (u=0, fixed) to the fly. */
    private static float wave(float u, double time, float z) {
        return z + (float) (Math.sin(time * 0.18 - u * 6.0) * 0.55 * u + Math.sin(time * 0.11 - u * 3.1) * 0.25 * u);
    }

    /** A wall flag hangs from its rod in two soft pleats that sway very slightly. */
    private static float pleat(float u, double time, float z) {
        return z + (float) (Math.sin(u * Math.PI * 4 + time * 0.03) * 0.42);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, int light, int overlay, float nx, float ny, float nz, int sh) {
        vc.vertex(m, x, y, z).color(sh, sh, sh, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
