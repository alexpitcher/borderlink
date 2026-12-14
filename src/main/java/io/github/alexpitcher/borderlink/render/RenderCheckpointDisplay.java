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
import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;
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
 * Draws the overhead indicator's screen, laid out for its panel from the shared {@link SignFace}: a large status symbol (never colour alone) and a short public word in the governing
 * country's languages. Status colours are the fixed operational ones; the country appears only as a flag and a thin edge so a
 * national colour can never be read as a state.
 */
public final class RenderCheckpointDisplay implements BlockEntityRenderer<BlockEntityCheckpointDisplay> {

    private static final float H = OverheadGeometry.HEIGHT_PX;
    private final Font font;
    private final SignFace face;

    public RenderCheckpointDisplay(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
        this.face = new SignFace(font);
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
        // Quads and text use different buffers; asking for the font's buffer ends the quad buffer, so every quad is written first and the text after.
        List<SignFace.Txt> texts = new ArrayList<>();
        OverheadFace.Tile tile = OverheadFace.tile(state);
        // one flat navy panel, one square status tile with a bold pictogram, a bilingual label: no flags, stripes or hairlines
        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        DisplayPlane.rect(px, m, 0, 0, W, H, 0.0F, SignFace.panel(look), full);
        float ts = OverheadFace.tileSize(H), tx0 = OverheadFace.TILE_MARGIN, ty0 = OverheadFace.TILE_MARGIN;
        DisplayPlane.rect(px, m, tx0, ty0, tx0 + ts, ty0 + ts, 0.1F, tile.tile(), full);

        // label: the lane's first language large; the second (or, with three or more, each further one in turn) beneath it, smaller.
        // Both sizes are fixed for the sign so "Open" and "Emergency" are set alike.
        OverheadInfo info = be.info();
        boolean showsCategory = (state == OverheadState.AVAILABLE || state == OverheadState.IN_USE) && info.category() != OverheadInfo.Category.NONE && span >= 2;
        boolean hasLane = !info.lane().isEmpty() && span >= 2 && state != OverheadState.UNLINKED && state != OverheadState.AMBIGUOUS;
        List<String> titles = new ArrayList<>();
        if (showsCategory) for (String code : langs) titles.add(SignFace.categoryTitle(code, info));
        OverheadFace.Plan plan = OverheadFace.plan(W, H, showsCategory, true, hasLane, face::width, titles);
        if (showsCategory && !plan.category() && info.category() == OverheadInfo.Category.COUNTRY && info.eligible() != null) {
            // the country's name is too long for a legible line: fall back to its short configured code ("GBR passports"), then to the plain state label
            titles.clear();
            for (String code : langs) titles.add(SignFace.categoryTitle(code, info, true));
            plan = OverheadFace.plan(W, H, true, true, hasLane, face::width, titles);
            if (!plan.category()) titles.clear();
        }
        String key = "borderlink.overhead." + state.name().toLowerCase(java.util.Locale.ROOT);
        if (plan.category()) {
            // the status keeps its pictogram (smaller) and gets its plain word beneath it in the tile, so the label can carry the category alone
            float n = ts * 0.46F;
            SignFace.symbol(px, m, state, tx0 + (ts - n) / 2F, ty0 + ts * 0.09F, n, tile, full);
            String sw = SignFace.word(langs.get(0), key);
            float ss = Math.min(0.85F, 0.9F * ts / Math.max(1F, face.width(sw)));
            if (ss >= 0.62F) texts.add(new SignFace.Txt(sw, tx0 + (ts - face.width(sw) * ss) / 2F, ty0 + ts * 0.09F + n + ts * 0.07F, ss, tile.glyph()));   // a word too small to read is not drawn: the pictogram carries the state
        } else {
            SignFace.symbol(px, m, state, tx0 + ts * 0.17F, ty0 + ts * 0.17F, ts * 0.66F, tile, full);
        }
        float lx = plan.category() ? plan.labelX() : OverheadFace.labelX(H), lw = plan.category() ? plan.labelW() : OverheadFace.labelWidth(W, H);
        boolean laneBox = plan.category() ? plan.lane() : hasLane && lw > 90F;
        float laneW = plan.category() ? plan.laneW() : ts * 0.95F;
        if (!plan.category() && laneBox) lw -= laneW + 8F;
        int sec = OverheadFace.secondaryIndex(langs.size(), System.currentTimeMillis(), CYCLE_MS);

        if (plan.category()) {
            // category title first (the lane's wayfinding), its second language and the plain status word beneath
            if (plan.icon()) SignFace.passportIcon(px, m, info, plan.iconX(), (H - ts * 0.8F) / 2F, plan.iconW(), ts * 0.8F, OverheadFace.panel(look != null ? look.code() : null), full);
            List<String> lines = new ArrayList<>();
            lines.add(titles.get(0));
            if (sec >= 0) lines.add(titles.get(sec));
            // a second language is shown only when the primary title can still be set at its full legible size beside it
            if (lines.size() > 1 && Math.min(plan.titleScale(), (H - 2 * OverheadFace.MARGIN - OverheadFace.GAP) / (OverheadFace.LINE * 1.8F)) < 1.0F) lines.remove(1);
            int n = lines.size();
            float avail = H - 2 * OverheadFace.MARGIN - OverheadFace.GAP * (n - 1);
            float s1 = Math.min(Math.min(plan.titleScale(), avail / (OverheadFace.LINE * (1 + 0.8F * (n - 1)))), 1.7F);
            float s2 = s1 * 0.8F;
            float total = OverheadFace.LINE * (s1 + s2 * (n - 1)) + OverheadFace.GAP * (n - 1);
            float y = (H - total) / 2F;
            texts.add(new SignFace.Txt(lines.get(0), lx, y, s1, OverheadFace.PRIMARY_TEXT));
            y += OverheadFace.LINE * s1 + OverheadFace.GAP;
            for (int i = 1; i < n; i++) {
                float fit = Math.min(s2, lw / Math.max(1F, face.width(lines.get(i))));
                texts.add(new SignFace.Txt(lines.get(i), lx, y, fit, OverheadFace.SECONDARY_TEXT));
                y += OverheadFace.LINE * s2 + OverheadFace.GAP;
            }
        } else {
            // the governing country's flag at the right-hand end (3:2, as tall as the tile): who runs this lane. Only on a linked lane with a
            // look and only where it fits; the label gives up the width it takes. (Not drawn beside a lane number or category: too crowded.)
            float fh = ts * 0.78F, fw = fh * 1.5F;
            if (look != null && state != OverheadState.UNLINKED && state != OverheadState.AMBIGUOUS && W >= 200F && !laneBox) {
                float fx = W - OverheadFace.TILE_MARGIN - fw, fy = (H - fh) / 2F;
                DisplayPlane.flag(px, m, look.flag(), fx, fy, fw, fh, 0.2F, full);
                lw -= fw + OverheadFace.TILE_MARGIN * 0.9F;
            }
            List<String> primaryWords = OverheadFace.words(k -> SignFace.word(langs.get(0), k));
            List<String> secondaryWords = new ArrayList<>();
            for (int i = 1; i < langs.size(); i++) { final String code = langs.get(i); secondaryWords.addAll(OverheadFace.words(k -> SignFace.word(code, k))); }
            OverheadFace.Sizes sz = OverheadFace.sizes(face::width, primaryWords, secondaryWords, lw, H);
            float lineP = sz.primary() * OverheadFace.LINE, lineS = sz.secondary() * OverheadFace.LINE;
            float total = sec < 0 ? lineP : lineP + OverheadFace.GAP + lineS;
            float y = (H - total) / 2F;
            texts.add(new SignFace.Txt(SignFace.word(langs.get(0), key), lx, y, sz.primary(), OverheadFace.PRIMARY_TEXT));
            if (sec >= 0) texts.add(new SignFace.Txt(SignFace.word(langs.get(sec), key), lx, y + lineP + OverheadFace.GAP, sz.secondary(), OverheadFace.SECONDARY_TEXT));
        }
        if (laneBox) {
            float bx = W - OverheadFace.MARGIN - laneW, by = OverheadFace.TILE_MARGIN;
            face.laneTile(px, m, info.lane(), bx, by, laneW, ts, SignFace.panel(look), full, texts);
        }
        face.draw(pose, buffers, texts);
        pose.popPose();
    }

}
