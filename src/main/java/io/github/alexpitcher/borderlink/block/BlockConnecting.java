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
    public static final Map<Direction, BooleanProperty> SIDE = Map.of(Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH, Direction.WEST, WEST);

    private final VoxelShape[] shapes = new VoxelShape[16];   // index: bit0 N, bit1 E, bit2 S, bit3 W
    /** Glass side panels also close onto the gate equipment they run between (door housings, reader), so a lane's side wall is continuous. */
    private final boolean joinsGateEquipment;

    /**
     * @param postHalf half width of the centre post in 1/16 block; @param armHalf half width of an arm; @param height collision height.
     *                 Collision is {@code height} tall (taller than a person can jump) so a barrier cannot be hopped.
     */
    public BlockConnecting(Properties properties, double postHalf, double armHalf, double height) {
        this(properties, postHalf, armHalf, height, false);
    }

    /** @param joinsGateEquipment true for the glass partition: its arm reaches the side of a gate door housing and the face of a reader. */
    public BlockConnecting(Properties properties, double postHalf, double armHalf, double height, boolean joinsGateEquipment) {
        super(properties);
        this.joinsGateEquipment = joinsGateEquipment;
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
        VoxelShape post = Block.box(8 - postHalf, 0, 8 - postHalf, 8 + postHalf, height, 8 + postHalf);
        VoxelShape n = Block.box(8 - armHalf, 0, 0, 8 + armHalf, height, 8), e = Block.box(8, 0, 8 - armHalf, 16, height, 8 + armHalf);
        VoxelShape s = Block.box(8 - armHalf, 0, 8, 8 + armHalf, height, 16), w = Block.box(0, 0, 8 - armHalf, 8, height, 8 + armHalf);
        for (int i = 0; i < 16; i++) {
            VoxelShape v = post;
            if ((i & 1) != 0) v = Shapes.or(v, n);
            if ((i & 2) != 0) v = Shapes.or(v, e);
            if ((i & 4) != 0) v = Shapes.or(v, s);
            if ((i & 8) != 0) v = Shapes.or(v, w);
            shapes[i] = v;
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST);
    }

    /** Pure rule, unit-tested through the GameTests: another barrier piece, or a neighbour whose face towards us is a full solid face. */
    public boolean connectsTo(BlockState neighbour, boolean sturdyFace) {
        return neighbour.getBlock() instanceof BlockConnecting || (sturdyFace && !isExceptionForConnection(neighbour));
    }

    /**
     * The rule for one side, with the direction it points in. Beyond {@link #connectsTo}: a glass partition meets a gate door on the
     * door's <em>side</em> (never in line with its direction of travel, where it would block the lane) and a reader on its front or
     * back face (the chamber side wall runs into the reader). Pure, so the GameTests and unit tests can pin it.
     */
    public boolean connectsAt(BlockState neighbour, boolean sturdyFace, Direction dir) {
        if (connectsTo(neighbour, sturdyFace)) return true;
        if (!joinsGateEquipment) return false;
        if (neighbour.getBlock() instanceof BlockGateDoor) return neighbour.getValue(BlockGateDoor.FACING).getAxis() != dir.getAxis();
        if (neighbour.getBlock() instanceof BlockGateReader) return neighbour.getValue(BlockGateReader.FACING).getAxis() == dir.getAxis();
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
        return s;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        BooleanProperty prop = SIDE.get(direction);
        if (prop == null) return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
        return state.setValue(prop, connectsAt(neighbour, neighbour.isFaceSturdy(level, neighbourPos, direction.getOpposite()), direction));
    }

    private static int index(BlockState s) {
        return (s.getValue(NORTH) ? 1 : 0) | (s.getValue(EAST) ? 2 : 0) | (s.getValue(SOUTH) ? 4 : 0) | (s.getValue(WEST) ? 8 : 0);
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
