package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The roof of a staffed passport booth: a lit 3 px canopy slab at the bottom of the cell above the cubicle walls. Scenery only; placed by the staffed-booth prefab. */
public final class BlockBoothCanopy extends Block {

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 3, 16);

    public BlockBoothCanopy(Properties properties) { super(properties); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }
}
