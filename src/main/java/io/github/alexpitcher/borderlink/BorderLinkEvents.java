package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.command.BorderLinkCommand;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus (game) events. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class BorderLinkEvents {

    private BorderLinkEvents() {}

    /** Repair or refuse damaged/newer data before anything reads it (see {@link BorderLinkData#preflight}). */
    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        BorderLinkData.preflight(event.getServer());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        BorderLinkCommand.register(event.getDispatcher());
    }
}
