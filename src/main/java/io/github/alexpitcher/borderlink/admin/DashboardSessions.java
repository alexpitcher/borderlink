package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.DashboardMessage;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who has the dashboard open, and the checks every request must pass. The client never says "I am an admin" or "I am at
 * this block": the server remembers which Country Administration block it opened the screen from, and on every request
 * re-checks, from live state, that the player is still an administrator, still in that dimension and within reach of the
 * block, and that the block is still there. Requests are also rate-limited so a modified client cannot make the server
 * rebuild snapshots in a loop.
 */
public final class DashboardSessions {

    /** How far (blocks) an admin may wander from the block while the dashboard is open. */
    static final double MAX_DISTANCE = 24.0;
    /** At most this many requests per second per player. */
    static final int MAX_PER_SECOND = 20;

    private record Session(ResourceKey<Level> dimension, BlockPos pos, long windowStart, int inWindow) {
        Session counted(long now) {
            return now - windowStart >= 20 ? new Session(dimension, pos, now, 1) : new Session(dimension, pos, windowStart, inWindow + 1);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private DashboardSessions() {}

    /** Right-click on the administration block. Non-admins are told, and nothing is opened. */
    public static void open(ServerPlayer player, BlockPos pos) { open(player, pos, java.util.Optional.empty()); }

    /** Right-click on a gate reader by an administrator: the dashboard opens with that gate's setup screen on top. */
    public static boolean openForGate(ServerPlayer player, BlockPos readerPos) {
        if (!mayConfigureGate(player, readerPos)) return false;
        open(player, readerPos, java.util.Optional.of(readerPos));
        return true;
    }

    /** Only someone who administers the country the gate stands in (or an operator) may be offered its setup; the server still re-checks every Apply. */
    public static boolean mayConfigureGate(ServerPlayer player, BlockPos readerPos) {
        var actor = Authorization.actor(player);
        if (!actor.any()) return false;
        if (actor.authorized()) return true;
        BorderLinkData data = BorderLinkData.get(player.getServer());
        String dim = EquipmentSync.dimensionOf(player.serverLevel());
        return data.territory().equipment().all().stream()
                .filter(e -> e.type().equals(BuiltinEquipmentTypes.GATE) && e.dimension().equals(dim)
                        && e.x() == readerPos.getX() && e.y() == readerPos.getY() && e.z() == readerPos.getZ())
                .findFirst()
                .map(e -> BuiltinEquipmentTypes.locationOf(data.territory().map(), e).map(actor::canAdminister).orElse(false))
                .orElse(false);
    }

    private static void open(ServerPlayer player, BlockPos pos, Optional<BlockPos> focus) {
        if (!Authorization.actor(player).any()) {
            player.displayClientMessage(Component.translatable("borderlink.dash.restricted"), true);
            return;
        }
        ServerLevel level = player.serverLevel();
        SESSIONS.put(player.getUUID(), new Session(level.dimension(), pos, level.getGameTime(), 0));
        BorderLinkNet.send(player, new DashboardMessage(DashboardMessage.Kind.OPEN, Optional.of(snapshotFor(player)), Optional.empty(), focus));
    }

    /** Called when the player closes the screen or leaves. */
    public static void close(UUID player) { SESSIONS.remove(player); }

    public static void clear() { SESSIONS.clear(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    /** Where a player's dashboard was opened (the immigration screens, which are part of the dashboard, are tied to the same block). */
    public record Located(ResourceKey<Level> dimension, BlockPos pos) {}

    public static Optional<Located> positionOf(UUID player) {
        Session s = SESSIONS.get(player);
        return s == null ? Optional.empty() : Optional.of(new Located(s.dimension(), s.pos()));
    }

    public static void handle(ServerPlayer player, Request request) {
        if (request instanceof Request.Close) { close(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) return;                        // never opened here: ignore silently, nothing to answer to
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        s = s.counted(now);
        SESSIONS.put(player.getUUID(), s);
        if (s.inWindow() > MAX_PER_SECOND) {
            reply(player, Reply.fail("borderlink.dash.err.too_fast"));
            return;
        }
        if (!Authorization.actor(player).any()) { end(player, "borderlink.dash.err.unauthorized"); return; }
        if (!level.dimension().equals(s.dimension()) || player.distanceToSqr(Vec3.atCenterOf(s.pos())) > MAX_DISTANCE * MAX_DISTANCE) {
            end(player, "borderlink.dash.err.too_far");
            return;
        }
        if (!level.isLoaded(s.pos()) || !(level.getBlockState(s.pos()).is(Blocks.COUNTRY_ADMIN.get()) || level.getBlockState(s.pos()).is(Blocks.GATE_READER.get()))) {
            end(player, "borderlink.dash.err.block_gone");
            return;
        }
        BorderLinkData data = BorderLinkData.get(player.getServer());
        Reply reply = DashboardService.handle(data, BorderLinkServices.presets(), Authorization.actor(player), request, System.currentTimeMillis(),
                id -> onlineName(player.getServer(), id));
        if (!reply.ok()) Init.LOGGER.debug("[BorderLink] dashboard request from {} refused: {}", player.getGameProfile().getName(), reply.key());
        reply(player, reply);
    }

    private static void reply(ServerPlayer player, Reply reply) {
        BorderLinkNet.send(player, new DashboardMessage(DashboardMessage.Kind.UPDATE, Optional.of(snapshotFor(player)), Optional.of(reply)));
    }

    private static void end(ServerPlayer player, String key) {
        SESSIONS.remove(player.getUUID());
        BorderLinkNet.send(player, new DashboardMessage(DashboardMessage.Kind.CLOSE, Optional.empty(), Optional.of(Reply.fail(key))));
    }

    public static DashboardSnapshot snapshotFor(ServerPlayer player) {
        var server = player.getServer();
        BorderLinkData data = BorderLinkData.get(server);
        List<DashboardSnapshot.PlayerInfo> online = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) online.add(new DashboardSnapshot.PlayerInfo(p.getUUID(), p.getGameProfile().getName()));
        return DashboardService.snapshot(data, BorderLinkServices.presets(), Authorization.actor(player), EquipmentSync.dimensionOf(player.serverLevel()),
                player.blockPosition().getX(), player.blockPosition().getZ(), online, e -> blockStillThere(server, e));
    }

    /** Only players who are online right now can be named: the server, not the client, supplies the name that is stored. */
    private static Optional<String> onlineName(net.minecraft.server.MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? Optional.empty() : Optional.of(p.getGameProfile().getName());
    }

    /** True unless the machine's chunk is loaded and the block that should be there is not. Never loads a chunk. */
    static boolean blockStillThere(net.minecraft.server.MinecraftServer server, Equipment e) {
        ResourceLocation dim = ResourceLocation.tryParse(e.dimension());
        if (dim == null) return true;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null) return true;               // dimension not present (datapack removed?): keep the record, do not guess
        BlockPos pos = new BlockPos(e.x(), e.y(), e.z());
        if (!level.isLoaded(pos)) return true;
        if (e.type().equals(BuiltinEquipmentTypes.GATE)) return level.getBlockState(pos).is(Blocks.GATE_READER.get());
        if (e.type().equals(BuiltinEquipmentTypes.KIOSK)) return level.getBlockState(pos).is(Blocks.PASSPORT_KIOSK.get());
        return true;                                  // an addon's type: its own block-removal hook is responsible
    }
}
