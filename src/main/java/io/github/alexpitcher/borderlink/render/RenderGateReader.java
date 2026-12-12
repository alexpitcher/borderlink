package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.TerminalText;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Draws the pedestal's live status on its screen face, one block of text per configured language, first language
 * on top (default French, then English). State is conveyed by wording and a leading symbol, never by colour alone.
 */
public final class RenderGateReader implements BlockEntityRenderer<BlockEntityGateReader> {

    private static final float SCALE = 0.0085F;
    /** Text area on the screen face, in font pixels at {@link #SCALE}. Face is 14px wide = 0.875 block. */
    private static final int WIDTH = 100;

    private final Font font;

    public RenderGateReader(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    @Override
    public void render(BlockEntityGateReader be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction screen = be.getBlockState().getValue(BlockGateReader.FACING).getOpposite();
        List<String> langs = BorderLinkConfig.terminalLanguages();
        boolean refusal = be.displayKey().startsWith("borderlink.denial.");
        boolean ok = be.displayKey().equals("borderlink.status.approved") || be.displayKey().equals("borderlink.status.crossed");
        String symbol = refusal ? "✖ " : ok ? "✔ " : be.displayPhase().equals(GatePhase.OUT_OF_SERVICE.name()) ? "⚠ " : "";

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-screen.toYRot()));
        pose.translate(0.0, 17.0 / 16.0, 5.0 / 16.0 + 0.002);
        pose.scale(SCALE, -SCALE, SCALE);

        List<FormattedCharSequence> lines = new java.util.ArrayList<>();
        List<Boolean> gapAfter = new java.util.ArrayList<>();
        for (String code : langs) {
            String text = symbol + TerminalText.INSTANCE.translate(code, be.displayKey(), be.displayArgs());
            var split = font.split(Component.literal(text), WIDTH);
            for (int i = 0; i < split.size(); i++) {
                lines.add(split.get(i));
                gapAfter.add(i == split.size() - 1);
            }
        }
        int total = lines.size() * 9 + (int) gapAfter.stream().filter(g -> g).count() * 3;
        float y = -total / 2.0F;
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            font.drawInBatch(line, -font.width(line) / 2.0F, y, refusal ? 0xFF8888 : 0xFFFFFF, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            y += 9 + (gapAfter.get(i) ? 3 : 0);
        }
        pose.popPose();
    }

}
