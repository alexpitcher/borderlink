package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.block.BlockEntitySecurityDevice;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The authorised controls of one security device (#65): who has a device screen open, and the checks every request must pass. The client says only which
 * button was pressed; the server remembers which block it opened the screen from and re-checks from live state on every request that the player still administers
 * something, is in that dimension within reach, and the device is still there. Binding, test, silence and reset go through {@link SecurityDevices}, which checks authority
 * over what the device serves and writes the audit. Rate limited. Nothing here can touch the ledger, a passport decision or an acknowledgement.
 */
public final class SecuritySessions {

    static final double MAX_DISTANCE = 8.0;
    static final int MAX_PER_SECOND = 10;
    static final int LIST_CAP = 40;

    private record Session(String dimension, BlockPos pos, long windowStart, int inWindow) {
        Session counted(long now) { return now - windowStart >= 20 ? new Session(dimension, pos, now, 1) : new Session(dimension, pos, windowStart, inWindow + 1); }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private SecuritySessions() {}

    public static void clear() { SESSIONS.clear(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    private static BlockEntitySecurityDevice deviceAt(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof BlockEntitySecurityDevice d ? d : null;
    }

    /** Right-click with an empty hand. Only someone who administers something gets the screen. */
    public static void open(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        BlockEntitySecurityDevice d = deviceAt(level, pos);
        if (d == null || !Authorization.actor(player).any()) return;
        SESSIONS.put(player.getUUID(), new Session(EquipmentSync.dimensionOf(level), pos.immutable(), level.getGameTime(), 0));
        BorderLinkNet.send(player, new BorderLinkNet.SecurityMessage("open", view(player, level, pos, d, "")));
    }

    public static void handle(ServerPlayer player, BlockPos pos, String op, CompoundTag args) {
        if (op.equals("close")) { SESSIONS.remove(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        ServerLevel level = player.serverLevel();
        if (s == null || !s.pos().equals(pos)) return;
        s = s.counted(level.getGameTime());
        SESSIONS.put(player.getUUID(), s);
        if (s.inWindow() > MAX_PER_SECOND) return;
        BlockEntitySecurityDevice d = deviceAt(level, pos);
        var actor = Authorization.actor(player);
        if (d == null || !actor.any() || !EquipmentSync.dimensionOf(level).equals(s.dimension()) || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_DISTANCE * MAX_DISTANCE) {
            SESSIONS.remove(player.getUUID());
            BorderLinkNet.send(player, new BorderLinkNet.SecurityMessage("close", new CompoundTag()));
            return;
        }
        BorderLinkData data = BorderLinkData.get(player.getServer());
        String ack = "";
        switch (op) {
            case "bind_lane" -> {
                DeviceBinding wanted = DeviceBinding.kindOfId(DeviceBinding.Kind.LANE, args.getString("id"));
                ack = wanted.bound() ? bind(player, level, data, actor, d, wanted) : "borderlink.security.err.no_such_lane";   // a malformed id is never an unbind
            }
            case "bind_checkpoint" -> ack = args.getString("id").isEmpty() ? "borderlink.security.err.no_such_checkpoint" : bind(player, level, data, actor, d, DeviceBinding.checkpoint(args.getString("id")));
            case "clear" -> ack = bind(player, level, data, actor, d, DeviceBinding.NONE);
            case "test", "silence", "reset" -> ack = control(level, data, actor, d, op);
            default -> { }   // "refresh" and anything unknown: just the current view
        }
        d.revalidate();
        BorderLinkNet.send(player, new BorderLinkNet.SecurityMessage("view", view(player, level, pos, d, ack)));
    }

    private static String bind(ServerPlayer player, ServerLevel level, BorderLinkData data, TerritoryService.Actor actor, BlockEntitySecurityDevice d, DeviceBinding wanted) {
        var r = SecurityDevices.bind(data, actor, EquipmentSync.dimensionOf(level), d.binding(), wanted, System.currentTimeMillis());
        if (r.ok()) { d.setBinding(wanted); BorderLinkData.flush(player.getServer()); }
        return r.key() + (r.args().isEmpty() ? "" : "|" + r.args().get(0));
    }

    private static String control(ServerLevel level, BorderLinkData data, TerritoryService.Actor actor, BlockEntitySecurityDevice d, String what) {
        if (!SecurityDevices.mayControl(data, actor, d.binding())) return "borderlink.security.err.denied";
        long now = level.getGameTime();
        var b = d.binding();
        switch (what) {
            case "test" -> d.startTest(now);
            case "silence" -> {
                if (b.kind() == DeviceBinding.Kind.LANE && b.laneId() != null) SecurityAlarms.board().silenceLane(b.laneId(), now);
                else if (b.kind() == DeviceBinding.Kind.CHECKPOINT) SecurityAlarms.board().silenceCheckpoint(b.targetId(), now);
            }
            default -> {
                d.cancelTest();
                if (b.kind() == DeviceBinding.Kind.LANE && b.laneId() != null) SecurityAlarms.board().resetLane(b.laneId());
                else if (b.kind() == DeviceBinding.Kind.CHECKPOINT) SecurityAlarms.board().resetCheckpoint(b.targetId());
            }
        }
        SecurityDevices.auditControl(data, actor, System.currentTimeMillis(), "security device " + what, b);
        return "borderlink.security.ok." + (what.equals("test") ? "test_started" : what.equals("silence") ? "silenced" : "reset");
    }

    /** What the screen shows: the device, its binding and status, whether this player may run its controls, and the lanes and checkpoints they may bind it to. */
    static CompoundTag view(ServerPlayer player, ServerLevel level, BlockPos pos, BlockEntitySecurityDevice d, String ack) {
        BorderLinkData data = BorderLinkData.get(player.getServer());
        var actor = Authorization.actor(player);
        String dim = EquipmentSync.dimensionOf(level);
        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.putString("device", level.getBlockState(pos).getBlock().getDescriptionId());
        t.putString("ack", ack);
        var b = d.binding();
        t.putString("binding", b.bound() ? SecurityDevices.describe(data, b) : "");
        t.putString("kind", b.key());
        t.putString("status", SecurityDevices.status(data, dim, b).translationKey());
        t.putBoolean("control", SecurityDevices.mayControl(data, actor, b));
        ListTag lanes = new ListTag();
        for (var e : data.territory().equipment().ofType(BuiltinEquipmentTypes.GATE)) {
            if (lanes.size() >= LIST_CAP) break;
            if (!e.dimension().equals(dim)) continue;
            var auth = SecurityDevices.authorityOf(data, DeviceBinding.lane(e.id()));
            if (auth.isEmpty() || !actor.canAdminister(auth.get())) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", e.id().toString());
            c.putString("label", SecurityDevices.describe(data, DeviceBinding.lane(e.id())) + " @ " + e.x() + " " + e.y() + " " + e.z());
            lanes.add(c);
        }
        t.put("lanes", lanes);
        ListTag cps = new ListTag();
        for (var cp : data.definitions().checkpoints().values()) {
            if (cps.size() >= LIST_CAP) break;
            if (!NetworkScope.checkpointInDimension(data, dim, cp)) continue;
            if (!actor.canAdminister(cp.authorityCountryId())) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", cp.id());
            c.putString("label", cp.displayName());
            cps.add(c);
        }
        t.put("checkpoints", cps);
        return t;
    }
}
