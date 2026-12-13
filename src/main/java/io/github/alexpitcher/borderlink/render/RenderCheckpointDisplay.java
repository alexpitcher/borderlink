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
            case AVAILABLE -> new Face(ReaderDisplay.ARROW_DOWN, ReaderDisplay.GREEN, false);
            case IN_USE -> new Face(ReaderDisplay.PERSON, ReaderDisplay.AMBER, false);
            case CLOSED -> new Face(ReaderDisplay.CROSS, ReaderDisplay.RED, false);
            case EMERGENCY -> new Face(ReaderDisplay.EXCLAIM, ReaderDisplay.RED, false);
            case FAULT -> new Face(ReaderDisplay.BAN, ReaderDisplay.AMBER, false);
            case UNLINKED, AMBIGUOUS -> new Face(ReaderDisplay.UNAVAILABLE, 0x9AA5AB, false);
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
        // flat dark panel; the status colour is carried by the symbol and a short accent bar, never by a wash over the whole face
        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        DisplayPlane.rect(px, m, 0, 0, W, H, 0.0F, 0xFF080B0F, light0);
        DisplayPlane.rect(px, m, 0, 0, 3F, H, 0.1F, 0xFF000000 | rgb, light0);

        // symbol block (left): bold geometric status symbols (arrow, cross, hourglass, warning, slash), never colour alone
        float size = H * 0.62F, ix = H * 0.2F, iy = (H - size) / 2F;
        symbol(px, m, state, ix, iy, size, 0xFF000000 | rgb, light0);

        // words: the lane's first language large, a second one small beneath it; further languages take turns on the second line
        String key = "borderlink.overhead." + state.name().toLowerCase(java.util.Locale.ROOT);
        float tx = ix + size + H * 0.17F, tw = W - tx - H * 0.14F;
        // one large word at a time: the lane's languages take their turn in the configured order (a row of dots shows which)
        int n = Math.max(1, langs.size());
        int cur = n == 1 ? 0 : (int) ((System.currentTimeMillis() / 3500L) % n);
        String shown = word(langs.get(cur), key);
        float sc1 = Math.min(H * 0.58F / CAP, tw / Math.max(1F, width(shown)));
        drawText(pose, buffers, shown, tx, (H - sc1 * LINE) / 2F - (n > 1 ? H * 0.06F : 0F), sc1, 0xFFFFFFFF);
        if (n > 1) for (int i = 0; i < Math.min(n, 4); i++) {
            DisplayPlane.rect(px, m, tx + i * 8F, H - 11F, tx + i * 8F + 5F, H - 7.5F, 0.4F, i == cur ? 0xFFE6EDF2 : 0xFF3A4650, light0);
        }

        // national branding is deliberately small and last: a flag chip and a hairline in the national colour
        if (look != null) {
            DisplayPlane.flag(px, m, look.flag(), W - 22F, H - 14.5F, 15F, 10F, 0.35F, light0);
            DisplayPlane.rect(px, m, 3F, H - 1.5F, W, H, 0.3F, 0xFF000000 | look.colour(), light0);
        }
        pose.popPose();
    }

    /** Barlow at the provider size: cap height and line box in panel pixels at text scale 1 (measured on screen). */
    private static final float CAP = 7.7F, LINE = 11F;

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

    /** One bold symbol per public state, drawn from quads in a square of side {@code n} at (x, y). */
    private static void symbol(VertexConsumer vc, Matrix4f m, OverheadState st, float x, float y, float n, int c, int light) {
        float t = n / 8F;                                              // stroke unit
        switch (st) {
            case AVAILABLE -> {                                        // down arrow
                DisplayPlane.rect(vc, m, x + n / 2 - t, y, x + n / 2 + t, y + n * 0.58F, 0.4F, c, light);
                tri(vc, m, x, y + n * 0.5F, x + n, y + n * 0.5F, x + n / 2, y + n, c, light);
            }
            case CLOSED -> {                                           // cross
                line(vc, m, x + t, y + t, x + n - t, y + n - t, t * 1.7F, c, light);
                line(vc, m, x + n - t, y + t, x + t, y + n - t, t * 1.7F, c, light);
            }
            case IN_USE -> {                                           // hourglass
                DisplayPlane.rect(vc, m, x + t, y, x + n - t, y + t * 0.9F, 0.4F, c, light);
                DisplayPlane.rect(vc, m, x + t, y + n - t * 0.9F, x + n - t, y + n, 0.4F, c, light);
                tri(vc, m, x + t, y + t, x + n - t, y + t, x + n / 2, y + n / 2, c, light);
                tri(vc, m, x + n / 2, y + n / 2, x + t, y + n - t, x + n - t, y + n - t, c, light);
            }
            case EMERGENCY, FAULT -> {                                 // warning triangle (emergency) / diamond (fault) with an exclamation mark
                if (st == OverheadState.EMERGENCY) tri(vc, m, x + n / 2, y, x + n, y + n, x, y + n, c, light);
                else poly(vc, m, 0.4F, c, light, x + n / 2, y, x + n, y + n / 2, x + n / 2, y + n, x, y + n / 2);
                int dark = 0xFF080B0F;
                DisplayPlane.rect(vc, m, x + n / 2 - t * 0.55F, y + n * 0.32F, x + n / 2 + t * 0.55F, y + n * 0.64F, 0.5F, dark, light);
                DisplayPlane.rect(vc, m, x + n / 2 - t * 0.55F, y + n * 0.72F, x + n / 2 + t * 0.55F, y + n * 0.84F, 0.5F, dark, light);
            }
            case UNLINKED, AMBIGUOUS -> {                              // a broken dash
                DisplayPlane.rect(vc, m, x, y + n / 2 - t * 0.6F, x + n * 0.4F, y + n / 2 + t * 0.6F, 0.4F, c, light);
                DisplayPlane.rect(vc, m, x + n * 0.6F, y + n / 2 - t * 0.6F, x + n, y + n / 2 + t * 0.6F, 0.4F, c, light);
            }
        }
    }

    private static String word(String lang, String key) {
        return TerminalText.INSTANCE.translate(lang, key, List.of()).toUpperCase(java.util.Locale.ROOT);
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
