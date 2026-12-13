package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One third of the black "Passport control" sign band that stands on the roof's front edge of a staffed booth. {@code FACING} is the
 * passenger side (the side the sign reads from); {@code SEGMENT} 0, 1, 2 is the left, middle and right third as the passenger sees it.
 * Scenery only, placed by the staffed-booth prefab.
 */
public final class BlockBoothSign extends Block {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, 2);
    private static final VoxelShape SLAB = Block.box(0, 0, 0, 16, 3, 16);
    private static final VoxelShape NORTH = Shapes.or(SLAB, Block.box(0, 3, 0, 16, 12, 2)), SOUTH = Shapes.or(SLAB, Block.box(0, 3, 14, 16, 12, 16)),
            WEST = Shapes.or(SLAB, Block.box(0, 3, 0, 2, 12, 16)), EAST = Shapes.or(SLAB, Block.box(14, 3, 0, 16, 12, 16));

    public BlockBoothSign(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SEGMENT, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, SEGMENT); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()); }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState m = state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        return mirror == Mirror.NONE ? m : m.setValue(SEGMENT, 2 - state.getValue(SEGMENT));   // a mirrored sign reads from the other side
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) { case SOUTH -> SOUTH; case WEST -> WEST; case EAST -> EAST; default -> NORTH; };
    }
}
