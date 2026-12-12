package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One door cell of a gate lane, following MTR's fare-barrier conventions: a single block class with {@code FACING}
 * (the lane's direction of travel) and a state property, a 2px bar at 7..9 across the cell, 24px (1.5 block) high.
 * The model is a pair of slim side housings; the two glass leaves are drawn (and animated) by the client renderer
 * from the synchronised {@code PHASE}. When open, only the two housings collide, leaving a 12px clear opening.
 *
 * <p>The door has no logic of its own: the {@link BlockEntityGateReader} that owns the lane sets the phase. Only
 * the completion of a transition (OPENING -> OPEN, CLOSING -> CLOSED) is scheduled here with a block tick, so a
 * door can never be left mid-transition (solid) if its controller is gone or the chunk reloads.
 */
public final class BlockGateDoor extends Block implements EntityBlock {

    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoorPhase> PHASE = EnumProperty.create("phase", DoorPhase.class);

    private static final double H = 24;
    /** Boxes are authored for FACING=NORTH (x/z in 1/16 blocks) and rotated clockwise per direction, exactly as the blockstate rotates the model. */
    private static final VoxelShape[] PANEL = rotations(new double[][]{{0, 7, 16, 9}});
    /** The two side housings (x0..2 and x14..16, z2.5..15): all that remains solid while the leaves are folded away. */
    private static final VoxelShape[] POST = rotations(new double[][]{{0, 2.5, 2, 15}, {14, 2.5, 16, 15}});
    private static final VoxelShape[] OUTLINE = rotations(new double[][]{{0, 7, 16, 9}, {0, 2.5, 2, 15}, {14, 2.5, 16, 15}});

    /** The {@code BlockGateDoor.PANEL} etc. shape for each facing, exposed so tests assert the exact collision per phase. */
    public static VoxelShape collision(Direction facing, boolean open) {
        return (open ? POST : PANEL)[facing.get2DDataValue()];
    }

    private static VoxelShape[] rotations(double[][] boxes) {
        VoxelShape[] out = new VoxelShape[4]; // index = Direction#get2DDataValue (S, W, N, E)
        Direction[] order = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        for (int i = 0; i < 4; i++) {
            int quarterTurns = switch (order[i]) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; };
            VoxelShape shape = Shapes.empty();
            for (double[] b : boxes) {
                double x0 = b[0], z0 = b[1], x1 = b[2], z1 = b[3];
                for (int q = 0; q < quarterTurns; q++) { // (x,z) -> (16-z, x)
                    double nx0 = 16 - z1, nx1 = 16 - z0, nz0 = x0, nz1 = x1;
                    x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
                }
                shape = Shapes.or(shape, Block.box(x0, 0, z0, x1, H, z1));
            }
            out[order[i].get2DDataValue()] = shape;
        }
        return out;
    }

    public BlockGateDoor(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PHASE, DoorPhase.CLOSED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PHASE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    private static VoxelShape shapeFor(BlockState state) {
        int i = state.getValue(FACING).get2DDataValue();
        return state.getValue(PHASE).passable() ? POST[i] : PANEL[i];
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        // Selection/outline always includes the leaf line so an open door can still be targeted and broken.
        return OUTLINE[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeFor(state);
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return false;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlockEntityGateDoor(pos, state);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        DoorPhase p = state.getValue(PHASE);
        if (p == DoorPhase.OPENING) level.setBlock(pos, state.setValue(PHASE, DoorPhase.OPEN), Block.UPDATE_ALL);
        else if (p == DoorPhase.CLOSING) level.setBlock(pos, state.setValue(PHASE, DoorPhase.CLOSED), Block.UPDATE_ALL);
    }

    /**
     * Request a target. Idempotent. Returns the state now in effect. Opening and closing both schedule their own
     * completion.
     */
    public static void setTarget(Level level, BlockPos pos, boolean open, int doorTicks) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof BlockGateDoor door)) return;
        DoorPhase p = s.getValue(PHASE);
        DoorPhase next;
        if (open) {
            if (p == DoorPhase.OPEN || p == DoorPhase.OPENING) return;
            next = DoorPhase.OPENING;
        } else {
            if (p == DoorPhase.CLOSED || p == DoorPhase.CLOSING) return;
            next = DoorPhase.CLOSING;
        }
        level.setBlock(pos, s.setValue(PHASE, next), Block.UPDATE_ALL);
        level.scheduleTick(pos, door, Math.max(1, doorTicks));
    }

    /** True if the door is in a transitional phase with no pending completion tick (lost on a reload edge case). */
    public static void settleIfStuck(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof BlockGateDoor door) || !s.getValue(PHASE).transitional()) return;
        if (!level.getBlockTicks().hasScheduledTick(pos, door)) {
            door.tick(s, level, pos, level.random);
        }
    }
}
