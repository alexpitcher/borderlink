package io.github.alexpitcher.borderlink.compat.mtr;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.mtr.mapping.holder.World;
import org.mtr.mod.block.BlockPIDSBase;

/** The only class of the Tianjin workaround that touches MTR's types; loaded only when MTR is installed. */
final class TianjinPidsProbe {

    private TianjinPidsProbe() {}

    /**
     * Whether the block entity Tianjin Metro is about to read exists. The position comes from the block's own {@code getBlockPosWithData}, the same
     * lookup its click handler uses. Anything unexpected (the block is not an MTR PIDS, the lookup itself fails) reports true, which leaves the click alone.
     */
    static boolean hasData(Level level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof BlockPIDSBase pids)) return true;
        try {
            World world = new World(level);
            org.mtr.mapping.holder.BlockPos dataPos = pids.getBlockPosWithData.apply(world, new org.mtr.mapping.holder.BlockPos(pos));
            return dataPos == null || world.getBlockEntity(dataPos) != null;
        } catch (RuntimeException e) {
            return true;
        }
    }
}
