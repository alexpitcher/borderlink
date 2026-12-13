package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockPassportKiosk;
import io.github.alexpitcher.borderlink.client.KioskGeometry;
import io.github.alexpitcher.borderlink.client.ReaderDisplay;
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
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The kiosk's live screen: the issuing country's flag and name, then the instruction in each of that country's languages
 * (French first for a French kiosk). A kiosk that is not inside any country says so instead of pretending to work.
 */
public final class RenderPassportKiosk implements BlockEntityRenderer<BlockEntityPassportKiosk> {

    private static final ResourceLocation PIXEL = new ResourceLocation(Init.MOD_ID, "textures/screen/pixel.png");
    private static final float W = KioskGeometry.WIDTH_PX, H = KioskGeometry.HEIGHT_PX;
    private static final int FULL = LightTexture.FULL_BRIGHT;

    private final Font font;
    private final ScreenLayout.Measure measure;

    public RenderPassportKiosk(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
        this.measure = t -> font.width(DisplayPlane.seq(t));
    }

    @Override
    public void render(BlockEntityPassportKiosk be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().getValue(BlockPassportKiosk.FACING);
        Look look = be.displayLook();
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));   // model is authored for FACING=NORTH
        pose.translate(-0.5, 0, -0.5);
        pose.translate(KioskGeometry.PIVOT_X / 16, KioskGeometry.PIVOT_Y / 16, KioskGeometry.PIVOT_Z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(KioskGeometry.TILT));
        pose.translate((KioskGeometry.SCREEN_X0 - KioskGeometry.PIVOT_X) / 16, (KioskGeometry.SCREEN_Y1 - KioskGeometry.PIVOT_Y) / 16,
                (KioskGeometry.SCREEN_Z - KioskGeometry.PIVOT_Z) / 16 + 0.0006F);
        float s = 1F / (16F * KioskGeometry.PX);
        pose.scale(s, -s, s);
        Matrix4f m = pose.last().pose();

        int accent = look != null ? 0xFF000000 | look.colour() : 0xFF8C96A3;
        VertexConsumer px = buffers.getBuffer(RenderType.text(PIXEL));
        DisplayPlane.rect(px, m, 0, 0, W, H, 0.0F, 0xFF0A1218, FULL);                                  // screen wash
        DisplayPlane.rect(px, m, 0, 0, W, 11F, 0.2F, 0xC0000000, FULL);                                // header band
        DisplayPlane.rect(px, m, 0, 11F, W, 12.5F, 0.3F, accent, FULL);                                // national colour rule
        float headerTextW = W - 6;
        if (look != null) {
            DisplayPlane.flag(px, m, look.flag(), W - 3 - 16, 1.3F, 16, 8.4F, 0.35F, FULL);
            headerTextW = W - 6 - 16 - 3;
            DisplayPlane.rect(px, m, 0, H - 2.4F, W, H, 0.3F, accent, FULL);
        }

        String header = look != null ? look.name() : TerminalText.INSTANCE.translate(langs.get(0), "borderlink.display.kiosk_title", List.of());
        // the whole name, shrunk to fit beside the flag; only a name too long even at half size is cut (with an ellipsis)
        float hs = Math.max(0.5F, Math.min(0.8F, headerTextW / Math.max(1, font.width(DisplayPlane.seq(header)))));
        draw(pose, buffers, DisplayPlane.seq(ScreenLayout.line(measure, header, headerTextW / hs)), 3, 1.9F + (0.8F - hs) * 4F, hs, 0xFFE6EEF2);

        // main action: a large passport pictogram and the instruction beside it, one language at a time (a row of dots shows which)
        boolean ready = look != null;
        float bodyTop = 16F, bodyBottom = H - (look != null ? 5F : 3F);
        float iconSize = Math.min(bodyBottom - bodyTop, 34F);
        float iconY = bodyTop + (bodyBottom - bodyTop - iconSize) / 2;
        int cell = ready ? ReaderDisplay.PASSPORT : ReaderDisplay.BAN;
        int tint = 0xFF000000 | (ready ? ReaderDisplay.CYAN : ReaderDisplay.AMBER); // a fixed status colour: a dark national blue would vanish on the screen
        float u0 = (cell % 4) / 4F, v0 = (cell / 4) / 4F;
        VertexConsumer ic = buffers.getBuffer(RenderType.text(RenderGateReader.ICONS));
        float ix = 4;
        ic.vertex(m, ix, iconY, 0.5F).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).uv(u0, v0).uv2(FULL).endVertex();
        ic.vertex(m, ix, iconY + iconSize, 0.5F).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).uv(u0, v0 + 0.25F).uv2(FULL).endVertex();
        ic.vertex(m, ix + iconSize, iconY + iconSize, 0.5F).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).uv(u0 + 0.25F, v0 + 0.25F).uv2(FULL).endVertex();
        ic.vertex(m, ix + iconSize, iconY, 0.5F).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).uv(u0 + 0.25F, v0).uv2(FULL).endVertex();

        float tx = ix + iconSize + 5, tw = W - tx - 3;
        int n = langs.size(), cur = ScreenLayout.cycleIndex(n, System.currentTimeMillis(), RenderGateReader.CYCLE_MS);
        float dotsH = n > 1 ? 4F : 0F;
        String key = ready ? "borderlink.display.kiosk_action" : "borderlink.display.out_of_service";
        ScreenLayout.Fit f = ScreenLayout.fit(measure, TerminalText.INSTANCE.translate(langs.get(cur), key, List.of()),
                tw, bodyBottom - bodyTop - dotsH, 9F, 1.45F, 0.6F, 3);
        float cy = bodyTop + Math.max(0, (bodyBottom - bodyTop - dotsH - f.height(9F)) / 2);
        for (String line : f.lines()) {
            draw(pose, buffers, DisplayPlane.seq(line), tx, cy, f.scale(), 0xFFFFFFFF);
            cy += 9F * f.scale();
        }
        if (n > 1) {
            VertexConsumer dp = buffers.getBuffer(RenderType.text(PIXEL));
            float d = 2.2F, gap = 2F, dy = bodyBottom - d - 0.4F;
            for (int i = 0; i < Math.min(n, 8); i++) {
                DisplayPlane.rect(dp, m, tx + i * (d + gap), dy, tx + i * (d + gap) + d, dy + d, 0.6F, i == cur ? 0xFFFFFFFF : 0x66FFFFFF, FULL);
            }
        }
        pose.popPose();
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color) {
        draw(pose, buffers, DisplayPlane.seq(text), x, y, scale, color);
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, FormattedCharSequence seq, float x, float y, float scale, int color) {
        pose.pushPose();
        pose.translate(0, 0, 1.0F);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(seq, x / scale, y / scale, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, FULL);
        pose.popPose();
    }
}
