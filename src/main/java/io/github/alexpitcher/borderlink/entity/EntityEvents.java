package io.github.alexpitcher.borderlink.entity;

import io.github.alexpitcher.borderlink.BorderLinkEntities;
import io.github.alexpitcher.borderlink.Init;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Common-side entity wiring (attributes). The renderer and model are client-only; see {@code client.officer}. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EntityEvents {

    private EntityEvents() {}

    @SubscribeEvent
    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(BorderLinkEntities.IMMIGRATION_OFFICER.get(), ImmigrationOfficer.attributes().build());
    }
}
