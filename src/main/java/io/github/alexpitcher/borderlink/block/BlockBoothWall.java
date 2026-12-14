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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One cell-high piece of a booth cubicle wall: a 3 px panel flush against the cell edge named by {@code FACING}. Two of them stack to
 * the wall of an officer's cubicle: the solid lower panel ({@code booth_wall}) and the glazed upper panel ({@code booth_wall_glass}).
 * Placed by the staffed-booth prefab; they have no controller and register nothing.
 */
public final class BlockBoothWall extends Block {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /**
     * A corner support at one end of the piece: {@code POST_LO} at the end counter-clockwise of {@code FACING} (the model's x = 0 end), {@code POST_HI}
     * at the clockwise end. Set on the pieces at a booth's corners, so the corners read as solid columns and the rest of the frame stays slim.
     */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty POST_LO = net.minecraft.world.level.block.state.properties.BooleanProperty.create("post_lo");
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty POST_HI = net.minecraft.world.level.block.state.properties.BooleanProperty.create("post_hi");
    /** False: only the corner support(s), no panel; a free-standing column, e.g. the one that carries a booth's sign band over its gate. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty PANEL = net.minecraft.world.level.block.state.properties.BooleanProperty.create("panel");
    private static final VoxelShape NORTH = Block.box(0, 0, 0, 16, 16, 3), SOUTH = Block.box(0, 0, 13, 16, 16, 16),
            WEST = Block.box(0, 0, 0, 3, 16, 16), EAST = Block.box(13, 0, 0, 16, 16, 16);

    public BlockBoothWall(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POST_LO, false).setValue(POST_HI, false).setValue(PANEL, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, POST_LO, POST_HI, PANEL); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()); }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState m = state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        return mirror == Mirror.NONE ? m : m.setValue(POST_LO, state.getValue(POST_HI)).setValue(POST_HI, state.getValue(POST_LO));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return slab(state.getValue(FACING)); }

    /** The piece's state with a corner support at its end towards {@code end} (an end that is not one of the piece's two ends is ignored). */
    public static BlockState withPost(BlockState s, Direction end) {
        Direction f = s.getValue(FACING);
        if (end == f.getCounterClockWise()) return s.setValue(POST_LO, true);
        if (end == f.getClockWise()) return s.setValue(POST_HI, true);
        return s;
    }

    /** The panel flush against the edge {@code edge}. */
    public static VoxelShape slab(Direction edge) {
        return switch (edge) { case SOUTH -> SOUTH; case WEST -> WEST; case EAST -> EAST; default -> NORTH; };
    }
}
