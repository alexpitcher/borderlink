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
        if (!wall) pose.translate(0, be.getBlockState().getValue(BlockDecorFlag.HEIGHT) - 1, 0);   // the cloth rides the top of the stack
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(texture(flag)));   // lightmap only: the entity render types add vanilla directional shading that dimmed every flag to ~70 % of its true colour
        double time = (Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0) + partialTick + Math.floorMod(be.getBlockPos().hashCode(), 97) * 0.7;
        // The cloth is a small grid whose depth follows a drape: a flag on a staff streams from the hoist with travelling waves that grow
        // towards the fly and a slight sag; a wall flag hangs from its rod in soft vertical pleats that deepen towards the hem.
        // Each quad is shaded from its own slope, so the folds read as folds in any light.
        int cols = wall ? 12 : 20, rows = wall ? 8 : 8;
        for (int i = 0; i < cols; i++) {
            for (int j = 0; j < rows; j++) {
                float ua = (float) i / cols, ub = (float) (i + 1) / cols, va = (float) j / rows, vb = (float) (j + 1) / rows;
                float[] p00 = cloth(wall, ua, va, x0, x1, y0, y1, z, time), p10 = cloth(wall, ub, va, x0, x1, y0, y1, z, time);
                float[] p11 = cloth(wall, ub, vb, x0, x1, y0, y1, z, time), p01 = cloth(wall, ua, vb, x0, x1, y0, y1, z, time);
                // normal from the two diagonals (+z faces the viewer)
                float ax = p11[0] - p00[0], ay = p11[1] - p00[1], az = p11[2] - p00[2], bx = p01[0] - p10[0], by = p01[1] - p10[1], bz = p01[2] - p10[2];
                float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len > 0) { nx /= len; ny /= len; nz /= len; }
                if (nz < 0) { nx = -nx; ny = -ny; nz = -nz; }
                float lit = Math.max(0F, nx * 0.35F + ny * -0.45F + nz * 0.82F);          // key light from upper right, in front
                // flat cloth facing the viewer keeps its exact colour; only the folds darken (never below 72 %), so light blue stays light blue
                int sh = FlagGeometry.shade(lit);
                // front, hoist on the left; the back sits 0.06 px behind so the faces never z-fight
                vert(vc, m, n, p00[0], p00[1], p00[2] + 0.03F, ua, va, light, overlay, 0, 0, 1, sh);
                vert(vc, m, n, p01[0], p01[1], p01[2] + 0.03F, ua, vb, light, overlay, 0, 0, 1, sh);
                vert(vc, m, n, p11[0], p11[1], p11[2] + 0.03F, ub, vb, light, overlay, 0, 0, 1, sh);
                vert(vc, m, n, p10[0], p10[1], p10[2] + 0.03F, ub, va, light, overlay, 0, 0, 1, sh);
                if (!wall) {   // a wall flag has its back against the wall
                    vert(vc, m, n, p10[0], p10[1], p10[2] - 0.03F, 1 - ub, va, light, overlay, 0, 0, -1, sh);
                    vert(vc, m, n, p11[0], p11[1], p11[2] - 0.03F, 1 - ub, vb, light, overlay, 0, 0, -1, sh);
                    vert(vc, m, n, p01[0], p01[1], p01[2] - 0.03F, 1 - ua, vb, light, overlay, 0, 0, -1, sh);
                    vert(vc, m, n, p00[0], p00[1], p00[2] - 0.03F, 1 - ua, va, light, overlay, 0, 0, -1, sh);
                }
            }
        }
        pose.popPose();
    }

    /** Position of the cloth point (u along the fly from the hoist/left, v down from the top edge) in model units. */
    private static float[] cloth(boolean wall, float u, float v, float x0, float x1, float y0, float y1, float z, double time) {
        float x = x0 + (x1 - x0) * u, y = y1 - (y1 - y0) * v, dz;
        if (wall) {
            // pleats: two soft folds across the width, amplitude growing from the rod down to the hem, a trace of sway; the hem lifts a touch at the folds
            float amp = 0.55F + 0.7F * v;
            dz = (float) (Math.sin(u * Math.PI * 4 + v * 0.9 + time * 0.025) * amp);
            y += (float) (Math.sin(u * Math.PI * 4 + time * 0.025) * 0.18 * v);
        } else {
            // streaming flag: waves travel from the hoist, growing with distance, with a gentle gravity sag of the fly end
            float g = u * u;
            dz = (float) ((Math.sin(time * 0.16 - u * 7.0 + v * 1.2) * 0.9 + Math.sin(time * 0.1 - u * 3.3 - v * 0.6) * 0.45) * (0.1 + g) * 1.7);
            y -= g * 1.8F * (0.4F + v * 0.6F);
        }
        return new float[]{x, y, z + dz};
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, int light, int overlay, float nx, float ny, float nz, int sh) {
        vc.vertex(m, x, y, z).color(sh, sh, sh, 255).uv(u, v).uv2(light).endVertex();
    }
}
