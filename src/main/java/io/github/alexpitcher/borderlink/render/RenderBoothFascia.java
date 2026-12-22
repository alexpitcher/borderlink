package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockBoothFascia;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia;
import io.github.alexpitcher.borderlink.client.OverheadFace;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.booth.SignTitle;
import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * A staffed booth's sign band, laid out for a long, low band from the same {@link SignFace} as the overhead lane display: the lane's state tile over
 * the lane itself, the lane label, "Passport control" in the governing country's languages and the lane's passport category beneath it, on the
 * governing country's panel colour. Lit regardless of ambient light, like every BorderLink screen.
 */
public final class RenderBoothFascia implements BlockEntityRenderer<BlockEntityBoothFascia> {

    /** Sign units per block. */
    private static final float U = 64F;
    /** Panel height and its bottom edge above the block's floor, in sign units. */
    private static final float H = 38F, Y0 = 19.4F;   // centred on the 12.8 px band (y 3.2..16 of the cell)
    private static final float M = 4F;
    private static final long CYCLE_MS = 3500L;

    private final SignFace face;

    public RenderBoothFascia(BlockEntityRendererProvider.Context ctx) {
        this.face = new SignFace(ctx.getFont());
    }

    @Override
    public void render(BlockEntityBoothFascia be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.lead()) return;
        Direction facing = be.getBlockState().getValue(BlockBoothFascia.FACING);
        float W = be.span() * U;
        OverheadState state = be.state();
        Look look = be.look();
        OverheadInfo info = be.info();
        List<String> langs = look != null ? look.terminalLanguages() : BorderLinkConfig.terminalLanguages();
        int full = LightTexture.FULL_BRIGHT;

        pose.pushPose();
        // local frame: +z is the side the passengers come from, +x their right, so the sign reads left to right from the front
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        pose.translate(0, (Y0 + H) / U, 1.0F + 0.0025F);
        float s = 1F / U;
        pose.scale(s, -s, s);
        Matrix4f m = pose.last().pose();

        List<SignFace.Txt> texts = new ArrayList<>();
        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        int panel = SignFace.panel(look);
        DisplayPlane.rect(px, m, 1F, 0, W - 1F, H, 0.0F, panel, full);

        // the lane's state over the lane itself (the cell the band links through), the booth's title over the rest of the band
        float tile = H - 2 * M, ty = M;
        int gate = be.gate();
        float bx0 = gate == 0 ? U : 0, bx1 = gate >= 0 && gate == be.span() - 1 ? W - U : W;
        float x = bx0 + M + 2F;
        if (gate >= 0) {
            SignFace.stateTile(px, m, state, gate * U + (U - tile) / 2F, ty, tile, full);
        } else {
            SignFace.stateTile(px, m, state, x, ty, tile, full);
            x += tile + M * 1.5F;
        }
        if (!info.lane().isEmpty() && SignFace.linked(state)) {
            face.laneTile(px, m, info.lane(), x, ty, tile, tile, panel, full, texts);
            x += tile + M * 1.5F;
        }

        // the title in the lane's first language; beneath it the lane's passport category (the overhead signs' wayfinding line), or else the
        // title in the next language
        float avail = bx1 - x - M - 2F;
        // an administrator's own title is shown as written (several wordings, separated by |, take turns on the second row); the default is
        // "Passport control" in the lane's languages
        List<String> custom = SignTitle.wordings(be.title());
        String primary = custom.isEmpty() ? SignFace.word(langs.get(0), "borderlink.booth.sign") : custom.get(0);
        String secondary = null;
        String category = SignFace.showsCategory(state, info)
                ? SignFace.categoryTitle(langs.get(0), info, face.width(SignFace.categoryTitle(langs.get(0), info)) * 0.78F > avail) : null;
        if (custom.size() > 1) {
            // the extra wordings take turns on the second row, with the lane's category line among them when it applies
            List<String> rows = new ArrayList<>(custom.subList(1, custom.size()));
            if (category != null) rows.add(0, category);
            secondary = rows.get((int) ((System.currentTimeMillis() / CYCLE_MS) % rows.size()));
        } else if (category != null) {
            secondary = category;
        } else if (custom.isEmpty()) {
            int sec = OverheadFace.secondaryIndex(langs.size(), System.currentTimeMillis(), CYCLE_MS);
            if (sec >= 0) secondary = SignFace.word(langs.get(sec), "borderlink.booth.sign");
        }
        // the title block (the primary line, with the secondary line beneath it when there is one) repeats along the band (#257, #261): one
        // copy per manned booth cell, or per three cells of an automated e-gate lane. Every copy is the same size, fitted to the first copy's
        // room, and a copy that does not fit whole is left off: never clipped, never shrunk into a tiny trailing repeat
        // A staffed booth's title is shown once, above the booth, across the whole band, single-line or bilingual (review of #261). Only an
        // automated e-gate band repeats its title, every third cell
        float seg = (be.staffed() ? 1000F : 3F) * U;   // staffed: one copy, a segment wider than any band
        // every repeat after the first carries the state arrow in front of its title, so its room is reduced by the arrow and its gap (#261)
        float arrowW = tile + M * 1.5F;
        float firstRoom = Math.min(seg - 2F * M - arrowW, avail);
        float pCap = secondary == null ? 1.45F : 1.2F;
        float p = Math.min(pCap, firstRoom / Math.max(1F, face.width(primary)));
        float q = secondary == null ? 0F : Math.min(p * 0.78F, firstRoom / Math.max(1F, face.width(secondary)));
        float blockW = Math.max(face.width(primary) * p, secondary == null ? 0F : face.width(secondary) * q);
        float yPrimary = secondary == null ? (H - OverheadFace.LINE * p) / 2F : (H - (OverheadFace.LINE * (p + q) + 2F)) / 2F;
        boolean firstCopy = true;
        for (float sx = x; sx < bx1 - M - 2F; sx += seg) {
            float room = Math.min(seg - 2F * M - arrowW, bx1 - M - 2F - sx);
            if (room + 0.01F < blockW) break;   // the room only shrinks along the band, so no later copy fits either
            // the first copy's arrow is the one already drawn above; each repeat draws its own, just before its title
            if (!firstCopy) SignFace.stateTile(px, m, state, sx - arrowW, ty, tile, full);
            firstCopy = false;
            texts.add(new SignFace.Txt(primary, sx, yPrimary, p, OverheadFace.PRIMARY_TEXT));
            if (secondary != null) texts.add(new SignFace.Txt(secondary, sx, yPrimary + OverheadFace.LINE * p + 2F, q, OverheadFace.SECONDARY_TEXT));
        }
        face.draw(pose, buffers, texts);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(BlockEntityBoothFascia be) { return true; }
}
