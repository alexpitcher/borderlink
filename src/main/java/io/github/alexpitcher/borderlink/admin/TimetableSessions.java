package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.timetable.TimetableFilter;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.TimetableMessage;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who has the Railway Services screen open and the checks every request passes (the discipline of {@link ImmSessions}): the screen is part of the
 * country dashboard, the server remembers the block it was opened from and re-checks on every request that the player still administers something,
 * is still in that dimension within reach, and that the block is still there. Rate limited.
 *
 * <p>Every answer, and above all every cancel and reinstate, is decided on a fresh read of the timetable taken for that request; the client's list is
 * only what the server last showed. One read is in flight per player at a time and a read the timetable source never answers is given up on after
 * {@link #TIMEOUT_TICKS}, so a stalled source cannot leave a screen waiting or change a cancellation.
 */
public final class TimetableSessions {

    static final double MAX_DISTANCE = 24.0;
    static final int MAX_PER_SECOND = 10;
    static final long TIMEOUT_TICKS = 100;

    private static final class Session {
        final ResourceKey<Level> dimension;
        final BlockPos pos;
        TimetableFilter filter = TimetableFilter.ANY;
        long windowStart;
        int inWindow;
        long pendingSince = -1;   // game tick the read in flight was asked for, or -1
        Session(ResourceKey<Level> d, BlockPos p, long now) { dimension = d; pos = p; windowStart = now; }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private TimetableSessions() {}

    public static void close(UUID player) { SESSIONS.remove(player); }

    public static void clear() { SESSIONS.clear(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    /** From the open country dashboard. Refused unless the player has a live dashboard session and still administers something. */
    public static void open(ServerPlayer player, CompoundTag args) {
        var at = DashboardSessions.positionOf(player.getUUID());
        if (at.isEmpty() || !Authorization.actor(player).any()) { send(player, TimetableMessage.Kind.CLOSE, closeBody("borderlink.timetable.err.unauthorized")); return; }
        Session s = new Session(at.get().dimension(), at.get().pos(), player.serverLevel().getGameTime());
        s.filter = filterOf(args);
        SESSIONS.put(player.getUUID(), s);
        refresh(player, s, TimetableMessage.Kind.OPEN, null);
    }

    public static void handle(ServerPlayer player, String op, CompoundTag args) {
        if (op.equals("close")) { close(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) return;
        ServerLevel level = player.serverLevel();
        long tick = level.getGameTime();
        if (tick - s.windowStart >= 20) { s.windowStart = tick; s.inWindow = 0; }
        if (++s.inWindow > MAX_PER_SECOND) { send(player, TimetableMessage.Kind.ACK, TimetableApi.ack(false, "borderlink.timetable.err.too_fast")); return; }
        if (!Authorization.actor(player).any()) { end(player, "borderlink.timetable.err.unauthorized"); return; }
        if (!level.dimension().equals(s.dimension) || player.distanceToSqr(Vec3.atCenterOf(s.pos)) > MAX_DISTANCE * MAX_DISTANCE) { end(player, "borderlink.timetable.err.too_far"); return; }
        if (!level.isLoaded(s.pos) || !level.getBlockState(s.pos).is(Blocks.COUNTRY_ADMIN.get())) { end(player, "borderlink.timetable.err.block_gone"); return; }
        if (s.pendingSince >= 0) { send(player, TimetableMessage.Kind.ACK, TimetableApi.ack(false, "borderlink.timetable.err.busy")); return; }
        switch (op) {
            case "view" -> { s.filter = filterOf(args); refresh(player, s, TimetableMessage.Kind.VIEW, null); }
            case "cancel", "reinstate" -> refresh(player, s, TimetableMessage.Kind.VIEW, args.copy().merge(opMarker(op)));
            default -> { }
        }
    }

    /** Takes a fresh read, applies the change (if any) against it, and answers with the new view. */
    private static void refresh(ServerPlayer player, Session s, TimetableMessage.Kind kind, CompoundTag change) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = player.getServer();
        UUID id = player.getUUID();
        s.pendingSince = level.getGameTime();
        TimetableService.fetchAround(level, s.pos.getX(), s.pos.getZ(), read -> server.execute(() -> {
            Session now = SESSIONS.get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (now != s || p == null) return;   // closed, replaced or gone while the read was out
            s.pendingSince = -1;
            if (!Authorization.actor(p).any()) { end(p, "borderlink.timetable.err.unauthorized"); return; }
            BorderLinkData data = BorderLinkData.get(server);
            var ctx = new TimetableApi.Ctx(data, Authorization.actor(p), read.nowMs(), read.rows(), TimetableService.available());
            if (change != null) {
                CompoundTag ack = change.getBoolean("__cancel") ? TimetableApi.cancel(ctx, change) : TimetableApi.reinstate(ctx, change);
                if (ack.getBoolean("ok")) BorderLinkData.flush(server);
                else Init.LOGGER.debug("[BorderLink] timetable change from {} refused: {}", p.getGameProfile().getName(), ack.getString("key"));
                send(p, TimetableMessage.Kind.ACK, ack);
            }
            CompoundTag body = TimetableApi.view(ctx, s.filter);
            body.putLong("wall", System.currentTimeMillis());
            send(p, kind, body);
        }));
    }

    /** A read the source never answers is given up on, and the screen told. Nothing was changed by it. */
    public static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        for (var e : SESSIONS.entrySet()) {
            Session s = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || s.pendingSince < 0) continue;
            if (p.serverLevel().getGameTime() - s.pendingSince >= TIMEOUT_TICKS) {
                s.pendingSince = -1;
                send(p, TimetableMessage.Kind.ACK, TimetableApi.ack(false, "borderlink.timetable.err.timeout"));
            }
        }
    }

    private static CompoundTag opMarker(String op) { CompoundTag t = new CompoundTag(); t.putBoolean("__cancel", op.equals("cancel")); return t; }

    private static TimetableFilter filterOf(CompoundTag a) {
        return new TimetableFilter(a.getString("text"), a.getString("station"), a.getString("route"), a.getString("platform"));
    }

    private static CompoundTag closeBody(String key) { CompoundTag t = new CompoundTag(); t.putBoolean("ok", false); t.putString("key", key); return t; }

    private static void send(ServerPlayer p, TimetableMessage.Kind kind, CompoundTag body) { BorderLinkNet.send(p, new TimetableMessage(kind, body)); }

    private static void end(ServerPlayer p, String key) {
        SESSIONS.remove(p.getUUID());
        send(p, TimetableMessage.Kind.CLOSE, closeBody(key));
    }
}
