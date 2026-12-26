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
        io.github.alexpitcher.borderlink.block.BoardFeed.clear();
        io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.clear();
        io.github.alexpitcher.borderlink.block.BlockEntityStationBoard.forgetSpoken();
        io.github.alexpitcher.borderlink.admin.DashboardSessions.clear();
        io.github.alexpitcher.borderlink.admin.BmsSessions.clear();
        io.github.alexpitcher.borderlink.admin.ImmSessions.clear();
        io.github.alexpitcher.borderlink.admin.TimetableSessions.clear();
        io.github.alexpitcher.borderlink.admin.CancellationSync.reset();
        io.github.alexpitcher.borderlink.admin.PassengerSessions.clear();
        io.github.alexpitcher.borderlink.admin.SecuritySessions.clear();
        BorderLinkServices.stopServer();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) io.github.alexpitcher.borderlink.admin.TileService.forget(sp);
        io.github.alexpitcher.borderlink.admin.DashboardSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.BmsSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.ImmSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.TimetableSessions.close(event.getEntity().getUUID());
        io.github.alexpitcher.borderlink.admin.PassengerSessions.close(event.getEntity().getUUID());
    }

    /** A passenger's own expiry reminders: once on login. (The periodic check below catches a passport that runs low while they play.) */
    @SubscribeEvent
    public static void onPlayerLoggedIn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) { remind(sp); io.github.alexpitcher.borderlink.admin.CancellationSync.sendTo(sp); }
    }

    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        var server = event.getServer();
        if (server.getTickCount() % 20 == 0) {   // cheap: returns at once with nothing cancelled and no screen open
            io.github.alexpitcher.borderlink.admin.TimetableService.tick(server);
            io.github.alexpitcher.borderlink.admin.TimetableSessions.tick(server);
            io.github.alexpitcher.borderlink.admin.CancellationSync.tick(server);
        }
        if (server.getTickCount() % 1200 != 0) return;   // once a minute; each reminder is claimed once ever, so this never repeats one
        BorderLinkData.get(server).tickets().expire(server.overworld().getGameTime());   // unused tickets lapse (#176); no-op while there are none
        for (var sp : server.getPlayerList().getPlayers()) remind(sp);
    }

    private static void remind(net.minecraft.server.level.ServerPlayer sp) {
        BorderLinkData data = BorderLinkData.get(sp.getServer());
        var due = io.github.alexpitcher.borderlink.admin.PassengerReminders.claimDue(data.passports(), sp.getUUID(), sp.serverLevel().getGameTime());
        if (due.isEmpty()) return;
        BorderLinkData.flush(sp.getServer());   // the claim is part of the saved state: a restart must not re-send it
        for (var d : due) {
            String country = data.definitions().country(d.passport().countryId()).map(c -> c.displayName()).orElse(d.passport().countryId());
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable(d.stage() == io.github.alexpitcher.borderlink.core.registry.PassengerPrefs.Stage.EXPIRED
                    ? "borderlink.pass.reminder.expired" : "borderlink.pass.reminder.expiring", d.passport().serial(), country, Long.toString(Math.max(0, d.daysLeft()))), false);
        }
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
