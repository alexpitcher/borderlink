package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The counter of a staffed passport booth. {@code FACING} is the <em>passenger</em> side; the officer stands on the opposite side. The desk
 * stands in the front row of the booth, in the cell next to an entry-layout reader on the side away from the lane (its window faces the
 * passengers who walk up to it, against the lane's direction of travel), and makes that reader's lane staffed: the reader's controller
 * finds it by position. Breaking a builder-placed desk also dismantles its prefab.
 */
public final class BlockBoothDesk extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);

    public BlockBoothDesk(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    /** Beside a reader the desk faces the passengers' approach; anywhere else it faces the player who places it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        for (Direction toReader : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(pos.relative(toReader));
            if (s.getBlock() instanceof BlockGateReader && toReader == LaneAssembler.lateral(s.getValue(BlockGateReader.FACING), s.getValue(BlockGateReader.DOORS_LEFT))) {
                return defaultBlockState().setValue(FACING, passengerSide(s));
            }
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    /** The side the passengers come from: against the lane's direction of travel, which is the way the desk of this reader faces. */
    public static Direction passengerSide(BlockState reader) {
        return reader.getValue(BlockGateReader.FACING).getOpposite();
    }

    /** Where the desk of a reader stands: one cell from it, on the side away from the lane's doors. */
    public static BlockPos deskPos(BlockPos reader, BlockState readerState) {
        return reader.relative(LaneAssembler.lateral(readerState.getValue(BlockGateReader.FACING), readerState.getValue(BlockGateReader.DOORS_LEFT)).getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return counterCollision(state.getValue(FACING)); }

    /** The counter and its glass screen up to the top of the cell above, so nobody climbs over the counter into the officer's cabin. */
    public static VoxelShape counterCollision(Direction passengerSide) {
        VoxelShape screen = switch (passengerSide) {
            case SOUTH -> Block.box(0, 14, 13.1, 16, 32, 14.2);
            case WEST -> Block.box(1.8, 14, 0, 2.9, 32, 16);
            case EAST -> Block.box(13.1, 14, 0, 14.2, 32, 16);
            default -> Block.box(0, 14, 1.8, 16, 32, 2.9);
        };
        return net.minecraft.world.phys.shapes.Shapes.or(SHAPE, screen);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntityBoothDesk(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.BOOTH_DESK.get(), BlockEntityBoothDesk::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof BlockEntityBoothDesk be && player instanceof ServerPlayer sp) be.serve(sp);
        return InteractionResult.CONSUME;
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof BlockEntityBoothDesk desk && desk.assembly() != null) return 1.0F;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BlockEntityBoothDesk desk && desk.assembly() != null) {
            if (!(player instanceof ServerPlayer sp) || !desk.assembly().dismantle(server, desk, sp)) {
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
                return false;
            }
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    /** The officer exists only with its desk: breaking, replacing or exploding the desk removes it (an unloaded chunk does not). */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BlockEntityBoothDesk be) be.releaseOfficer();
        super.onRemove(state, level, pos, newState, moved);
    }
}
