package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.ReaderDisplay;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import io.github.alexpitcher.borderlink.client.ScreenLayout;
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

    /** How long each configured language is shown before the next takes its turn. */
    static final long CYCLE_MS = 3500L;

    private final Font font;
    private final ScreenLayout.Measure measure;

    public RenderGateReader(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
        this.measure = t -> font.width(DisplayPlane.seq(t));
    }

    @Override
    public void render(BlockEntityGateReader be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getBlockState().getValue(BlockGateReader.STAFFED)) return;   // the corner of a staffed booth: the officer serves, there is no screen
        Direction facing = be.getBlockState().getValue(BlockGateReader.FACING);
        ReaderDisplay.View view = ReaderDisplay.classify(be.displayKey(), be.displayPhase());
        Look look = be.displayLook();
        // The governing country's languages (French-first for a French gate); an ungoverned gate uses the server's default.
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360))); // model is authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        boothFrame(pose, be);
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
        drawPassportDown(be, facing, partialTick, pose, buffers, light);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));
        pose.translate(-0.5, 0, -0.5);
        boothFrame(pose, be);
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

        // bottom of the usable body: above the national colour edge when there is one
        float bodyTop = 13F, bodyBottom = H - (look != null ? 3.6F : 2.4F);

        // header: checkpoint display name, or the generic header in the first language (small and secondary)
        String header = be.displayTitle().isEmpty()
                ? TerminalText.INSTANCE.translate(langs.get(0), "borderlink.display.header", List.of()) : be.displayTitle();
        float headerW = W - 6;
        if (look != null) {                                                                                   // the governing country: flag + colour rule
            px = buffers.getBuffer(RenderType.text(PIXEL));
            float fw = 14, fh = 9;
            DisplayPlane.flag(px, m, look.flag(), W - 3 - fw, 0.2F, fw, fh - 0.4F, 0.35F, LightTexture.FULL_BRIGHT);
            rect(px, m, 0, H - 1.6F, W, H, 0.3F, 0xFF000000 | look.colour(), LightTexture.FULL_BRIGHT);        // national colour edge
            headerW = W - 6 - fw - 2;
        }
        float hs = Math.max(0.5F, Math.min(0.7F, headerW / Math.max(1, font.width(DisplayPlane.seq(header)))));
        drawFitted(pose, buffers, DisplayPlane.seq(ScreenLayout.line(measure, header, headerW / hs)), 3, 1.8F + (0.7F - hs) * 4F, headerW, hs, 0xFFB4C2CA, 1.0F);

        // main action: one dominant pictogram on the left and the instruction beside it, one language at a time
        // (the languages take turns, a row of dots shows which), so the text can stay large instead of shrinking to fit them all
        float iconSize = Math.min(bodyBottom - bodyTop, 31F);
        float iconY = bodyTop + (bodyBottom - bodyTop - iconSize) / 2;
        VertexConsumer ic = buffers.getBuffer(RenderType.text(ICONS));
        int cell = view.icon();
        float u0 = (cell % 4) / 4F, v0 = (cell / 4) / 4F;
        quad(ic, m, 4, iconY, 4 + iconSize, iconY + iconSize, 0.5F, u0, v0, u0 + 0.25F, v0 + 1F / 4, accent | 0xFF000000, LightTexture.FULL_BRIGHT);

        float tx = 4 + iconSize + 5, tw = W - tx - 3;
        int n = langs.size(), cur = ScreenLayout.cycleIndex(n, System.currentTimeMillis(), CYCLE_MS);
        float dotsH = n > 1 ? 4F : 0F;
        String code = langs.get(cur);
        String main = TerminalText.INSTANCE.translate(code, view.denial() ? "borderlink.display.denied" : view.displayKey(), be.displayArgs());
        // a denial shows the one concise status; a specific reason is added only when the server sent one (the public sync sends the generic text)
        String sub = view.denial() && !view.displayKey().equals("borderlink.display.denial.generic")
                ? TerminalText.INSTANCE.translate(code, view.displayKey(), be.displayArgs()) : null;
        float avail = bodyBottom - bodyTop - dotsH;
        float subH = sub != null ? 8F : 0F;
        ScreenLayout.Fit f = ScreenLayout.fit(measure, main, tw, avail - subH, 9F, 1.45F, 0.6F, 3);
        ScreenLayout.Fit sf = sub != null ? ScreenLayout.fit(measure, sub, tw, subH, 9F, 0.8F, 0.5F, 1) : null;
        float total = f.height(9F) + (sf != null ? sf.height(9F) + 1F : 0F);
        float cy = bodyTop + Math.max(0, (avail - total) / 2);
        int textColour = view.denial() ? 0xFFFFB0AA : 0xFFFFFFFF;
        for (String line : f.lines()) {
            drawFitted(pose, buffers, DisplayPlane.seq(line), tx, cy, tw, f.scale(), textColour, 1.0F);
            cy += 9F * f.scale();
        }
        if (sf != null) {
            cy += 1F;
            for (String line : sf.lines()) { drawFitted(pose, buffers, DisplayPlane.seq(line), tx, cy, tw, sf.scale(), 0xFFC9D3D9, 1.0F); cy += 9F * sf.scale(); }
        }
        if (n > 1) {
            VertexConsumer dp = buffers.getBuffer(RenderType.text(PIXEL));
            float d = 2.2F, gap = 2F, dy = bodyBottom - d - 0.4F;
            for (int i = 0; i < Math.min(n, 8); i++) {
                DisplayPlane.rect(dp, m, tx + i * (d + gap), dy, tx + i * (d + gap) + d, dy + d, 0.6F, i == cur ? 0xFFFFFFFF : 0x66FFFFFF, LightTexture.FULL_BRIGHT);
            }
        }
        pose.popPose();
    }

    /**
     * The scan deck's light, from the same synced state as the screen: pulsing cyan when ready, an amber sweep while checking,
     * steady green/red for the outcome, flashing red in an emergency, dim red when closed. Fixed status colours only.
     */
    /** The passport put down on the pad: lowered flat, rests while it is read, lifted and slid back (see PassportDownAnimation). */
    private void drawPassportDown(BlockEntityGateReader be, Direction facing, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = be.passportDownAge(partialTick);
        if (age < 0) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));          // authored for FACING=NORTH: the traveller stands at +z
        pose.translate(-0.5, 0, -0.5);
        boothFrame(pose, be);
        float cx = (ReaderGeometry.DECK_X0 + ReaderGeometry.DECK_X1) / 32F, cz = (ReaderGeometry.DECK_Z0 + ReaderGeometry.DECK_Z1) / 32F;
        pose.translate(cx, ReaderGeometry.DECK_Y / 16F + 0.012F + io.github.alexpitcher.borderlink.client.PassportDownAnimation.height(age),
                cz + io.github.alexpitcher.borderlink.client.PassportDownAnimation.slide(age));
        pose.mulPose(Axis.XP.rotationDegrees(io.github.alexpitcher.borderlink.client.PassportDownAnimation.tilt(age)));
        pose.mulPose(Axis.XP.rotationDegrees(-90F));                                       // the sprite lies flat, cover up
        pose.scale(0.42F, 0.42F, 0.42F);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(
                new net.minecraft.world.item.ItemStack(io.github.alexpitcher.borderlink.Items.PASSPORT.get()),
                net.minecraft.world.item.ItemDisplayContext.FIXED, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                pose, buffers, be.getLevel(), 0);
        pose.popPose();
    }

    /**
     * The booth console lies along the side wall: this maps the reader's own display frame (screen facing +z, as authored in ReaderGeometry) onto the
     * cell so that the screen faces the lane and its long axis runs with it, flush on the housing's lane-facing edge. A no-op for the free-standing
     * reader. Lane on the west (DOORS_LEFT, authored side): x = 15.1 - z, z = x; mirrored for the east.
     */
    private static void boothFrame(PoseStack pose, BlockEntityGateReader be) {
        var st = be.getBlockState();
        if (!st.getValue(BlockGateReader.BOOTH)) return;
        if (st.getValue(BlockGateReader.DOORS_LEFT)) {
            pose.translate(15.1F / 16F, 0, 1);   // one cell back: the scanner lives in the wall piece before the reader
            pose.mulPose(Axis.YP.rotationDegrees(-90F));
        } else {
            pose.translate(0.9F / 16F, 0, 2);
            pose.mulPose(Axis.YP.rotationDegrees(90F));
        }
    }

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
        boothFrame(pose, be);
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

    private void drawFitted(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float maxW, float scale, int color, float z) {
        drawFitted(pose, buffers, DisplayPlane.seq(text), x, y, maxW, scale, color, z);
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
