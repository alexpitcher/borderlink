package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.BorderLinkSounds;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plays the alarm sample from this block while the bound lane or checkpoint's audible window runs: one sample (about one second) per second, on the same
 * global beat for every sounder, so several of them are coherent instead of echoing, and each is attenuated by how many others are audible close by so a
 * cluster is not deafening. There is no loop to orphan: when the window ends, silence is simply the absence of the next beat; an explicit stop is also sent.
 */
public final class BlockEntitySecuritySounder extends BlockEntitySecurityDevice {

    /** One sample per this many ticks (the sample is a little under a second long). */
    public static final int BEAT_TICKS = 20;
    private static final double CLUSTER_RADIUS = 12;

    private boolean wasAudible;

    public BlockEntitySecuritySounder(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.SECURITY_SOUNDER.get(), pos, state);
    }

    @Override
    protected String equipmentType() { return BuiltinEquipmentTypes.SECURITY_SOUNDER; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntitySecuritySounder be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.ensureIdentity(sl);
        long now = sl.getGameTime();
        AlarmBoard.Output o = be.output(sl, now);
        boolean audible = o.audible() && BorderLinkConfig.audioEnabled() && BorderLinkConfig.securitySounderVolume() > 0F;
        SecurityAlarms.markPresent(sl, pos, be.status() == io.github.alexpitcher.borderlink.admin.SecurityDevices.Status.OK ? be.binding() : io.github.alexpitcher.borderlink.core.security.DeviceBinding.NONE, audible, now);
        if (audible && now % BEAT_TICKS == 0) {
            int others = SecurityAlarms.audibleNear(sl, pos, now, CLUSTER_RADIUS);
            float vol = BorderLinkConfig.audioVolume() * BorderLinkConfig.securitySounderVolume() * (BorderLinkConfig.securitySounderRange() / 16F) / (float) Math.sqrt(1 + others);
            sl.playSound(null, pos, BorderLinkSounds.SECURITY_ALARM.get(), SoundSource.BLOCKS, vol, 1.0F);
        }
        if (be.wasAudible && !audible) SecurityAlarms.stopAlarmSound(sl, pos);
        be.wasAudible = audible;
        boolean active = o.visual() || audible;
        if (state.getValue(BlockSecuritySounder.ACTIVE) != active) sl.setBlock(pos, state.setValue(BlockSecuritySounder.ACTIVE, active), Block.UPDATE_ALL);
    }
}
