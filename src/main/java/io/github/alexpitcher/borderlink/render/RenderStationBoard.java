package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockEntityStationBoard;
import io.github.alexpitcher.borderlink.block.BlockStationBoard;
import io.github.alexpitcher.borderlink.client.board.BoardTextures;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** The rim and the lit screen of a station board; the casing is the block model. The screen is one flat picture (see {@link BoardTextures}). */
public final class RenderStationBoard implements BlockEntityRenderer<BlockEntityStationBoard> {

    private static final ResourceLocation WHITE = new ResourceLocation("textures/misc/white.png");
    private static final float U = 1 / 16F;

    public RenderStationBoard(BlockEntityRendererProvider.Context ctx) {}

    /** Text shader (lit by itself, with fog), smooth filtering and mipmaps. Opaque: there is nothing behind it to blend or fight with. */
    private static final class Screen extends RenderStateShard {
        private Screen() { super("borderlink_board", () -> {}, () -> {}); }

        static final Function<ResourceLocation, RenderType> TYPE = Util.memoize(id -> RenderType.create("borderlink_station_board",
                DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 256, false, false,
                RenderType.CompositeState.builder().setShaderState(RENDERTYPE_TEXT_SHADER).setTextureState(new TextureStateShard(id, true, true))
                        .setTransparencyState(NO_TRANSPARENCY).setLightmapState(LIGHTMAP).createCompositeState(false)));
    }

    @Override
    public void render(BlockEntityStationBoard be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || !(be.getBlockState().getBlock() instanceof BlockStationBoard)) return;
        BoardStyle s = be.style();
        int front = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(s.blocksHigh / 2).relative(BlockStationBoard.across(be.facing()), s.blocksWide / 2).relative(be.facing()));
        pose.pushPose();
        // From here x runs to the viewer's right, y up and z towards the viewer; the origin is the board's lower left corner at the wall.
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.facing().toYRot()));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(U, U, U);
        float depth = (float) BoardStyle.CASE_DEPTH, rim = (float) BoardStyle.RIM;
        double[] r = s.screen();
        float x0 = (float) r[0], y0 = (float) r[1], x1 = (float) r[2], y1 = (float) r[3];

        VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        box(solid, pose, x0 - rim, y1, depth, x1 + rim, y1 + rim, depth + rim, front);
        box(solid, pose, x0 - rim, y0 - rim, depth, x1 + rim, y0, depth + rim, front);
        box(solid, pose, x0 - rim, y0, depth, x0, y1, depth + rim, front);
        box(solid, pose, x1, y0, depth, x1 + rim, y1, depth + rim, front);

        Vec3 cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        ResourceLocation picture = BoardTextures.of(be, cam.distanceTo(be.centre()));
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(Screen.TYPE.apply(picture == null ? WHITE : picture));
        int c = picture == null ? 12 : 255;
        float z = depth + 0.1F;
        int lit = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x0, y1, z).color(c, c, c, 255).uv(0, 0).uv2(lit).endVertex();
        vc.vertex(m, x0, y0, z).color(c, c, c, 255).uv(0, 1).uv2(lit).endVertex();
        vc.vertex(m, x1, y0, z).color(c, c, c, 255).uv(1, 1).uv2(lit).endVertex();
        vc.vertex(m, x1, y1, z).color(c, c, c, 255).uv(1, 0).uv2(lit).endVertex();
        pose.popPose();
    }

    private static void box(VertexConsumer vc, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1, int light) {
        quad(vc, pose, light, 0, 0, 1, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
        quad(vc, pose, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(vc, pose, light, 0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
        quad(vc, pose, light, -1, 0, 0, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
        quad(vc, pose, light, 1, 0, 0, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
    }

    private static void quad(VertexConsumer vc, PoseStack pose, int light, float nx, float ny, float nz, float... p) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        for (int i = 0; i < 12; i += 3)
            vc.vertex(m, p[i], p[i + 1], p[i + 2]).color(106, 114, 125, 255).uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    @Override
    public int getViewDistance() { return 160; }
}
