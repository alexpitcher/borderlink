package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.ImmMessage;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who has an immigration screen open, and the checks every request must pass (the same discipline as the dashboard and the BMS):
 * the client never says who it is, what it may administer or where it stands. The server remembers which block it opened the screen
 * from, and on every request re-checks from live state that the player is still entitled (for the admin screens: still an
 * administrator of something), still in that dimension within reach, and that the block is still there. Rate limited.
 *
 * <p>The admin screens are opened from the country dashboard the player already has open (they are part of it); the kiosk screen
 * from a passport kiosk, and issues authorizations of the kiosk's own country only.
 */
public final class ImmSessions {

    static final double MAX_DISTANCE = 24.0;
    static final int MAX_PER_SECOND = 20;

    private enum Context { ADMIN, KIOSK }

    private record Session(Context context, ResourceKey<Level> dimension, BlockPos pos, String kioskCountry, long windowStart, int inWindow) {
        Session counted(long now) {
            return now - windowStart >= 20 ? new Session(context, dimension, pos, kioskCountry, now, 1) : new Session(context, dimension, pos, kioskCountry, windowStart, inWindow + 1);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private ImmSessions() {}

    /** From the open country dashboard. Refused unless the player has a live dashboard session and still administers something. */
    public static void openAdmin(ServerPlayer player, String countryId) {
        var at = DashboardSessions.positionOf(player.getUUID());
        if (at.isEmpty() || !Authorization.actor(player).any()) { send(player, ImmMessage.Kind.CLOSE, closeBody("borderlink.imm.err.unauthorized")); return; }
        ServerLevel level = player.serverLevel();
        SESSIONS.put(player.getUUID(), new Session(Context.ADMIN, at.get().dimension(), at.get().pos(), "", level.getGameTime(), 0));
        send(player, ImmMessage.Kind.OPEN_ADMIN, ImmApi.view(ctx(player, Context.ADMIN, ""), countryId).body());
    }

    /** From a passport kiosk bound to {@code countryId}. */
    public static void openKiosk(ServerPlayer player, BlockPos pos, String countryId) {
        ServerLevel level = player.serverLevel();
        SESSIONS.put(player.getUUID(), new Session(Context.KIOSK, level.dimension(), pos, countryId, level.getGameTime(), 0));
        send(player, ImmMessage.Kind.OPEN_KIOSK, ImmApi.kiosk(ctx(player, Context.KIOSK, countryId), "k_view", new CompoundTag()).get(0).body());
    }

    public static void close(UUID player) { SESSIONS.remove(player); }

    public static void clear() { SESSIONS.clear(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    public static void handle(ServerPlayer player, String op, CompoundTag args) {
        if (op.equals("close")) { close(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) return;
        ServerLevel level = player.serverLevel();
        s = s.counted(level.getGameTime());
        SESSIONS.put(player.getUUID(), s);
        if (s.inWindow() > MAX_PER_SECOND) { send(player, ImmMessage.Kind.ACK, tooFast()); return; }
        if (s.context() == Context.ADMIN && !Authorization.actor(player).any()) { end(player, "borderlink.imm.err.unauthorized"); return; }
        if (!level.dimension().equals(s.dimension()) || player.distanceToSqr(Vec3.atCenterOf(s.pos())) > MAX_DISTANCE * MAX_DISTANCE) { end(player, "borderlink.imm.err.too_far"); return; }
        var block = s.context() == Context.ADMIN ? Blocks.COUNTRY_ADMIN.get() : Blocks.PASSPORT_KIOSK.get();
        if (!level.isLoaded(s.pos()) || !level.getBlockState(s.pos()).is(block)) { end(player, "borderlink.imm.err.block_gone"); return; }
        ImmApi.Ctx ctx = ctx(player, s.context(), s.kioskCountry());
        List<ImmApi.Out> out = s.context() == Context.ADMIN ? ImmApi.admin(ctx, op, args) : ImmApi.kiosk(ctx, op, args);
        boolean changed = false;
        for (ImmApi.Out o : out) {
            if (o.kind() == ImmApi.Kind.ACK && o.body().getBoolean("ok")) changed = true;
            send(player, switch (o.kind()) { case VIEW -> ImmMessage.Kind.VIEW; case PREVIEW -> ImmMessage.Kind.PREVIEW; case ACK -> ImmMessage.Kind.ACK; }, o.body());
        }
        if (changed) BorderLinkData.flush(player.getServer());   // a granted or revoked authorization, an agreed pact, a saved policy: durable before the next gate tap
        else if (!out.isEmpty() && out.get(0).kind() == ImmApi.Kind.ACK) Init.LOGGER.debug("[BorderLink] immigration request {} from {} refused: {}", op, player.getGameProfile().getName(), out.get(0).body().getString("key"));
    }

    private static ImmApi.Ctx ctx(ServerPlayer player, Context context, String kioskCountry) {
        var server = player.getServer();
        BorderLinkData data = BorderLinkData.get(server);
        var actor = context == Context.ADMIN ? Authorization.actor(player)
                : new TerritoryService.Actor(player.getUUID(), player.getGameProfile().getName(), false, java.util.Set.of());   // a traveller is never an administrator here
        List<UUID> online = server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList();
        return new ImmApi.Ctx(data, actor, System.currentTimeMillis(), player.serverLevel().getGameTime(), kioskCountry,
                id -> Optional.ofNullable(server.getPlayerList().getPlayer(id)).map(p -> p.getGameProfile().getName()), online);
    }

    private static CompoundTag tooFast() { CompoundTag t = new CompoundTag(); t.putBoolean("ok", false); t.putString("key", "borderlink.imm.err.too_fast"); return t; }

    private static CompoundTag closeBody(String key) { CompoundTag t = new CompoundTag(); t.putBoolean("ok", false); t.putString("key", key); return t; }

    private static void send(ServerPlayer p, ImmMessage.Kind kind, CompoundTag body) { BorderLinkNet.send(p, new ImmMessage(kind, body)); }

    private static void end(ServerPlayer p, String key) {
        SESSIONS.remove(p.getUUID());
        send(p, ImmMessage.Kind.CLOSE, closeBody(key));
    }
}
