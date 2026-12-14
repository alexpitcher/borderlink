package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.api.event.BorderEventRecordedEvent;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.BorderLinkSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Turns durable security incidents into transient physical output (#65). It listens to {@link BorderEventRecordedEvent}, which the recorder posts once per
 * newly accepted ledger event, so the local equipment follows the same single source as every other consumer: the incident is already recorded and (for
 * staff) notified before anything here runs, and nothing here can lose or change it. Gate readers, security lights and sounders only <em>read</em> the
 * {@link AlarmBoard}; none of them is the source of an incident.
 *
 * <p>The board is empty after a restart or a server stop on purpose: no stuck alarms, and the incident itself is in the ledger.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class SecurityAlarms {

    private static final AlarmBoard BOARD = new AlarmBoard();

    private SecurityAlarms() {}

    public static AlarmBoard board() { return BOARD; }

    public static AlarmBoard.Timing timing() {
        return new AlarmBoard.Timing(BorderLinkConfig.securityAlarmTicks(), BorderLinkConfig.securityAlarmCooldownTicks());
    }

    @SubscribeEvent
    public static void onRecorded(BorderEventRecordedEvent ev) {
        var e = ev.event();
        var kind = SecurityAlarm.incidentKind(e);
        if (kind.isEmpty() || e.equipmentId() == null) return;
        if (!BorderLinkConfig.securityOutputsEnabled()) return;   // the incident is recorded and notified regardless
        long now = ev.server().overworld().getGameTime();
        var r = BOARD.raise(e.id(), e.equipmentId(), e.checkpointId(), kind.get(), now, timing());
        Init.LOGGER.info("[BorderLink] security incident {} at {} ({}): {}", e.id(), e.checkpointId(), kind.get(), r);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent ev) { BOARD.clear(); AUDIBLE.clear(); }

    // ---- sounder coordination: which sounders are audible right now, so a cluster is attenuated instead of stacking

    private record Present(String dimension, BlockPos pos, DeviceBinding binding, boolean audible, long at) {}

    /** Every sounder that ticked in the last few ticks (so only ones in loaded chunks), with whether it is sounding. */
    private static final Map<String, Present> AUDIBLE = new HashMap<>();

    private static String key(ServerLevel level, BlockPos pos) { return EquipmentSync.dimensionOf(level) + "@" + pos.asLong(); }

    public static void markPresent(ServerLevel level, BlockPos pos, DeviceBinding binding, boolean audible, long now) {
        AUDIBLE.put(key(level, pos), new Present(EquipmentSync.dimensionOf(level), pos.immutable(), binding, audible, now));
    }

    /** Is a sounder bound to this lane (or to its checkpoint) standing in a loaded chunk? Then the gate reader must not also play the alarm itself. */
    public static boolean servedBySounder(java.util.UUID lane, String checkpointId, long now) {
        AUDIBLE.values().removeIf(a -> now - a.at() > 4);
        for (Present a : AUDIBLE.values()) {
            DeviceBinding b = a.binding();
            if ((b.kind() == DeviceBinding.Kind.LANE && lane != null && lane.equals(b.laneId())) || (b.kind() == DeviceBinding.Kind.CHECKPOINT && b.targetId().equals(checkpointId))) return true;
        }
        return false;
    }

    /** How many OTHER sounders in this dimension within {@code radius} blocks were audible in the last couple of ticks. */
    public static int audibleNear(ServerLevel level, BlockPos pos, long now, double radius) {
        String dim = EquipmentSync.dimensionOf(level);
        AUDIBLE.values().removeIf(a -> now - a.at() > 4);
        int n = 0;
        for (Present a : AUDIBLE.values()) {
            if (a.audible() && a.dimension().equals(dim) && !a.pos().equals(pos) && a.pos().distSqr(pos) <= radius * radius) n++;
        }
        return n;
    }

    public static void forgetSounder(ServerLevel level, BlockPos pos) {
        AUDIBLE.remove(key(level, pos));
        stopAlarmSound(level, pos);
    }

    /** Stop the alarm sample promptly for players who could hear this position (the next beat of any other audible sounder restarts it). */
    public static void stopAlarmSound(ServerLevel level, BlockPos pos) {
        var packet = new ClientboundStopSoundPacket(BorderLinkSounds.SECURITY_ALARM.getId(), SoundSource.BLOCKS);
        double r = 64 * 64;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= r) p.connection.send(packet);
        }
    }
}
