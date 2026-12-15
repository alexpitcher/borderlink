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
        if (request instanceof Request.ConfigureBooth booth) {   // a booth's settings live in the world (its desk and reader), not in the territory data
            Reply r = configureBooth(player, data, booth);
            if (!r.ok()) Init.LOGGER.debug("[BorderLink] booth settings from {} refused: {}", player.getGameProfile().getName(), r.key());
            reply(player, r);
            return;
        }
        Reply reply = DashboardService.handle(data, BorderLinkServices.presets(), Authorization.actor(player), EquipmentSync.dimensionOf(level), request, System.currentTimeMillis(),
                id -> onlineName(player.getServer(), id));
        if (!reply.ok()) Init.LOGGER.debug("[BorderLink] dashboard request from {} refused: {}", player.getGameProfile().getName(), reply.key());
        reply(player, reply);
    }

    /**
     * Save a staffed booth's settings (and, in the same step, its gate's setup when one comes with them). Everything is checked first, from live
     * state: the settings themselves, that the gate exists in this dimension, that the player may administer it (as for its setup), and that a
     * booth desk serves it. Nothing changes unless all of it holds; a gate setup that the territory rules refuse leaves the booth untouched too.
     */
    public static Reply configureBooth(ServerPlayer player, BorderLinkData data, Request.ConfigureBooth r) {
        String problem = r.booth().problem();
        if (problem != null) return Reply.fail(problem);
        if (r.gate() != null && !r.gate().equipmentId().equals(r.equipmentId())) return Reply.fail("borderlink.dash.err.unknown_equipment");
        Equipment e = data.territory().equipment().get(r.equipmentId()).orElse(null);
        ServerLevel level = player.serverLevel();
        if (e == null || !e.type().equals(BuiltinEquipmentTypes.GATE) || !e.dimension().equals(EquipmentSync.dimensionOf(level))) return Reply.fail("borderlink.dash.err.unknown_equipment");
        BlockPos pos = new BlockPos(e.x(), e.y(), e.z());
        if (!mayConfigureGate(player, pos)) return Reply.fail("borderlink.dash.err.unauthorized");
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof io.github.alexpitcher.borderlink.block.BlockEntityGateReader reader)
                || !r.equipmentId().equals(reader.equipmentId()) || reader.boothDesk() == null) return Reply.fail("borderlink.dash.err.not_a_booth");
        if (r.gate() != null) {
            Reply g = DashboardService.handle(data, BorderLinkServices.presets(), Authorization.actor(player), EquipmentSync.dimensionOf(level), r.gate(), System.currentTimeMillis(),
                    id -> onlineName(player.getServer(), id));
            if (!g.ok()) return g;
        }
        reader.setLaneLabel(r.booth().cleanLabel());
        reader.boothDesk().apply(r.booth());
        return Reply.ok("borderlink.dash.ok.booth_saved");
    }

    /** The snapshot's gates that are staffed booths carry their settings (read from the world, only where it is loaded). */
    private static DashboardSnapshot withBooths(net.minecraft.server.MinecraftServer server, DashboardSnapshot s) {
        List<DashboardSnapshot.EquipmentInfo> out = new ArrayList<>(s.equipment().size());
        boolean any = false;
        for (DashboardSnapshot.EquipmentInfo e : s.equipment()) {
            DashboardSnapshot.EquipmentInfo next = e;
            if (e.type().equals(BuiltinEquipmentTypes.GATE)) {
                ResourceLocation dim = ResourceLocation.tryParse(e.dimension());
                ServerLevel level = dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
                BlockPos pos = new BlockPos(e.x(), e.y(), e.z());
                if (level != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof io.github.alexpitcher.borderlink.block.BlockEntityGateReader reader
                        && reader.boothSettings() != null) {
                    next = e.withBooth(reader.boothSettings());
                    any = true;
                }
            }
            out.add(next);
        }
        return !any ? s : new DashboardSnapshot(s.revision(), s.dimension(), s.playerX(), s.playerZ(), s.viewer(), s.countries(), s.presets(), s.regions(),
                out, s.equipmentTruncated(), s.players(), s.audit(), s.passportsAcrossDimensions());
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
        return withBooths(server, DashboardService.snapshot(data, BorderLinkServices.presets(), Authorization.actor(player), EquipmentSync.dimensionOf(player.serverLevel()),
                player.blockPosition().getX(), player.blockPosition().getZ(), online, e -> blockStillThere(server, e)));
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
