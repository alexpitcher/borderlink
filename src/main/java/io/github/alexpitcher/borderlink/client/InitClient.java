package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.render.RenderGateDoor;
import io.github.alexpitcher.borderlink.render.RenderGateReader;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-only wiring (mirrors MTR's {@code InitClient}). Never referenced from common code. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class InitClient {

    private InitClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            net.minecraft.client.renderer.entity.EntityRenderers.register(io.github.alexpitcher.borderlink.BorderLinkEntities.SEAT.get(),
                    net.minecraft.client.renderer.entity.NoopRenderer::new);
            BlockEntityRenderers.register(BlockEntityTypes.CONSOLE.get(), io.github.alexpitcher.borderlink.render.RenderConsole::new);
            BlockEntityRenderers.register(BlockEntityTypes.GATE_READER.get(), RenderGateReader::new);
            BlockEntityRenderers.register(BlockEntityTypes.PASSPORT_KIOSK.get(), io.github.alexpitcher.borderlink.render.RenderPassportKiosk::new);
            BlockEntityRenderers.register(BlockEntityTypes.GATE_DOOR.get(), RenderGateDoor::new);
            BlockEntityRenderers.register(BlockEntityTypes.CHECKPOINT_DISPLAY.get(), io.github.alexpitcher.borderlink.render.RenderCheckpointDisplay::new);
            BlockEntityRenderers.register(BlockEntityTypes.SECURITY_LIGHT.get(), io.github.alexpitcher.borderlink.render.RenderSecurityLight::new);
            BlockEntityRenderers.register(BlockEntityTypes.SECURITY_BEACON.get(), io.github.alexpitcher.borderlink.render.RenderSecurityBeacon::new);
            BlockEntityRenderers.register(BlockEntityTypes.BOOTH_FASCIA.get(), io.github.alexpitcher.borderlink.render.RenderBoothFascia::new);
            BlockEntityRenderers.register(BlockEntityTypes.BOOTH_DESK.get(), io.github.alexpitcher.borderlink.render.RenderBoothDesk::new);
            BlockEntityRenderers.register(BlockEntityTypes.DECOR_FLAG.get(), io.github.alexpitcher.borderlink.render.RenderDecorFlag::new);
            BlockEntityRenderers.register(BlockEntityTypes.STATION_BOARD.get(), io.github.alexpitcher.borderlink.render.RenderStationBoard::new);
            BlockEntityRenderers.register(BlockEntityTypes.COUNTRY_ADMIN.get(), io.github.alexpitcher.borderlink.client.dashboard.layer.TableRenderer::new);
        });
    }

    /** The animated leaves and lit indicators are not part of any blockstate, so they are baked as additional models. */
    @SubscribeEvent
    public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
        RenderGateDoor.MODELS.forEach(event::register);
        event.register(io.github.alexpitcher.borderlink.client.render.PassportItemRenderer.BODY);
    }

    /** The passport's cover, foil and ribbon are one model tinted from the stack's cosmetic data. */
    @SubscribeEvent
    public static void onItemColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> 0xFF000000 | io.github.alexpitcher.borderlink.item.PassportLook.of(stack).tint(tintIndex),
                io.github.alexpitcher.borderlink.Items.PASSPORT.get());
    }

    @SubscribeEvent
    public static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(TerminalText.INSTANCE);
        event.registerReloadListener(io.github.alexpitcher.borderlink.client.board.BoardVoice.RELOAD);
    }
}
