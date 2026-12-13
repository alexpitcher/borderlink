package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A decorative national flag, either a freestanding flagstaff (stands on a solid top face) or a wall bracket (hangs on the side of a
 * solid block). {@code FACING} is the side the cloth is read from. The flag shown is decided by where the block stands.
 */
public final class BlockDecorFlag extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Blocks of a freestanding flagstaff (1 = the original single block). Always re-derived from the pieces that stand ({@link FlagStack#recount}); a wall flag keeps 1. */
    public static final IntegerProperty HEIGHT = IntegerProperty.create("height", 1, FlagStack.MAX_HEIGHT);
    private final boolean wall;

    public BlockDecorFlag(Properties properties, boolean wall) {
        super(properties);
        this.wall = wall;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(HEIGHT, 1));
    }

    public boolean isWall() { return wall; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, HEIGHT); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // the cloth faces the person placing it; a wall bracket faces away from the wall it was placed on
        Direction facing = wall ? ctx.getClickedFace() : ctx.getHorizontalDirection().getOpposite();
        if (facing.getAxis() == Direction.Axis.Y) facing = ctx.getHorizontalDirection().getOpposite();
        BlockState s = defaultBlockState().setValue(FACING, facing);
        return s.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? s : null;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!wall) return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
        BlockPos behind = pos.relative(state.getValue(FACING).getOpposite());
        return level.getBlockState(behind).isFaceSturdy(level, behind, state.getValue(FACING));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return state.canSurvive(level, pos) ? state : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (!wall) return Block.box(6.8, 0, 6.8, 9.2, 16, 9.2);
        // authored with the wall to the north (FACING=SOUTH)
        VoxelShape s = Block.box(0.2, 11.8, 0, 15.8, 13.6, 3.0);
        return switch (state.getValue(FACING)) {
            case NORTH -> Block.box(0.2, 11.8, 13.0, 15.8, 13.6, 16);
            case EAST -> Block.box(0, 11.8, 0.2, 3.0, 13.6, 15.8);
            case WEST -> Block.box(13.0, 11.8, 0.2, 16, 13.6, 15.8);
            default -> s;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return wall ? net.minecraft.world.phys.shapes.Shapes.empty() : getShape(state, level, pos, ctx);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return wall ? InteractionResult.PASS : useStack(level, pos, player, hand);
    }

    /** Empty main hand: taller; sneaking: shorter. A held item (placing a block against the pole, say) keeps its normal behaviour. */
    static InteractionResult useStack(Level level, BlockPos base, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) FlagStack.resize(level, base, player, !player.isShiftKeyDown());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntityDecorFlag(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.DECOR_FLAG.get(), BlockEntityDecorFlag::serverTick);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }
}
