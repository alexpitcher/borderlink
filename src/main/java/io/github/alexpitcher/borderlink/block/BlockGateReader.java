package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Scanner pedestal and lane controller. {@code FACING} is the lane's direction of travel; {@code DOORS_LEFT} says
 * on which side of the pedestal (looking along the travel direction) the entry door line stands. Right-click is
 * the tap; sneak-right-click with an empty hand flips the side.
 */
public final class BlockGateReader extends BaseEntityBlock {

    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty DOORS_LEFT = BooleanProperty.create("doors_left");
    /** Number of door leaves per door line: 1 standard, 2 accessible. Explicit so adjacent lanes stay separate. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty WIDTH =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("width", 1, 3);

    public BlockGateReader(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DOORS_LEFT, true).setValue(WIDTH, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, DOORS_LEFT, WIDTH);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection();
        // Prefer the side that already has a matching door, so a reader dropped next to a lane just works.
        boolean left = true;
        Level level = ctx.getLevel();
        BlockPos p = ctx.getClickedPos();
        boolean leftHas = level.getBlockState(p.relative(facing.getCounterClockWise())).getBlock() instanceof BlockGateDoor;
        boolean rightHas = level.getBlockState(p.relative(facing.getClockWise())).getBlock() instanceof BlockGateDoor;
        if (!leftHas && rightHas) left = false;
        return defaultBlockState().setValue(FACING, facing).setValue(DOORS_LEFT, left);
    }

    /** A rotated paste/clone must turn the reader with its lane: {@code FACING} is the lane's direction of travel. */
    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** A mirrored lane has its left and right swapped, so the side the doors are on swaps with it. */
    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        if (mirror == net.minecraft.world.level.block.Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(DOORS_LEFT, !state.getValue(DOORS_LEFT));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return EquipmentShapes.reader(state.getValue(FACING));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlockEntityGateReader(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.GATE_READER.get(), BlockEntityGateReader::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && player instanceof ServerPlayer flipper && level instanceof net.minecraft.server.level.ServerLevel fl
                && Authorization.mayAdministerAt(flipper, fl, pos)) {
            level.setBlock(pos, state.cycle(DOORS_LEFT), Block.UPDATE_ALL);
            return InteractionResult.CONSUME;
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof BlockEntityGateReader be && player instanceof ServerPlayer sp) {
            // An administrator right-clicking a gate that nobody has set up yet gets its setup screen, not just a chat hint.
            if (be.checkpointId().isEmpty() && player.getItemInHand(hand).isEmpty() && be.equipmentId() != null
                    && io.github.alexpitcher.borderlink.admin.DashboardSessions.openForGate(sp, pos)) {
                return InteractionResult.CONSUME;
            }
            be.tap(sp);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable net.minecraft.world.entity.LivingEntity placer, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof ServerPlayer sp && level instanceof net.minecraft.server.level.ServerLevel pl && Authorization.mayAdministerAt(sp, pl, pos)
                && level.getBlockEntity(pos) instanceof BlockEntityGateReader be) {
            be.setPlacer(sp.getUUID());
        }
    }

    /** Fail open: if the controller is removed, its doors must not stay shut around anyone. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            // Best effort even when the lane is already invalid: nobody may be left behind closed doors. Only this controller's own doors
            // (and doors nobody else could be operating) are opened: a neighbouring lane in line with this one is none of its business.
            if (level instanceof net.minecraft.server.level.ServerLevel sl0 && level.getBlockEntity(pos) instanceof BlockEntityGateReader be) be.onControllerRemoved(sl0);
            if (level instanceof net.minecraft.server.level.ServerLevel sl) EquipmentSync.unregisterAt(sl, pos);
        }
        super.onRemove(state, level, pos, newState, moving);
    }

}
