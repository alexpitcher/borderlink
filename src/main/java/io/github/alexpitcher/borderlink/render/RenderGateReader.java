package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.ReaderDisplay;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import io.github.alexpitcher.borderlink.client.TerminalText;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the pedestal's live display on the recessed, tilted glass of the reader model: a header with the checkpoint
 * name, a state icon and concise text in every configured language (default French, then English), plus the status
 * lamp. State is never conveyed by colour alone: every colour comes with an icon and wording.
 *
 * <p>Geometry comes from {@link ReaderGeometry}, which {@code AssetValidationTest} checks against the model JSON.
 */
public final class RenderGateReader implements BlockEntityRenderer<BlockEntityGateReader> {

    static final ResourceLocation ICONS = new ResourceLocation(Init.MOD_ID, "textures/screen/icons.png");
    static final ResourceLocation PIXEL = new ResourceLocation(Init.MOD_ID, "textures/screen/pixel.png");

    private static final float W = ReaderGeometry.WIDTH_PX;
    private static final float H = ReaderGeometry.HEIGHT_PX;

    private final Font font;

    public RenderGateReader(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    @Override
    public void render(BlockEntityGateReader be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().getValue(BlockGateReader.FACING);
        ReaderDisplay.View view = ReaderDisplay.classify(be.displayKey(), be.displayPhase());
        Look look = be.displayLook();
        // The governing country's languages (French-first for a French gate); an ungoverned gate uses the server's default.
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360))); // model is authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.translate(ReaderGeometry.PIVOT_X / 16, ReaderGeometry.PIVOT_Y / 16, ReaderGeometry.PIVOT_Z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(ReaderGeometry.TILT));

        // status lamp on the camera bar (lit regardless of ambient light)
        pose.pushPose();
        pose.translate(0, 0, (ReaderGeometry.LAMP_Z - ReaderGeometry.PIVOT_Z) / 16);
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        VertexConsumer px = buffers.getBuffer(RenderType.text(PIXEL));
        rect(px, pose.last().pose(), ReaderGeometry.LAMP_X0 - ReaderGeometry.PIVOT_X, ReaderGeometry.LAMP_Y1 - ReaderGeometry.PIVOT_Y,
                ReaderGeometry.LAMP_X1 - ReaderGeometry.PIVOT_X, ReaderGeometry.LAMP_Y0 - ReaderGeometry.PIVOT_Y, 0, view.lamp(), 0xFF);
        pose.popPose();

        pose.popPose();
        drawDeck(be, facing, pose, buffers);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));
        pose.translate(-0.5, 0, -0.5);
        pose.translate(ReaderGeometry.PIVOT_X / 16, ReaderGeometry.PIVOT_Y / 16, ReaderGeometry.PIVOT_Z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(ReaderGeometry.TILT));

        // the display plane: origin at the glass's top-left corner, units = font pixels, y down, z towards the viewer
        pose.translate((ReaderGeometry.GLASS_X0 - ReaderGeometry.PIVOT_X) / 16, (ReaderGeometry.GLASS_Y1 - ReaderGeometry.PIVOT_Y) / 16,
                (ReaderGeometry.GLASS_Z - ReaderGeometry.PIVOT_Z) / 16 + 0.0006F);
        float s = 1F / (16F * ReaderGeometry.PX);
        pose.scale(s, -s, s);
        Matrix4f m = pose.last().pose();

        int accent = view.accent();
        px = buffers.getBuffer(RenderType.text(PIXEL));
        rect(px, m, 0, 0, W, H, 0.0F, (accent & 0xFFFFFF) | 0x12000000, LightTexture.FULL_BRIGHT);          // faint state wash
        rect(px, m, 0, 0, W, 9.5F, 0.2F, 0xB0000000, LightTexture.FULL_BRIGHT);                              // header band
        rect(px, m, 0, 9.5F, W, 10.5F, 0.3F, accent | 0xFF000000, LightTexture.FULL_BRIGHT);               // accent rule

        VertexConsumer ic = buffers.getBuffer(RenderType.text(ICONS));
        float iconSize = 25;
        int cell = view.icon();
        float u0 = (cell % 4) / 4F, v0 = (cell / 4) / 4F;
        quad(ic, m, 3, 14.5F, 3 + iconSize, 14.5F + iconSize, 0.5F, u0, v0, u0 + 0.25F, v0 + 1F / 4, accent | 0xFF000000, LightTexture.FULL_BRIGHT);

        // header: checkpoint display name, or the generic header in the first language
        String header = be.displayTitle().isEmpty()
                ? TerminalText.INSTANCE.translate(langs.get(0), "borderlink.display.header", List.of()) : be.displayTitle();
        float headerW = W - 6;
        if (look != null) {                                                                                   // the governing country: flag + colour rule
            px = buffers.getBuffer(RenderType.text(PIXEL));   // switching render types ended the previous batch: take a fresh consumer
            float fw = 14, fh = 9;
            DisplayPlane.flag(px, m, look.flag(), W - 3 - fw, 0.2F, fw, fh - 0.4F, 0.35F, LightTexture.FULL_BRIGHT);
            rect(px, m, 0, H - 1.6F, W, H, 0.3F, 0xFF000000 | look.colour(), LightTexture.FULL_BRIGHT);        // national colour edge
            headerW = W - 6 - fw - 2;
        }
        float hs = Math.max(0.5F, Math.min(0.75F, headerW / Math.max(1, font.width(header))));       // whole route name if it fits at >= half size
        drawFitted(pose, buffers, font.plainSubstrByWidth(header, (int) (headerW / hs)), 3, 1.6F + (0.75F - hs) * 4F, headerW, hs, 0xFFC8D2D8, 1.0F);

        // body text
        float tx = 3 + iconSize + 4, tw = W - tx - 3, ty = 13.5F, th = H - ty - 2;
        drawBody(pose, buffers, view, langs, be, tx, ty, tw, th);
        pose.popPose();
    }

    /**
     * The scan deck's light, from the same synced state as the screen: pulsing cyan when ready, an amber sweep while checking,
     * steady green/red for the outcome, flashing red in an emergency, dim red when closed. Fixed status colours only.
     */
    private void drawDeck(BlockEntityGateReader be, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        ReaderDisplay.Deck deck = ReaderDisplay.deck(be.displayKey(), be.displayPhase());
        double t = System.currentTimeMillis() / 1000.0;
        float a = switch (deck.mode()) {
            case IDLE_PULSE -> (float) (0.35 + 0.25 * Math.sin(t * 2.4));
            case SWEEP, STEADY -> 0.75F;
            case FLASH -> Math.sin(t * 8) > 0 ? 0.9F : 0.15F;
            case DIM -> 0.22F;
        };
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1F / 16, 1F / 16, 1F / 16);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(PIXEL));
        float y = ReaderGeometry.DECK_Y + 0.02F;
        float x0 = ReaderGeometry.DECK_X0, x1 = ReaderGeometry.DECK_X1, z0 = ReaderGeometry.DECK_Z0, z1 = ReaderGeometry.DECK_Z1;
        int rgb = deck.rgb() & 0xFFFFFF;
        if (deck.mode() == ReaderDisplay.DeckMode.SWEEP) {                    // a bright band travelling across the pad
            float p = (float) ((t * 1.6) % 1.0), w = (z1 - z0) * 0.22F;
            float bz = z0 + p * (z1 - z0 - w);
            flat(vc, m, x0, z0, x1, z1, y, (rgb) | (0x30 << 24));
            flat(vc, m, x0, bz, x1, bz + w, y + 0.01F, rgb | (0xE0 << 24));
        } else {
            flat(vc, m, x0, z0, x1, z1, y, rgb | ((int) (a * 255) << 24));
        }
        pose.popPose();
    }

    /** A horizontal quad facing up at height y in model units (corner order chosen so the face is front-facing from above). */
    private static void flat(VertexConsumer vc, Matrix4f m, float x0, float z0, float x1, float z1, float y, int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int l = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x0, y, z0).color(r, g, b, a).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x0, y, z1).color(r, g, b, a).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, x1, y, z1).color(r, g, b, a).uv(1, 1).uv2(l).endVertex();
        vc.vertex(m, x1, y, z0).color(r, g, b, a).uv(1, 0).uv2(l).endVertex();
    }

    private void drawBody(PoseStack pose, MultiBufferSource buffers, ReaderDisplay.View view, List<String> langs, BlockEntityGateReader be,
                          float x, float y, float w, float h) {
        // one block of paragraphs per language, first language emphasised; shrink uniformly until everything fits
        List<List<String>> blocks = new ArrayList<>();
        for (String code : langs) {
            List<String> paras = new ArrayList<>();
            if (view.denial()) paras.add(TerminalText.INSTANCE.translate(code, "borderlink.display.denied", List.of()));
            paras.add(TerminalText.INSTANCE.translate(code, view.displayKey(), be.displayArgs()));
            blocks.add(paras);
        }
        float scale = 1F;
        List<Line> lines = null;
        for (; scale >= 0.45F; scale -= 0.05F) {
            if (!wordsFit(blocks, w, scale)) continue; // never break a word across lines
            lines = layout(blocks, w, scale);
            if (height(lines) <= h) break;
        }
        if (lines == null) lines = layout(blocks, w, 0.45F);
        float total = height(lines);
        float cy = y + Math.max(0, (h - total) / 2);
        for (Line l : lines) {
            cy += l.gapBefore;
            drawFitted(pose, buffers, l.text, x, cy, w, l.scale, l.color, 1.0F);
            cy += 9 * l.scale;
        }
    }

    private boolean wordsFit(List<List<String>> blocks, float width, float scale) {
        for (int b = 0; b < blocks.size(); b++) {
            float sc = scale * (b == 0 ? 1F : 0.82F);
            for (String para : blocks.get(b)) {
                for (String word : para.split(" ")) {
                    if (font.width(word) * sc > width) return false;
                }
            }
        }
        return true;
    }

    private record Line(FormattedCharSequence text, float scale, int color, float gapBefore) {}

    private List<Line> layout(List<List<String>> blocks, float width, float scale) {
        List<Line> out = new ArrayList<>();
        for (int b = 0; b < blocks.size(); b++) {
            float sc = scale * (b == 0 ? 1F : 0.82F);
            int color = b == 0 ? 0xFFFFFFFF : 0xFFAEBBC4;
            float gap = b == 0 ? 0 : 3 * scale;
            List<String> paras = blocks.get(b);
            for (int p = 0; p < paras.size(); p++) {
                int c = (p == 0 && paras.size() > 1) ? (b == 0 ? 0xFFFF8E86 : 0xFFC9908A) : color;
                for (FormattedCharSequence seq : font.split(Component.literal(paras.get(p)), Math.max(8, (int) (width / sc)))) {
                    out.add(new Line(seq, sc, c, gap));
                    gap = 0;
                }
            }
        }
        return out;
    }

    private static float height(List<Line> lines) {
        float t = 0;
        for (Line l : lines) t += 9 * l.scale + l.gapBefore;
        return t;
    }

    private void drawFitted(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float maxW, float scale, int color, float z) {
        drawFitted(pose, buffers, FormattedCharSequence.forward(text, net.minecraft.network.chat.Style.EMPTY), x, y, maxW, scale, color, z);
    }

    private void drawFitted(PoseStack pose, MultiBufferSource buffers, FormattedCharSequence seq, float x, float y, float maxW, float scale, int color, float z) {
        pose.pushPose();
        pose.translate(0, 0, z);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(seq, x / scale, y / scale, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    // ---- quads ---------------------------------------------------------------------------------------------------
    private static void rect(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb, int light) {
        quad(vc, m, x0, y0, x1, y1, z, 0, 0, 1, 1, argb, light);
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
