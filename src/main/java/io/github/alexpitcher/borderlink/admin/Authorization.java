package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import net.minecraft.server.level.ServerPlayer;

/** Who counts as a BorderLink administrator. Always evaluated on the server, from the live player, never from a packet. */
public final class Authorization {

    private Authorization() {}

    public static boolean isAdmin(ServerPlayer player) {
        var server = player.getServer();
        if (server != null && server.isSingleplayerOwner(player.getGameProfile())) return true;
        return player.hasPermissions(BorderLinkConfig.adminPermissionLevel());
    }

    /** The acting player with everything the server knows about what they may administer (operator status and country grants). */
    public static TerritoryService.Actor actor(ServerPlayer player) {
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(player.getServer());
        return new TerritoryService.Actor(player.getUUID(), player.getGameProfile().getName(), isAdmin(player),
                data.territory().admins().countriesOf(player.getUUID()));
    }
}
