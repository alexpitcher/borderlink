package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.net.BmsMessage;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who has the Border Management System open, and the checks every request must pass. The client never says who it is or where it
 * stands: the server remembers which workstation it opened the screen from and on every request re-checks, from live state, that the
 * player is still entitled to anything (operator or country administrator), still in that dimension within reach of the block, and that
 * the block is still there. Requests are rate limited so a modified client cannot make the server scan the register in a loop.
 */
public final class BmsSessions {

    static final double MAX_DISTANCE = 24.0;
    static final int MAX_PER_SECOND = 20;

    private record Session(ResourceKey<Level> dimension, BlockPos pos, long windowStart, int inWindow) {
        Session counted(long now) {
            return now - windowStart >= 20 ? new Session(dimension, pos, now, 1) : new Session(dimension, pos, windowStart, inWindow + 1);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private BmsSessions() {}

    public static void open(ServerPlayer player, BlockPos pos) {
        if (!Authorization.actor(player).any()) {
            player.displayClientMessage(Component.translatable("borderlink.bms.restricted"), true);
            return;
        }
        ServerLevel level = player.serverLevel();
        SESSIONS.put(player.getUUID(), new Session(level.dimension(), pos, level.getGameTime(), 0));
        BorderLinkNet.send(player, new BmsMessage(BmsMessage.Kind.OPEN, Optional.empty()));
    }

    public static void close(UUID player) { SESSIONS.remove(player); BmsService.endSession(player); }

    public static void clear() { SESSIONS.clear(); BmsService.endAllSessions(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    public static void handle(ServerPlayer player, BmsRequest request) {
        if (request instanceof BmsRequest.Close) { close(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) return;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        s = s.counted(now);
        SESSIONS.put(player.getUUID(), s);
        if (s.inWindow() > MAX_PER_SECOND) { send(player, BmsResponse.Ack.fail("borderlink.bms.err.too_fast")); return; }
        var actor = Authorization.actor(player);
        if (!actor.any()) { end(player, "borderlink.bms.err.unauthorized"); return; }
        if (!level.dimension().equals(s.dimension()) || player.distanceToSqr(Vec3.atCenterOf(s.pos())) > MAX_DISTANCE * MAX_DISTANCE) { end(player, "borderlink.bms.err.too_far"); return; }
        if (!level.isLoaded(s.pos()) || !level.getBlockState(s.pos()).is(Blocks.BORDER_MANAGEMENT.get())) { end(player, "borderlink.bms.err.block_gone"); return; }
        var server = player.getServer();
        BorderLinkData data = BorderLinkData.get(server);
        var env = new BmsService.Env(System.currentTimeMillis(), level.getGameTime(), e -> phaseOf(server, e));
        BmsResponse response = BmsService.handle(data, actor, request, env);
        if (request instanceof BmsRequest.SetOps ops && response instanceof BmsResponse.Ack a && a.ok()) {
            data.territory().equipment().get(ops.equipment()).ifPresent(e -> {
                var info = DashboardService.info(data, e);
                String name = data.definitions().checkpoint(AutoCheckpoints.idFor(e.id())).map(c -> c.displayName()).orElse(e.id().toString());
                BorderRecorder.notifyGateState(server, data, name, ops.ops(), actor.name(), info.authority());
            });
        }
        if (request instanceof BmsRequest.FacilityOps fo && response instanceof BmsResponse.Ack a && a.ok()) {
            for (UUID lane : data.territory().facilities().membersOf(fo.facility())) data.territory().equipment().get(lane).ifPresent(e -> {
                var info = DashboardService.info(data, e);
                String name = data.definitions().checkpoint(AutoCheckpoints.idFor(e.id())).map(c -> c.displayName()).orElse(e.id().toString());
                BorderRecorder.notifyGateState(server, data, name, fo.ops(), actor.name(), info.authority());
            });
        }
        if (response instanceof BmsResponse.Ack a && !a.ok()) Init.LOGGER.debug("[BorderLink] BMS request from {} refused: {}", player.getGameProfile().getName(), a.key());
        send(player, response);
    }

    private static void send(ServerPlayer player, BmsResponse r) { BorderLinkNet.send(player, new BmsMessage(BmsMessage.Kind.RESPONSE, Optional.of(r))); }

    private static void end(ServerPlayer player, String key) {
        SESSIONS.remove(player.getUUID());
        BmsService.endSession(player.getUUID());
        BorderLinkNet.send(player, new BmsMessage(BmsMessage.Kind.CLOSE, Optional.of(BmsResponse.Ack.fail(key))));
    }

    /** The gate's live phase, or {@code UNLOADED}: never loads a chunk and never guesses. */
    static String phaseOf(net.minecraft.server.MinecraftServer server, Equipment e) {
        ResourceLocation dim = ResourceLocation.tryParse(e.dimension());
        if (dim == null) return "UNLOADED";
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null) return "UNLOADED";
        BlockPos pos = new BlockPos(e.x(), e.y(), e.z());
        if (!level.isLoaded(pos)) return "UNLOADED";
        return level.getBlockEntity(pos) instanceof BlockEntityGateReader g ? g.phase().name() : "UNLOADED";
    }
}
