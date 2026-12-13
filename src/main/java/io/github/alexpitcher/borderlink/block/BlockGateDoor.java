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
public class BlockGateDoor extends Block implements EntityBlock {

    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoorPhase> PHASE = EnumProperty.create("phase", DoorPhase.class);

    /** The standard gate's end-state collision for a facing (kept for callers and tests that predate the styles). */
    public static VoxelShape collision(Direction facing, boolean open) {
        return GateStyle.STANDARD.collision(DoorPart.SINGLE, facing, open);
    }

    private final GateStyle style;

    public BlockGateDoor(Properties properties) {
        this(properties, GateStyle.STANDARD);
    }

    public BlockGateDoor(Properties properties, GateStyle style) {
        super(properties);
        this.style = style;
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

    public GateStyle style() { return style; }

    /** A booth door belongs to an e-gate assembly: breaking it removes the whole assembly and returns its one item. */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player) {
        if (!level.isClientSide && style == GateStyle.BOOTH) {
            io.github.alexpitcher.borderlink.item.ItemEGateAssembly.breakAssembly(level, pos, player);
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    /** SINGLE for ordinary cells; LEFT/RIGHT for the halves of a wide gate (see {@link BlockGateDoorWide}). */
    public DoorPart part(BlockState state) { return DoorPart.SINGLE; }

    private VoxelShape shapeFor(BlockState state) {
        return style.collision(part(state), state.getValue(FACING), state.getValue(PHASE).passable());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        // Selection/outline always includes the leaf line so an open door can still be targeted and broken.
        return style.outline(part(state), state.getValue(FACING));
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
    /** @return true if this call started a movement (an open/close edge), false if the door was already there or moving that way. */
    public static boolean setTarget(Level level, BlockPos pos, boolean open, int doorTicks) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof BlockGateDoor door)) return false;
        DoorPhase p = s.getValue(PHASE);
        DoorPhase next;
        if (open) {
            if (p == DoorPhase.OPEN || p == DoorPhase.OPENING) return false;
            next = DoorPhase.OPENING;
        } else {
            if (p == DoorPhase.CLOSED || p == DoorPhase.CLOSING) return false;
            next = DoorPhase.CLOSING;
        }
        level.setBlock(pos, s.setValue(PHASE, next), Block.UPDATE_ALL);
        level.scheduleTick(pos, door, Math.max(1, doorTicks));
        return true;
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
