package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay;
import io.github.alexpitcher.borderlink.client.OverheadFace;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the overhead indicator's screen: a large status symbol (never colour alone) and a short public word in the governing
 * country's languages. Status colours are the fixed operational ones; the country appears only as a flag and a thin edge so a
 * national colour can never be read as a state.
 */
public final class RenderCheckpointDisplay implements BlockEntityRenderer<BlockEntityCheckpointDisplay> {

    private static final float H = OverheadGeometry.HEIGHT_PX;
    private final Font font;

    public RenderCheckpointDisplay(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    /** Time each further language takes as the secondary line on a lane with three or more languages. */
    private static final long CYCLE_MS = 3500L;

    @Override
    public void render(BlockEntityCheckpointDisplay be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().getValue(BlockCheckpointDisplay.FACING);
        int span = be.getBlockState().getValue(BlockCheckpointDisplay.SPAN);
        final float W = OverheadGeometry.widthPx(span);
        OverheadState state = be.state();
        Look look = be.look();
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360))); // authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.translate(OverheadGeometry.glassX0(span) / 16, OverheadGeometry.GLASS_Y1 / 16, OverheadGeometry.GLASS_Z / 16 + 0.0006F);
        float s = 1F / (16F * OverheadGeometry.PX);
        pose.scale(s, -s, s);
        Matrix4f m = pose.last().pose();

        int full = LightTexture.FULL_BRIGHT;
        OverheadFace.Tile tile = OverheadFace.tile(state);
        // one flat navy panel, one square status tile with a bold pictogram, a bilingual label: no flags, stripes or hairlines
        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        DisplayPlane.rect(px, m, 0, 0, W, H, 0.0F, OverheadFace.panel(look != null ? look.code() : null), full);
        float ts = OverheadFace.tileSize(H), tx0 = OverheadFace.TILE_MARGIN, ty0 = OverheadFace.TILE_MARGIN;
        DisplayPlane.rect(px, m, tx0, ty0, tx0 + ts, ty0 + ts, 0.1F, tile.tile(), full);
        symbol(px, m, state, tx0 + ts * 0.17F, ty0 + ts * 0.17F, ts * 0.66F, tile, full);

        // label: the lane's first language large; the second (or, with three or more, each further one in turn) beneath it, smaller.
        // Both sizes are fixed for the sign so "Open" and "Emergency" are set alike.
        float lx = OverheadFace.labelX(H), lw = OverheadFace.labelWidth(W, H);
        // the governing country's flag at the right-hand end (3:2, as tall as the tile): who this lane is for. Only on a linked lane with a
        // look and only where it fits; the label gives up the width it takes.
        float fh = ts * 0.78F, fw = fh * 1.5F;
        if (look != null && state != OverheadState.UNLINKED && state != OverheadState.AMBIGUOUS && W >= 200F) {
            float fx = W - OverheadFace.TILE_MARGIN - fw, fy = (H - fh) / 2F;
            DisplayPlane.flag(px, m, look.flag(), fx, fy, fw, fh, 0.2F, full);
            lw -= fw + OverheadFace.TILE_MARGIN * 0.9F;
        }
        List<String> primaryWords = OverheadFace.words(k -> word(langs.get(0), k));
        List<String> secondaryWords = new ArrayList<>();
        for (int i = 1; i < langs.size(); i++) { final String code = langs.get(i); secondaryWords.addAll(OverheadFace.words(k -> word(code, k))); }
        OverheadFace.Sizes sz = OverheadFace.sizes(this::width, primaryWords, secondaryWords, lw, H);
        String key = "borderlink.overhead." + state.name().toLowerCase(java.util.Locale.ROOT);
        int sec = OverheadFace.secondaryIndex(langs.size(), System.currentTimeMillis(), CYCLE_MS);
        float lineP = sz.primary() * OverheadFace.LINE, lineS = sz.secondary() * OverheadFace.LINE;
        float total = sec < 0 ? lineP : lineP + OverheadFace.GAP + lineS;
        float y = (H - total) / 2F;
        drawText(pose, buffers, word(langs.get(0), key), lx, y, sz.primary(), OverheadFace.PRIMARY_TEXT);
        if (sec >= 0) drawText(pose, buffers, word(langs.get(sec), key), lx, y + lineP + OverheadFace.GAP, sz.secondary(), OverheadFace.SECONDARY_TEXT);
        pose.popPose();
    }

    private static void poly(VertexConsumer vc, Matrix4f m, float z, int argb, int light, float... p) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        float area = 0;                                                  // the panel plane is culled one-sided: wind like DisplayPlane.rect (negative area)
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; area += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1]; }
        for (int k = 0; k < 4; k++) { int i = area > 0 ? 3 - k : k; vc.vertex(m, p[2 * i], p[2 * i + 1], z).color(r, g, b, a).uv(0.5F, 0.5F).uv2(light).endVertex(); }
    }

    private static void line(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float w, int argb, int light) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy), nx = -dy / len * w / 2F, ny = dx / len * w / 2F;
        poly(vc, m, 0.4F, argb, light, x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny);
    }

    private static void tri(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float x2, float y2, int argb, int light) {
        poly(vc, m, 0.4F, argb, light, x0, y0, x1, y1, x2, y2, x2, y2);
    }

    /** One bold pictogram per public state, drawn from quads in a square of side {@code n} at (x, y), in the tile's glyph colour. */
    private static void symbol(VertexConsumer vc, Matrix4f m, OverheadState st, float x, float y, float n, OverheadFace.Tile tile, int light) {
        float t = n / 8F;                                              // stroke unit
        int c = tile.glyph(), cut = tile.tile();
        switch (st) {
            case AVAILABLE -> {                                        // down arrow
                DisplayPlane.rect(vc, m, x + n / 2 - t * 1.1F, y, x + n / 2 + t * 1.1F, y + n * 0.58F, 0.4F, c, light);
                tri(vc, m, x, y + n * 0.46F, x + n, y + n * 0.46F, x + n / 2, y + n, c, light);
            }
            case CLOSED -> {                                           // cross
                line(vc, m, x + t, y + t, x + n - t, y + n - t, t * 1.9F, c, light);
                line(vc, m, x + n - t, y + t, x + t, y + n - t, t * 1.9F, c, light);
            }
            case IN_USE -> {                                           // hourglass: wait
                DisplayPlane.rect(vc, m, x + t * 0.6F, y, x + n - t * 0.6F, y + t * 1.1F, 0.4F, c, light);
                DisplayPlane.rect(vc, m, x + t * 0.6F, y + n - t * 1.1F, x + n - t * 0.6F, y + n, 0.4F, c, light);
                tri(vc, m, x + t, y + t * 1.3F, x + n - t, y + t * 1.3F, x + n / 2, y + n / 2, c, light);
                tri(vc, m, x + n / 2, y + n / 2, x + t, y + n - t * 1.3F, x + n - t, y + n - t * 1.3F, c, light);
            }
            case EMERGENCY, FAULT -> {                                 // warning triangle (emergency) / diamond (fault) with an exclamation mark
                if (st == OverheadState.EMERGENCY) tri(vc, m, x + n / 2, y, x + n * 1.02F, y + n, x - n * 0.02F, y + n, c, light);
                else poly(vc, m, 0.4F, c, light, x + n / 2, y, x + n, y + n / 2, x + n / 2, y + n, x, y + n / 2);
                DisplayPlane.rect(vc, m, x + n / 2 - t * 0.6F, y + n * 0.3F, x + n / 2 + t * 0.6F, y + n * 0.62F, 0.5F, cut, light);
                DisplayPlane.rect(vc, m, x + n / 2 - t * 0.6F, y + n * 0.7F, x + n / 2 + t * 0.6F, y + n * 0.84F, 0.5F, cut, light);
            }
            case UNLINKED, AMBIGUOUS -> {                              // a broken link: two bars with a gap
                DisplayPlane.rect(vc, m, x, y + n / 2 - t * 0.8F, x + n * 0.38F, y + n / 2 + t * 0.8F, 0.4F, c, light);
                DisplayPlane.rect(vc, m, x + n * 0.62F, y + n / 2 - t * 0.8F, x + n, y + n / 2 + t * 0.8F, 0.4F, c, light);
            }
        }
    }

    private static String word(String lang, String key) {
        return TerminalText.INSTANCE.translate(lang, key, List.of());
    }

    private float width(String text) { return font.width(styled(text)); }

    private static FormattedCharSequence styled(String text) {
        return net.minecraft.network.chat.Component.literal(text).withStyle(net.minecraft.network.chat.Style.EMPTY.withFont(SIGNAGE)).getVisualOrderText();
    }

    /** The bundled signage typeface (assets/borderlink/font/signage.json). */
    public static final net.minecraft.resources.ResourceLocation SIGNAGE = new net.minecraft.resources.ResourceLocation("borderlink", "signage");

    private void drawText(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color) {
        pose.pushPose();
        pose.translate(0, 0, 1.0F);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(styled(text), x / scale, y / scale, color, false,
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
