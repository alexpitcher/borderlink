package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.api.event.RegisterEquipmentTypesEvent;
import io.github.alexpitcher.borderlink.command.BorderLinkCommand;
import io.github.alexpitcher.borderlink.core.territory.EquipmentTypes;
import io.github.alexpitcher.borderlink.data.PresetReloadListener;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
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
        EquipmentTypes types = EquipmentTypes.withBuiltins();
        try {
            MinecraftForge.EVENT_BUS.post(new RegisterEquipmentTypesEvent(types));
        } catch (RuntimeException e) { // one broken addon must not stop the server; its types are simply missing
            Init.LOGGER.error("[BorderLink] an equipment type registration failed: {}", e.toString());
        }
        BorderLinkServices.startServer(types);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        io.github.alexpitcher.borderlink.admin.DashboardSessions.clear();
        io.github.alexpitcher.borderlink.admin.BmsSessions.clear();
        io.github.alexpitcher.borderlink.admin.ImmSessions.clear();
        BorderLinkServices.stopServer();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) io.github.alexpitcher.borderlink.admin.TileService.forget(sp);
        io.github.alexpitcher.borderlink.admin.DashboardSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.BmsSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.ImmSessions.close(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new PresetReloadListener());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        BorderLinkCommand.register(event.getDispatcher());
    }
}
