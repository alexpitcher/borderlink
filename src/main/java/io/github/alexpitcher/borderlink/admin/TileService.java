package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.compat.TileSource;
import io.github.alexpitcher.borderlink.compat.TransitSources;
import io.github.alexpitcher.borderlink.core.dashboard.TileGrid;
import io.github.alexpitcher.borderlink.core.dashboard.TileLimiter;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.TileCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

/**
 * Answers the dashboard map's requests for railway outside the area the railway mod streams to the player. Only people who may
 * open the dashboard at all can ask; a request names a grid cell (the server picks the radius), one at a time per player with
 * a gap between, answered in the player's own dimension, and the tile is size-capped on the wire ({@link TileCodec}).
 */
public final class TileService {

    public static final int OK = 0, BUSY = 1, DENIED = 2, UNAVAILABLE = 3, FAILED = 4;

    static final TileLimiter LIMITER = new TileLimiter(1_000, 20_000);
    private static TileSource source;
    private static boolean probed;

    private TileService() {}

    private static synchronized TileSource source() {
        if (!probed) {
            probed = true;
            try {
                var mod = ModList.get().getModContainerById(TransitSources.MTR_ID);
                if (mod.isPresent() && TransitSources.parseMajor(mod.get().getModInfo().getVersion().toString()) == TransitSources.MTR_MAJOR) {
                    source = new io.github.alexpitcher.borderlink.compat.mtr.MtrTiles();
                }
            } catch (Throwable t) {
                Init.LOGGER.warn("Minecraft Transit Railway is installed but distant map tiles cannot use it", t);
            }
        }
        return source;
    }

    public static void handle(ServerPlayer player, int cx, int cz) {
        String dim = player.serverLevel().dimension().location().toString();
        if (!Authorization.actor(player).any() || !TileGrid.valid(cx, cz)) { reply(player, cx, cz, DENIED, dim, null); return; }
        TileSource s = source();
        if (s == null) { reply(player, cx, cz, UNAVAILABLE, dim, null); return; }
        if (!LIMITER.tryAcquire(player.getUUID(), System.currentTimeMillis())) { reply(player, cx, cz, BUSY, dim, null); return; }
        s.request(player.server, player.serverLevel(), cx, cz,
                map -> { LIMITER.done(player.getUUID()); reply(player, cx, cz, OK, dim, new TileCodec.Tile(map, false)); },
                () -> { LIMITER.done(player.getUUID()); reply(player, cx, cz, FAILED, dim, null); });
    }

    private static void reply(ServerPlayer player, int cx, int cz, int status, String dim, TileCodec.Tile tile) {
        if (player.hasDisconnected()) return;
        BorderLinkNet.send(player, new BorderLinkNet.TileMessage(cx, cz, status, dim, tile));
    }

    public static void forget(ServerPlayer player) { LIMITER.forget(player.getUUID()); }
}
