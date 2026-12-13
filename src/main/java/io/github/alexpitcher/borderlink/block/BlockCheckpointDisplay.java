package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The overhead checkpoint display. {@code FACING} is the direction of travel of the lane it serves, like the doors and the reader;
 * its screen faces the approach (the opposite side). It links itself to the lane directly below it, see
 * {@link BlockEntityCheckpointDisplay}. Sneak + empty hand turns it a quarter turn.
 */
public final class BlockCheckpointDisplay extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** Panel width in columns (see OverheadGeometry): set from the lane it serves once linked, or cycled by hand while unlinked. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty SPAN =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("span", io.github.alexpitcher.borderlink.client.OverheadGeometry.MIN_SPAN, io.github.alexpitcher.borderlink.client.OverheadGeometry.MAX_SPAN);

    public BlockCheckpointDisplay(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SPAN, io.github.alexpitcher.borderlink.client.OverheadGeometry.DEFAULT_SPAN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SPAN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection();
        BlockPos pos = ctx.getClickedPos();
        if (overlaps(ctx.getLevel(), pos, facing, defaultBlockState().getValue(SPAN))) {
            if (ctx.getPlayer() != null) ctx.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.hint.display_too_close"), true);
            return null;
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /** Check the full lateral reach of the largest supported panels, without loading distant chunks. */
    static boolean overlaps(Level level, BlockPos pos, Direction facing, int span) {
        for (int side = -2; side <= 2; side++) {
            if (side == 0) continue;
            BlockPos other = pos.relative(facing.getClockWise(), side);
            if (!level.isLoaded(other)) continue;
            BlockState o = level.getBlockState(other);
            if (o.getBlock() instanceof BlockCheckpointDisplay && io.github.alexpitcher.borderlink.core.gate.OverheadLink.panelsOverlap(
                    pos.getX(), pos.getY(), pos.getZ(), facing.getStepX(), facing.getStepZ(), span,
                    other.getX(), other.getY(), other.getZ(), o.getValue(FACING).getStepX(), o.getValue(FACING).getStepZ(), o.getValue(SPAN))) return true;
        }
        return false;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return EquipmentShapes.overhead(state.getValue(FACING), state.getValue(SPAN)); // authored for NORTH, turned like the model
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlockEntityCheckpointDisplay(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.CHECKPOINT_DISPLAY.get(), BlockEntityCheckpointDisplay::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && hand == InteractionHand.MAIN_HAND) {
            if (!level.isClientSide) {
                Direction next = state.getValue(FACING).getClockWise();
                if (!overlaps(level, pos, next, state.getValue(SPAN))) level.setBlock(pos, state.setValue(FACING, next), Block.UPDATE_ALL);
                else player.displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.hint.display_too_close"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && hand == InteractionHand.MAIN_HAND) {
            // empty hand: choose the width by hand. A linked sign re-fits to its lane on the next refresh, so this matters while unlinked.
            if (!level.isClientSide) {
                int next = state.getValue(SPAN) % io.github.alexpitcher.borderlink.client.OverheadGeometry.MAX_SPAN + 1;
                if (!overlaps(level, pos, state.getValue(FACING), next)) {
                    level.setBlock(pos, state.setValue(SPAN, next), Block.UPDATE_ALL);
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.hint.display_width", next), true);
                } else player.displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.hint.display_too_close"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
