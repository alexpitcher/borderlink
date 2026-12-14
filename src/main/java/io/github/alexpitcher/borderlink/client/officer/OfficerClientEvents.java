package io.github.alexpitcher.borderlink.client.officer;

import io.github.alexpitcher.borderlink.BorderLinkEntities;
import io.github.alexpitcher.borderlink.Init;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Registers the officer's model layer and renderer (client only, mod bus). */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OfficerClientEvents {

    private OfficerClientEvents() {}

    @SubscribeEvent
    public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(OfficerModel.LAYER, OfficerModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BorderLinkEntities.IMMIGRATION_OFFICER.get(), RenderImmigrationOfficer::new);
    }
}
