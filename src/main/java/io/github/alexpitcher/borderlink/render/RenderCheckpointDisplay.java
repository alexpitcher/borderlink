package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay;
import io.github.alexpitcher.borderlink.client.OverheadGeometry;
import io.github.alexpitcher.borderlink.client.ReaderDisplay;
import io.github.alexpitcher.borderlink.client.TerminalText;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws the overhead indicator's screen: a large status symbol (never colour alone) and a short public word in the governing
 * country's languages. Status colours are the fixed operational ones; the country appears only as a flag and a thin edge so a
 * national colour can never be read as a state.
 */
public final class RenderCheckpointDisplay implements BlockEntityRenderer<BlockEntityCheckpointDisplay> {

    private static final float W = OverheadGeometry.WIDTH_PX, H = OverheadGeometry.HEIGHT_PX;
    private final Font font;

    public RenderCheckpointDisplay(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    /** Symbol cell, status colour (RGB), whether the symbol is the arrow pointing down (the lane is open to enter). */
    public record Face(int icon, int rgb, boolean down) {}

    public static Face face(OverheadState s) {
        return switch (s) {
            case AVAILABLE -> new Face(ReaderDisplay.ARROW_UP, ReaderDisplay.GREEN, true);
            case IN_USE -> new Face(ReaderDisplay.PERSON, ReaderDisplay.AMBER, false);
            case CLOSED -> new Face(ReaderDisplay.CROSS, ReaderDisplay.RED, false);
            case EMERGENCY -> new Face(ReaderDisplay.EXCLAIM, ReaderDisplay.RED, false);
            case FAULT -> new Face(ReaderDisplay.BAN, ReaderDisplay.AMBER, false);
            case UNLINKED, AMBIGUOUS -> new Face(ReaderDisplay.WARNING, 0x9AA5AB, false);
        };
    }

    @Override
    public void render(BlockEntityCheckpointDisplay be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().getValue(BlockCheckpointDisplay.FACING);
        OverheadState state = be.state();
        Look look = be.look();
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();
        Face face = face(state);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360))); // authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.translate(OverheadGeometry.GLASS_X0 / 16, OverheadGeometry.GLASS_Y1 / 16, OverheadGeometry.GLASS_Z / 16 + 0.0006F);
        float s = 1F / (16F * OverheadGeometry.PX);
        pose.scale(s, -s, s);
        Matrix4f m = pose.last().pose();

        int light0 = LightTexture.FULL_BRIGHT;
        int rgb = face.rgb();
        boolean pulse = state == OverheadState.IN_USE;
        int washA = pulse ? 0x10 + (int) (0x10 * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 250.0))) : 0x16;
        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        DisplayPlane.rect(px, m, 0, 0, W, H, 0.0F, (rgb & 0xFFFFFF) | (washA << 24), light0);
        DisplayPlane.rect(px, m, 0, 0, W, 10F, 0.2F, 0xB0000000, light0);
        DisplayPlane.rect(px, m, 0, 10F, W, 11F, 0.3F, 0xFF000000 | rgb, light0);
        if (look != null) {
            float fw = 14, fh = 9;
            DisplayPlane.flag(px, m, look.flag(), 3, 0.5F, fw, fh - 0.4F, 0.35F, light0);
            DisplayPlane.rect(px, m, 0, H - 1.4F, W, H, 0.3F, 0xFF000000 | look.colour(), light0);
            String code = look.code();
            drawText(pose, buffers, code, 3 + fw + 3, 1.6F, 0.75F, 0xFFC8D2D8);
        }

        // symbol: the icon cell, flipped vertically for the "go ahead" arrow so it points down at the lane
        VertexConsumer ic = buffers.getBuffer(RenderType.text(RenderGateReader.ICONS));
        float size = 40, ix = 4, iy = 18;
        int cell = face.icon();
        float u0 = (cell % 4) / 4F, u1 = u0 + 0.25F, v0 = (cell / 4) / 3F, v1 = v0 + 1F / 3;
        if (face.down()) { float t = v0; v0 = v1; v1 = t; }
        quad(ic, m, ix, iy, ix + size, iy + size, 0.5F, u0, v0, u1, v1, 0xFF000000 | rgb, light0);

        // public word per language: the first language large, the others smaller
        String key = "borderlink.overhead." + state.name().toLowerCase(java.util.Locale.ROOT);
        float tx = ix + size + 5, tw = W - tx - 3;
        float y = 22;
        for (int i = 0; i < langs.size() && i < 3; i++) {
            String text = TerminalText.INSTANCE.translate(langs.get(i), key, List.of());
            float sc = i == 0 ? 1.0F : 0.7F;
            sc = Math.min(sc, tw / Math.max(1, font.width(text)));
            drawText(pose, buffers, text, tx, y, sc, i == 0 ? 0xFFFFFFFF : 0xFFAEBBC4);
            y += 11 * (i == 0 ? 1.0F : 0.75F);
        }
        pose.popPose();
    }

    private void drawText(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color) {
        pose.pushPose();
        pose.translate(0, 0, 1.0F);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(FormattedCharSequence.forward(text, net.minecraft.network.chat.Style.EMPTY), x / scale, y / scale, color, false,
                pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z,
                             float u0, float v0, float u1, float v1, int argb, int light) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(u0, v0).uv2(light).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(u0, v1).uv2(light).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(u1, v1).uv2(light).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(u1, v0).uv2(light).endVertex();
    }
}
