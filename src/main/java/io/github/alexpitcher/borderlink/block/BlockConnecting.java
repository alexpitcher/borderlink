package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * An auto-connecting lane barrier piece (queue stanchion with belt, glass partition): a centre post plus an arm towards every
 * neighbour it can connect to, like a fence or pane. It connects to other pieces of its family and to solid walls, never to gate
 * doors or readers: a barrier is decoration, it has no controller, registers no equipment and records nothing.
 *
 * <p>Corners, ends, tees and crosses are simply the sets of connected sides, so every shape is available with no extra blocks.
 */
public class BlockConnecting extends Block {

    public static final BooleanProperty NORTH = BooleanProperty.create("north");
    public static final BooleanProperty EAST = BooleanProperty.create("east");
    public static final BooleanProperty SOUTH = BooleanProperty.create("south");
    public static final BooleanProperty WEST = BooleanProperty.create("west");
    /** Another piece of the same block directly above / below (only set on {@code stackable} pieces: the glass partition). */
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");
    public static final Map<Direction, BooleanProperty> SIDE = Map.of(Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH, Direction.WEST, WEST);

    private final VoxelShape[] shapes = new VoxelShape[32];   // index: bit0 N, bit1 E, bit2 S, bit3 W, bit4 = another piece above (cell-high)
    private final boolean stackable;
    /** Glass side panels also close onto the gate equipment they run between (door housings, reader), so a lane's side wall is continuous. */
    private final boolean joinsGateEquipment;

    /**
     * @param postHalf half width of the centre post in 1/16 block; @param armHalf half width of an arm; @param height collision height.
     *                 Collision is {@code height} tall (taller than a person can jump) so a barrier cannot be hopped.
     */
    public BlockConnecting(Properties properties, double postHalf, double armHalf, double height) {
        this(properties, postHalf, armHalf, height, false, false);
    }

    /** @param joinsGateEquipment true for the glass partition: its arm reaches the side of a gate door housing and the face of a reader. */
    public BlockConnecting(Properties properties, double postHalf, double armHalf, double height, boolean joinsGateEquipment) {
        this(properties, postHalf, armHalf, height, joinsGateEquipment, false);
    }

