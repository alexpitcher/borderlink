package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.admin.SecurityDevices;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * What the security light and the sounder share (#65): a stable equipment identity (so a copied block gets a fresh one and a removed block is forgotten),
 * the explicit {@link DeviceBinding} (persisted; unbound by default), a periodically re-validated status so a stale binding fails safe and is visible, and the
 * bounded local test. The output itself is never stored: it is read from the transient {@link AlarmBoard}, so a reload can never leave a stuck alarm.
 */
public abstract class BlockEntitySecurityDevice extends BlockEntity {

    /** How often the binding is re-validated against the live definitions and equipment registry, in ticks. */
    public static final int STATUS_REFRESH = 40;
    /** Length of the local test, in ticks (about four seconds: bounded, no passenger incident). */
    public static final int TEST_TICKS = 80;

    protected DeviceBinding binding = DeviceBinding.NONE;
    private UUID equipmentId;
    private boolean registered;
    private SecurityDevices.Status status = SecurityDevices.Status.UNBOUND;
    private long statusAt = Long.MIN_VALUE;
    protected long testUntil;

    protected BlockEntitySecurityDevice(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The equipment type id this device registers under. */
    protected abstract String equipmentType();

    public DeviceBinding binding() { return binding; }

    public SecurityDevices.Status status() { return status; }

    public UUID equipmentId() { return equipmentId; }

    public boolean testing(long now) { return now < testUntil; }

    /** Store a binding the service has already accepted. */
    public void setBinding(DeviceBinding b) {
        binding = b;
        statusAt = Long.MIN_VALUE;
        setChanged();
    }

    public void startTest(long now) { testUntil = now + TEST_TICKS; }

    public void cancelTest() { testUntil = 0; }

    /** First tick: take (or, for a copy, be given a fresh) identity. */
    protected final void ensureIdentity(ServerLevel sl) {
        if (registered) return;
        UUID before = equipmentId;
        equipmentId = EquipmentSync.register(sl, equipmentId, equipmentType(), worldPosition).id();
        registered = true;
        if (!equipmentId.equals(before)) setChanged();
    }

    /** What this device must do right now: the bound lane's or checkpoint's output, or the bounded local test. */
    protected final AlarmBoard.Output output(ServerLevel sl, long now) {
        if (now >= statusAt + STATUS_REFRESH || statusAt == Long.MIN_VALUE) {
            status = SecurityDevices.status(BorderLinkData.get(sl.getServer()), EquipmentSync.dimensionOf(sl), binding);
            statusAt = now;
        }
        AlarmBoard.Output o = status == SecurityDevices.Status.OK && BorderLinkConfig.securityOutputsEnabled() ? binding.outputAt(SecurityAlarms.board(), now) : AlarmBoard.Output.IDLE;
        if (now < testUntil) return new AlarmBoard.Output(true, true, o.kind(), Math.max(o.visualUntil(), testUntil), o.visual() ? Math.min(o.visualFrom(), testUntil - TEST_TICKS) : testUntil - TEST_TICKS);
        return o;
    }

    /** One sample (a little under a second) per this many ticks, on the same global beat for every sounder. */
    public static final int BEAT_TICKS = 20;
    private static final double CLUSTER_RADIUS = 12;
    private boolean wasAudible;

    /**
     * The sound half of a sounder or beacon, every tick: register presence (so a gate reader does not also sound itself), play the alarm sample on the global beat while the
     * audible window runs, attenuated by how many other sounders are audible close by, and stop it promptly when the window ends.
     * @return whether this device is audible now
     */
    protected final boolean tickSound(ServerLevel sl, BlockPos pos, AlarmBoard.Output o) {
        long now = sl.getGameTime();
        boolean audible = o.audible() && BorderLinkConfig.audioEnabled() && BorderLinkConfig.securitySounderVolume() > 0F;
        SecurityAlarms.markPresent(sl, pos, status == SecurityDevices.Status.OK ? binding : DeviceBinding.NONE, audible, now);
        if (audible && now % BEAT_TICKS == 0) {
            int others = SecurityAlarms.audibleNear(sl, pos, now, CLUSTER_RADIUS);
            float vol = BorderLinkConfig.audioVolume() * BorderLinkConfig.securitySounderVolume() * (BorderLinkConfig.securitySounderRange() / 16F) / (float) Math.sqrt(1 + others);
            sl.playSound(null, pos, io.github.alexpitcher.borderlink.BorderLinkSounds.SECURITY_ALARM.get(), net.minecraft.sounds.SoundSource.BLOCKS, vol, 1.0F);
        }
        if (wasAudible && !audible) SecurityAlarms.stopAlarmSound(sl, pos);
        wasAudible = audible;
        return audible;
    }

    /** Re-validate now (after a bind or a definition change). */
    public void revalidate() { statusAt = Long.MIN_VALUE; }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("bind_kind", binding.key());
        tag.putString("bind_target", binding.targetId());
        if (equipmentId != null) tag.putUUID("equipment", equipmentId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        binding = new DeviceBinding(DeviceBinding.kindOf(tag.getString("bind_kind")), tag.getString("bind_target"));
        equipmentId = tag.hasUUID("equipment") ? tag.getUUID("equipment") : null;
        registered = false;
        statusAt = Long.MIN_VALUE;
    }
}
