package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plays the alarm sample from this block while the bound lane or checkpoint's audible window runs (see {@link BlockEntitySecurityDevice#tickSound}):
 * one sample per second on the same global beat for every sounder, attenuated when several are close together. There is no loop to orphan.
 */
public final class BlockEntitySecuritySounder extends BlockEntitySecurityDevice {

    public BlockEntitySecuritySounder(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.SECURITY_SOUNDER.get(), pos, state);
    }

    @Override
    protected String equipmentType() { return BuiltinEquipmentTypes.SECURITY_SOUNDER; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntitySecuritySounder be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.ensureIdentity(sl);
        AlarmBoard.Output o = be.output(sl, sl.getGameTime());
        boolean audible = be.tickSound(sl, pos, o);
        boolean active = o.visual() || audible;
        if (state.getValue(BlockSecuritySounder.ACTIVE) != active) sl.setBlock(pos, state.setValue(BlockSecuritySounder.ACTIVE, active), Block.UPDATE_ALL);
    }
}
