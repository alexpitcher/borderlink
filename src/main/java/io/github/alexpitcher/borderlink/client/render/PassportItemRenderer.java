package io.github.alexpitcher.borderlink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.client.TerminalText;
import io.github.alexpitcher.borderlink.item.PassportLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * Draws a passport in hand, in the inventory, on the ground and in a frame: the booklet model (cloth cover tinted by the item's
 * cover colour, foil bands, page edges, ribbon) plus, on the front cover, a foil frame, the flag as the national emblem, the country's
 * name and the word "passport" in the issuing country's own language. All of it comes from {@link PassportLook}, i.e. data; no
 * country is special-cased. The original model and its sources are in {@code assets-src/blockbench/passport.bbmodel}.
 */
public final class PassportItemRenderer extends BlockEntityWithoutLevelRenderer {

    public static final ResourceLocation BODY = new ResourceLocation(Init.MOD_ID, "block/passport");
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");
    /** The front cover is the model's south face; the foil sits at z = 8.86/16, so everything printed is just in front of it. */
    private static final float Z = 8.87f / 16f;

    public PassportItemRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet models) {
        super(dispatcher, models);
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        PassportLook look = PassportLook.of(stack);
        var model = mc.getModelManager().getModel(BODY);
        mc.getItemRenderer().renderModelLists(model, stack, light, overlay, pose, buffers.getBuffer(Sheets.cutoutBlockSheet()));

        // Centre emblem: national crest, Soviet star/wreath, Irish harp, or framed national flag
        VertexConsumer flat = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        drawEmblem(pose, flat, look, light, overlay);

        Font font = mc.font;
        String lang = look.lang();
        String code = switch (lang) { case "en" -> "en_us"; case "fr" -> "fr_fr"; case "de" -> "de_de"; default -> lang + "_" + lang; };
        String header = look.headerLine();
        String mainTitle = !look.titleLine().isEmpty() ? look.titleLine()
                : (look.name().isEmpty() ? look.code() : look.name()).toUpperCase(Locale.ROOT);
        String word = !look.documentWord().isEmpty() ? look.documentWord()
                : TerminalText.INSTANCE.translate(code, "borderlink.pass.f.passport", List.of()).toUpperCase(Locale.ROOT);

        if (look.emblem() == io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.SOVIET) {
            if (!header.isEmpty()) text(pose, buffers, font, header, 8f, 12.85f, 6.6f, 0.068f, look.foil(), light);
            text(pose, buffers, font, mainTitle, 8f, 6.35f, 6.6f, 0.135f, look.foil(), light);
            text(pose, buffers, font, word, 8f, 4.45f, 6.6f, 0.105f, look.foil(), light);
        } else {
            if (!header.isEmpty()) {
                text(pose, buffers, font, header, 8f, 12.95f, 6.6f, 0.068f, look.foil(), light);
                text(pose, buffers, font, mainTitle, 8f, 11.95f, 6.6f, 0.088f, look.foil(), light);
            } else {
                text(pose, buffers, font, mainTitle, 8f, 12.3f, 6.6f, 0.09f, look.foil(), light);
            }
            text(pose, buffers, font, word, 8f, look.biometric() ? 5.05f : 4.6f, 6.6f, 0.11f, look.foil(), light);
        }

        if (look.biometric()) {
            drawBiometricChip(pose, flat, look.foil(), light, overlay);
        }
    }

    private void drawEmblem(PoseStack pose, VertexConsumer flat, PassportLook look, int light, int overlay) {
        int foil = look.foil();
        float z = Z + 0.0002f;
        switch (look.emblem()) {
            case CREST -> {
                // Foil heraldic shield + crown bar + inner roundel + horizon bar
                float cx = 8.0f, top = 9.45f, mid = 7.45f, bot = 6.35f, hw = 1.45f, t = 0.20f;
                quad(pose, flat, cx - 1.0f, top + 0.30f, cx + 1.0f, top + 0.50f, z, foil, light, overlay);
                quad(pose, flat, cx - hw, top - t, cx + hw, top, z, foil, light, overlay);
                quad(pose, flat, cx - hw, mid, cx - hw + t, top, z, foil, light, overlay);
                quad(pose, flat, cx + hw - t, mid, cx + hw, top, z, foil, light, overlay);
                for (int i = 0; i < 8; i++) {
                    float f0 = i / 8f, f1 = (i + 1) / 8f;
                    float y0 = mid - f1 * (mid - bot), y1 = mid - f0 * (mid - bot);
                    float wMid = hw * (1f - (f0 + f1) * 0.5f);
                    quad(pose, flat, cx - wMid - t * 0.6f, y0, cx - wMid + t * 0.6f, y1, z, foil, light, overlay);
                    quad(pose, flat, cx + wMid - t * 0.6f, y0, cx + wMid + t * 0.6f, y1, z, foil, light, overlay);
                }
                ring(pose, flat, cx, 8.05f, 0.62f, 0.16f, z + 0.0001f, foil, light, overlay);
                quad(pose, flat, cx - 1.15f, 7.97f, cx + 1.15f, 8.13f, z + 0.0001f, foil, light, overlay);
            }
            case SOVIET -> {
                // Foil star + circular wreath + inner globe with latitude bar
                float cx = 8.0f, cy = 8.45f;
                ring(pose, flat, cx, cy, 1.55f, 0.20f, z, foil, light, overlay);
                ring(pose, flat, cx, cy, 0.98f, 0.14f, z + 0.0001f, foil, light, overlay);
                quad(pose, flat, cx - 0.95f, cy - 0.07f, cx + 0.95f, cy + 0.07f, z + 0.0001f, foil, light, overlay);
                quad(pose, flat, cx - 0.07f, cy - 0.95f, cx + 0.07f, cy + 0.95f, z + 0.0001f, foil, light, overlay);
                // Top 5-point star silhouette
                quad(pose, flat, cx - 0.12f, cy + 1.55f, cx + 0.12f, cy + 2.15f, z + 0.0002f, foil, light, overlay);
                quad(pose, flat, cx - 0.42f, cy + 1.72f, cx + 0.42f, cy + 1.92f, z + 0.0002f, foil, light, overlay);
                quad(pose, flat, cx - 0.28f, cy + 1.52f, cx + 0.28f, cy + 1.74f, z + 0.0002f, foil, light, overlay);
            }
            case HARP -> {
                // Foil Irish harp: forepillar, diagonal neck, curved soundbox, and vertical strings
                float xL = 6.95f, xR = 9.05f, yB = 6.45f, yT = 9.55f;
                quad(pose, flat, xL, yB, xL + 0.24f, yT, z, foil, light, overlay);
                for (int i = 0; i < 10; i++) {
                    float f = i / 10f;
                    float sx = xL + f * (xR - xL);
                    float syTop = yT - f * 0.55f;
                    quad(pose, flat, sx, syTop - 0.22f, sx + (xR - xL) / 10f + 0.04f, syTop, z, foil, light, overlay);
                    float syBot = yB + f * f * 1.65f;
                    quad(pose, flat, sx - 0.10f, syBot, sx + 0.16f, syBot + 0.24f, z, foil, light, overlay);
                }
                for (float sx : new float[]{7.42f, 7.78f, 8.14f, 8.50f}) {
                    float frac = (sx - xL) / (xR - xL);
                    quad(pose, flat, sx, yB + frac * frac * 1.65f + 0.15f, sx + 0.11f, yT - frac * 0.55f - 0.15f, z + 0.0001f, foil, light, overlay);
                }
            }
            default -> {
                float fx0 = 5.5f, fx1 = 10.5f, fy0 = 6.0f, fy1 = 9.3f;
                quad(pose, flat, fx0 - 0.25f, fy0 - 0.25f, fx1 + 0.25f, fy1 + 0.25f, Z, foil, light, overlay);
                flag(pose, flat, look, fx0, fy0, fx1, fy1, light, overlay);
            }
        }
    }

    private void ring(PoseStack pose, VertexConsumer c, float cx, float cy, float radius, float thickness, float z, int rgb, int light, int overlay) {
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            double a = 2.0 * Math.PI * i / segs;
            float px = cx + (float) Math.cos(a) * radius;
            float py = cy + (float) Math.sin(a) * radius;
            float hs = Math.max(thickness * 0.65f, radius * 0.22f);
            quad(pose, c, px - hs, py - thickness * 0.55f, px + hs, py + thickness * 0.55f, z, rgb, light, overlay);
        }
    }

    private void drawBiometricChip(PoseStack pose, VertexConsumer c, int foil, int light, int overlay) {
        float x0 = 7.32f, x1 = 8.68f, y0 = 3.05f, y1 = 3.72f, t = 0.11f, z = Z + 0.0002f;
        quad(pose, c, x0, y1 - t, x1, y1, z, foil, light, overlay);
        quad(pose, c, x0, y0, x1, y0 + t, z, foil, light, overlay);
        quad(pose, c, x0, y0, x0 + t, y1, z, foil, light, overlay);
        quad(pose, c, x1 - t, y0, x1, y1, z, foil, light, overlay);
        ring(pose, c, 8.0f, 3.385f, 0.18f, 0.10f, z + 0.0001f, foil, light, overlay);
    }

    /** Text centred on {@code cx}, top at {@code top}, shrunk to fit {@code maxWidth} (model units). */
    private void text(PoseStack pose, MultiBufferSource buffers, Font font, String s, float cx, float top, float maxWidth, float unit, int rgb, int light) {
        if (s.isEmpty()) return;
        float w = font.width(s);
        float u = Math.min(unit, maxWidth / Math.max(1f, w));
        pose.pushPose();
        pose.translate(cx / 16f - w * u / 32f, top / 16f, Z + 0.0004f);
        pose.scale(u / 16f, -u / 16f, u / 16f);
        font.drawInBatch(s, 0, 0, 0xFF000000 | rgb, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }

    private void flag(PoseStack pose, VertexConsumer c, PassportLook look, float x0, float y0, float x1, float y1, int light, int overlay) {
        List<Integer> col = look.flag();
        float z = Z + 0.0002f;
        if (col.isEmpty()) { quad(pose, c, x0, y0, x1, y1, z, look.ribbon(), light, overlay); return; }
        float w = x1 - x0, h = y1 - y0;
        switch (look.pattern()) {
            case "VERTICAL" -> { for (int i = 0; i < col.size(); i++) quad(pose, c, x0 + w * i / col.size(), y0, x0 + w * (i + 1) / col.size(), y1, z, col.get(i), light, overlay); }
            case "CROSS" -> {
                quad(pose, c, x0, y0, x1, y1, z, col.get(0), light, overlay);
                float cx = x0 + w * 3f / 8f, cy = (y0 + y1) / 2f, t = h / 4f;
                quad(pose, c, x0, cy - t / 2, x1, cy + t / 2, z + 0.0001f, col.get(Math.min(1, col.size() - 1)), light, overlay);
                quad(pose, c, cx - t / 2, y0, cx + t / 2, y1, z + 0.0001f, col.get(Math.min(1, col.size() - 1)), light, overlay);
            }
            case "CANTON" -> {
                quad(pose, c, x0, y0, x1, y1, z, col.get(0), light, overlay);
                int n = io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM.length, em = col.get(Math.min(1, col.size() - 1));
                float cw = w * (float) io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM_W / n, ch = h * (float) io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM_H / n;
                float ex = x0 + w * (float) io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM_X, top = y1 - h * (float) io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM_Y;
                for (int r = 0; r < n; r++) for (int k = 0; k < n; k++) if (io.github.alexpitcher.borderlink.core.model.Flag.EMBLEM[r].charAt(k) == '#')
                    quad(pose, c, ex + k * cw, top - (r + 1) * ch, ex + (k + 1) * cw, top - r * ch, z + 0.0001f, em, light, overlay);   // y grows upwards here
            }
            case "UNION" -> {
                // same construction as FlagRaster/DisplayPlane: field, both diagonals (broad then narrow), then the upright crosses
                quad(pose, c, x0, y0, x1, y1, z, col.get(0), light, overlay);
                int broad = col.get(Math.min(1, col.size() - 1)), narrow = col.get(Math.min(2, col.size() - 1));
                diagonals(pose, c, x0, y0, w, h, Math.max(0.2f, h / 4), z + 0.0001f, broad, light, overlay);
                diagonals(pose, c, x0, y0, w, h, Math.max(0.1f, h / 8), z + 0.0002f, narrow, light, overlay);
                float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f, t = h / 3f;
                quad(pose, c, x0, cy - t / 2, x1, cy + t / 2, z + 0.0003f, broad, light, overlay);
                quad(pose, c, cx - t / 2, y0, cx + t / 2, y1, z + 0.0003f, broad, light, overlay);
                quad(pose, c, x0, cy - t / 5, x1, cy + t / 5, z + 0.0004f, narrow, light, overlay);
                quad(pose, c, cx - t / 5, y0, cx + t / 5, y1, z + 0.0004f, narrow, light, overlay);
            }
            default -> { for (int i = 0; i < col.size(); i++) quad(pose, c, x0, y1 - h * (i + 1) / col.size(), x1, y1 - h * i / col.size(), z, col.get(i), light, overlay); }   // bands, first colour on top
        }
    }

    /** Both diagonals of the flag box as thin vertical slices (24 across), clipped to the box. */
    private static void diagonals(PoseStack pose, VertexConsumer c, float x, float y, float w, float h, float t, float z, int rgb, int light, int overlay) {
        int n = 24;
        for (int i = 0; i < n; i++) {
            float x0 = x + w * i / n, x1 = x + w * (i + 1) / n, d = h * (i + 0.5f) / n, e = h - d;
            quad(pose, c, x0, Math.max(y, y + d - t / 2), x1, Math.min(y + h, y + d + t / 2), z, rgb, light, overlay);
            quad(pose, c, x0, Math.max(y, y + e - t / 2), x1, Math.min(y + h, y + e + t / 2), z, rgb, light, overlay);
        }
    }

    /** A flat rectangle on the front cover; coordinates are model units. */
    private static void quad(PoseStack pose, VertexConsumer c, float x0, float y0, float x1, float y1, float z, int rgb, int light, int overlay) {
        var last = pose.last();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        float[][] v = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
        for (float[] p : v) c.vertex(last.pose(), p[0] / 16f, p[1] / 16f, z).color(r, g, b, 255).uv(0.5f, 0.5f).overlayCoords(overlay).uv2(light).normal(last.normal(), 0, 0, 1).endVertex();
    }
}
