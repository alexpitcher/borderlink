package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** The combined security beacon: a dark red lens that flashes (like the light) and a speaker that plays the alarm (like the sounder), from one block. */
public final class BlockEntitySecurityBeacon extends BlockEntitySecurityVisual {

    public BlockEntitySecurityBeacon(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.SECURITY_BEACON.get(), pos, state);
    }

    @Override
    protected String equipmentType() { return BuiltinEquipmentTypes.SECURITY_BEACON; }

    @Override
    protected BooleanProperty activeProperty() { return BlockSecurityBeacon.ACTIVE; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntitySecurityBeacon be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.ensureIdentity(sl);
        long now = sl.getGameTime();
        if (now % 2 == Math.floorMod(pos.asLong(), 2)) be.updateVisual(sl, state);
        AlarmBoard.Output o = be.output(sl, now);
        be.tickSound(sl, pos, o);
    }
}