    /**
     * @param stackable a piece taller than its cell (the glass partition) that may be stacked: with another piece directly above it
     *                  stays inside its own cell (so the two never overlap and flicker), and only the topmost piece is {@code height} tall
     */
    public BlockConnecting(Properties properties, double postHalf, double armHalf, double height, boolean joinsGateEquipment, boolean stackable) {
        super(properties);
        this.joinsGateEquipment = joinsGateEquipment;
        this.stackable = stackable;
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false)
                .setValue(UP, false).setValue(DOWN, false));
        for (int i = 0; i < 32; i++) {
            double h = (i & 16) != 0 ? Math.min(16, height) : height;
            VoxelShape v = Block.box(8 - postHalf, 0, 8 - postHalf, 8 + postHalf, h, 8 + postHalf);
            if ((i & 1) != 0) v = Shapes.or(v, Block.box(8 - armHalf, 0, 0, 8 + armHalf, h, 8));
            if ((i & 2) != 0) v = Shapes.or(v, Block.box(8, 0, 8 - armHalf, 16, h, 8 + armHalf));
            if ((i & 4) != 0) v = Shapes.or(v, Block.box(8 - armHalf, 0, 8, 8 + armHalf, h, 16));
            if ((i & 8) != 0) v = Shapes.or(v, Block.box(0, 0, 8 - armHalf, 8, h, 8 + armHalf));
            shapes[i] = v;
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    /** Pure rule, unit-tested through the GameTests: another barrier piece, or a neighbour whose face towards us is a full solid face. */
    public boolean connectsTo(BlockState neighbour, boolean sturdyFace) {
        return neighbour.getBlock() instanceof BlockConnecting || (sturdyFace && !isExceptionForConnection(neighbour));
    }

    /**
     * The rule for one side, with the direction it points in. Beyond {@link #connectsTo}: a glass partition meets a gate door on the
     * door's <em>side</em> (never in line with its direction of travel, where it would block the lane) and a reader on its <em>front</em>
     * face only: the reader's {@code FACING} is the direction of travel and its screen and scan deck face backwards, so a wall that
     * ran into the back would stop dead in the middle of the screen. That wall ends short instead (a free post, with a gap to the
     * reader narrower than a player). Pure, so the GameTests and unit tests can pin it.
     */
    public boolean connectsAt(BlockState neighbour, boolean sturdyFace, Direction dir) {
        if (connectsTo(neighbour, sturdyFace)) return true;
        if (!joinsGateEquipment) return false;
        if (neighbour.getBlock() instanceof BlockGateDoor) return neighbour.getValue(BlockGateDoor.FACING).getAxis() != dir.getAxis();
        // dir points from this piece to the reader, so a piece standing ahead of the reader (on its front) has dir == FACING.opposite
        if (neighbour.getBlock() instanceof BlockGateReader) return neighbour.getValue(BlockGateReader.FACING) == dir.getOpposite();
        return false;
    }

    private boolean connects(BlockGetter level, BlockPos pos, Direction dir) {
        BlockPos np = pos.relative(dir);
        BlockState ns = level.getBlockState(np);
        return connectsAt(ns, ns.isFaceSturdy(level, np, dir.getOpposite()), dir);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = defaultBlockState();
        for (var e : SIDE.entrySet()) s = s.setValue(e.getValue(), connects(ctx.getLevel(), ctx.getClickedPos(), e.getKey()));
        if (stackable) {
            s = s.setValue(UP, ctx.getLevel().getBlockState(ctx.getClickedPos().above()).is(this))
                    .setValue(DOWN, ctx.getLevel().getBlockState(ctx.getClickedPos().below()).is(this));
        }
        return s;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (stackable && direction == Direction.UP) return state.setValue(UP, neighbour.is(this));
        if (stackable && direction == Direction.DOWN) return state.setValue(DOWN, neighbour.is(this));
        BooleanProperty prop = SIDE.get(direction);
        if (prop == null) return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
        return state.setValue(prop, connectsAt(neighbour, neighbour.isFaceSturdy(level, neighbourPos, direction.getOpposite()), direction));
    }

    private static int index(BlockState s) {
        return (s.getValue(NORTH) ? 1 : 0) | (s.getValue(EAST) ? 2 : 0) | (s.getValue(SOUTH) ? 4 : 0) | (s.getValue(WEST) ? 8 : 0) | (s.getValue(UP) ? 16 : 0);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes[index(state)];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes[index(state)];
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_180 -> state.setValue(NORTH, state.getValue(SOUTH)).setValue(EAST, state.getValue(WEST)).setValue(SOUTH, state.getValue(NORTH)).setValue(WEST, state.getValue(EAST));
            case COUNTERCLOCKWISE_90 -> state.setValue(NORTH, state.getValue(EAST)).setValue(EAST, state.getValue(SOUTH)).setValue(SOUTH, state.getValue(WEST)).setValue(WEST, state.getValue(NORTH));
            case CLOCKWISE_90 -> state.setValue(NORTH, state.getValue(WEST)).setValue(EAST, state.getValue(NORTH)).setValue(SOUTH, state.getValue(EAST)).setValue(WEST, state.getValue(SOUTH));
            default -> state;
        };
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case LEFT_RIGHT -> state.setValue(NORTH, state.getValue(SOUTH)).setValue(SOUTH, state.getValue(NORTH));
            case FRONT_BACK -> state.setValue(EAST, state.getValue(WEST)).setValue(WEST, state.getValue(EAST));
            default -> state;
        };
    }

    /** Barrier shapes by connection mask, exposed for tests. */
    public VoxelShape shapeFor(boolean n, boolean e, boolean s, boolean w) {
        return shapes[(n ? 1 : 0) | (e ? 2 : 0) | (s ? 4 : 0) | (w ? 8 : 0)];
    }
}
