package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.data.ModelData;

import java.util.List;

/**
 * Draws a gate door cell's two glass leaves and its lit indicators. Leaves are baked models cut from the same
 * Blockbench scene as the static housing; each swings about a hinge inside its housing, driven only by the
 * synchronised {@code PHASE}, so every client animates the same server-authoritative state.
 */
public final class RenderGateDoor implements BlockEntityRenderer<BlockEntityGateDoor> {

    public static final List<ResourceLocation> MODELS = List.of(model("gate_leaf_l"), model("gate_leaf_r"),
            model("gate_indicator_open"), model("gate_indicator_closed"), model("gate_indicator_moving"));

    private static ResourceLocation model(String name) {
        return new ResourceLocation(Init.MOD_ID, "block/" + name);
    }

    /** Hinge axes in block fractions (model units / 16): inside each housing, centred on the leaf line. */
    private static final float HINGE_L_X = 1F / 16, HINGE_R_X = 15F / 16, HINGE_Z = 8F / 16;

    public RenderGateDoor(BlockEntityRendererProvider.Context ctx) {}

    private static int doorTicks() {
        try {
            return BorderLinkConfig.timings().doorTicks();
        } catch (RuntimeException notLoaded) { // server config not synced yet: default length
            return 10;
        }
    }

    @Override
    public void render(BlockEntityGateDoor be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        if (level == null) return;
        var state = be.getBlockState();
        if (!(state.getBlock() instanceof BlockGateDoor)) return;
        DoorPhase phase = state.getValue(BlockGateDoor.PHASE);
        Direction facing = state.getValue(BlockGateDoor.FACING);
        float open = be.progress(phase, level.getGameTime() + partialTick, doorTicks());

        var mm = Minecraft.getInstance().getModelManager();
        var renderer = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        BakedModel leafL = mm.getModel(MODELS.get(0)), leafR = mm.getModel(MODELS.get(1));
        String indicator = phase == DoorPhase.OPEN ? "gate_indicator_open" : phase == DoorPhase.CLOSED ? "gate_indicator_closed" : "gate_indicator_moving";
        BakedModel lit = mm.getModel(model(indicator));

        pose.pushPose();
        // Models are authored for FACING=NORTH; the blockstate rotates them clockwise by this many degrees.
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180) % 360)));
        pose.translate(-0.5, 0, -0.5);

        var glass = buffers.getBuffer(Sheets.translucentCullBlockSheet());
        float angle = 90F * open;
        pose.pushPose();
        pose.translate(HINGE_L_X, 0, HINGE_Z);
        pose.mulPose(Axis.YP.rotationDegrees(-angle));   // tip swings towards +z, back into the housing
        pose.translate(-HINGE_L_X, 0, -HINGE_Z);
        renderer.renderModel(pose.last(), glass, null, leafL, 1F, 1F, 1F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
        pose.pushPose();
        pose.translate(HINGE_R_X, 0, HINGE_Z);
        pose.mulPose(Axis.YP.rotationDegrees(angle));
        pose.translate(-HINGE_R_X, 0, -HINGE_Z);
        renderer.renderModel(pose.last(), glass, null, leafR, 1F, 1F, 1F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();

        // Indicators are emissive: full brightness regardless of the surrounding light.
        renderer.renderModel(pose.last(), buffers.getBuffer(Sheets.solidBlockSheet()), null, lit, 1F, 1F, 1F,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
