package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockBoothFascia;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia;
import io.github.alexpitcher.borderlink.client.OverheadFace;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The live header sign of a staffed booth, drawn across its whole row of header blocks from the left-most one: an illuminated lane number, the
 * lane's open/closed state as the same pictogram tile the overhead lane signs use (never colour alone), and "Passport control" in the governing
 * country's languages. Lit regardless of ambient light, like every BorderLink screen.
 */
public final class RenderBoothFascia implements BlockEntityRenderer<BlockEntityBoothFascia> {

    /** Sign units per block. */
    private static final float U = 64F;
    /** Panel height and its bottom edge above the block's floor, in sign units. */
    private static final float H = 38F, Y0 = 19.4F;   // centred on the 12.8 px band (y 3.2..16 of the cell)
    private static final float M = 4F;
    private static final int PANEL = 0xFF14171B, RULE = 0xFF58D6E8, LANE_FRAME = 0xFFFFFFFF;
    private static final long CYCLE_MS = 3500L;

    private final Font font;

    public RenderBoothFascia(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    @Override
    public void render(BlockEntityBoothFascia be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.lead()) return;
        Direction facing = be.getBlockState().getValue(BlockBoothFascia.FACING);
        float W = be.span() * U;
        OverheadState state = be.state();
        Look look = be.look();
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

        VertexConsumer px = buffers.getBuffer(RenderType.text(RenderGateReader.PIXEL));
        DisplayPlane.rect(px, m, 1F, 0, W - 1F, H, 0.0F, PANEL, full);
        DisplayPlane.rect(px, m, 1F, H - 2.2F, W - 1F, H - 1.4F, 0.1F, RULE, full);   // the e-gate's cyan line along the bottom of the sign

        float tile = H - 2 * M - 2F, ty = M;
        int gate = be.gate();
        // the booth's part of the sign (number and title) and, over the gate itself, the lane's open/closed state
        float bx0 = gate == 0 ? U : 0, bx1 = gate >= 0 && gate == be.span() - 1 ? W - U : W;
        float x = bx0 + M + 2F;
        String lane = be.lane();
        boolean linked = state != OverheadState.UNLINKED && state != OverheadState.AMBIGUOUS;
        float laneX = -1;
        if (!lane.isEmpty() && linked) {
            DisplayPlane.rect(px, m, x, ty, x + tile, ty + tile, 0.1F, LANE_FRAME, full);
            DisplayPlane.rect(px, m, x + 1.6F, ty + 1.6F, x + tile - 1.6F, ty + tile - 1.6F, 0.5F, PANEL, full);
            laneX = x;
            x += tile + M * 1.5F;
        }
        OverheadFace.Tile t = OverheadFace.tile(state);
        float sx = gate >= 0 ? gate * U + (U - tile) / 2F : x;
        if (gate >= 0) {   // a slim divider between the booth's part and the gate's
            float dx = gate == 0 ? U : gate * U;
            DisplayPlane.rect(px, m, dx - 0.4F, M, dx + 0.4F, H - M, 0.1F, RULE, full);
        }
        DisplayPlane.rect(px, m, sx, ty, sx + tile, ty + tile, 0.1F, t.tile(), full);
        RenderCheckpointDisplay.symbol(px, m, state, sx + tile * 0.18F, ty + tile * 0.18F, tile * 0.64F, t, full);
        if (gate < 0) x += tile + M * 1.5F;

        // quads first, then text (asking for the font's buffer ends the quad buffer)
        if (laneX >= 0) {
            float ls = Math.min(0.78F * tile / Math.max(1F, width(lane)), 0.66F * tile / OverheadFace.LINE);
            text(pose, buffers, lane, laneX + (tile - width(lane) * ls) / 2F, ty + (tile - OverheadFace.LINE * ls) / 2F + 0.6F, ls, 0xFFFFFFFF);
        }
        float avail = bx1 - x - M - 2F;
        String primary = word(langs.get(0), "borderlink.booth.sign");
        int sec = OverheadFace.secondaryIndex(langs.size(), System.currentTimeMillis(), CYCLE_MS);
        String secondary = sec >= 0 ? word(langs.get(sec), "borderlink.booth.sign") : null;
        float p = Math.min(1.45F, avail / Math.max(1F, width(primary)));
        if (secondary == null) {
            text(pose, buffers, primary, x, (H - OverheadFace.LINE * p) / 2F, p, OverheadFace.PRIMARY_TEXT);
        } else {
            p = Math.min(p, 1.2F);
            float q = Math.min(p * 0.78F, avail / Math.max(1F, width(secondary)));
            float total = OverheadFace.LINE * (p + q) + 2F;
            float y = (H - total) / 2F;
            text(pose, buffers, primary, x, y, p, OverheadFace.PRIMARY_TEXT);
            text(pose, buffers, secondary, x, y + OverheadFace.LINE * p + 2F, q, OverheadFace.SECONDARY_TEXT);
        }
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(BlockEntityBoothFascia be) { return true; }

    private static String word(String lang, String key) {
        return TerminalText.INSTANCE.translate(lang, key, List.of());
    }

    private float width(String text) { return font.width(styled(text)); }

    private static FormattedCharSequence styled(String text) {
        return Component.literal(text).withStyle(Style.EMPTY.withFont(RenderCheckpointDisplay.SIGNAGE)).getVisualOrderText();
    }

    private void text(PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color) {
        pose.pushPose();
        pose.translate(0, 0, 1.0F);
        pose.scale(scale, scale, 1F);
        font.drawInBatch(styled(text), x / scale, y / scale, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
