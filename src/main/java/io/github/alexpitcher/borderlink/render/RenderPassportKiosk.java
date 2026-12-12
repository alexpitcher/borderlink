package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockPassportKiosk;
import io.github.alexpitcher.borderlink.client.KioskGeometry;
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

import java.util.ArrayList;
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

    public RenderPassportKiosk(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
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
        // the whole name, shrunk to fit beside the flag; only a name too long even at half size is cut
        float hs = Math.max(0.5F, Math.min(0.9F, headerTextW / Math.max(1, font.width(header))));
        draw(pose, buffers, font.plainSubstrByWidth(header, (int) (headerTextW / hs)), 3, 1.7F + (0.9F - hs) * 4F, hs, 0xFFE6EEF2);

        // instruction, one block per language, first language emphasised, shrunk uniformly until it all fits
        String key = look != null ? "borderlink.display.kiosk_ready" : "borderlink.display.kiosk_unassigned";
        List<String> texts = new ArrayList<>();
        for (String code : langs) texts.add(TerminalText.INSTANCE.translate(code, key, List.of()));
        float top = 16F, avail = H - top - 4F, width = W - 8;
        float scale = 1F;
        List<FormattedCharSequence> lines = null;
        float[] scales = null;
        for (; scale >= 0.5F; scale -= 0.05F) {
            List<FormattedCharSequence> l = new ArrayList<>();
            float[] sc = new float[texts.size() * 8];
            int n = 0;
            float total = 0;
            for (int i = 0; i < texts.size(); i++) {
                float f = scale * (i == 0 ? 1F : 0.82F);
                for (FormattedCharSequence q : font.split(Component.literal(texts.get(i)), Math.max(8, (int) (width / f)))) {
                    if (n < sc.length) { sc[n++] = f * (i == 0 ? 1 : -1); l.add(q); total += 9 * f; }
                }
                total += 3 * scale;
            }
            lines = l;
            scales = sc;
            if (total <= avail) break;
        }
        float y = top;
        for (int i = 0; i < lines.size(); i++) {
            boolean primary = scales[i] > 0;
            float f = Math.abs(scales[i]);
            draw(pose, buffers, lines.get(i), 4, y, f, primary ? 0xFFFFFFFF : 0xFFAEBBC4);
            y += 9 * f;
            if (i + 1 < lines.size() && (scales[i + 1] > 0) != primary) y += 3 * scale;
        }
        pose.popPose();
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color) {
        draw(pose, buffers, FormattedCharSequence.forward(text, Style.EMPTY), x, y, scale, color);
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, FormattedCharSequence seq, float x, float y, float scale, int color) {
        pose.pushPose();
        pose.translate(0, 0, 1.0F);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(seq, x / scale, y / scale, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, FULL);
        pose.popPose();
    }
}
