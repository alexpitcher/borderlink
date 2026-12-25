package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A wall-mounted station board several blocks wide and high. {@code FACING} is the way its screen looks. Every cell knows its column (from the viewer's
 * left) and row (from the bottom), so any cell finds the others; the lower left one holds the block entity. Breaking any cell takes the whole board.
 */
public final class BlockStationBoard extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty COL = IntegerProperty.create("col", 0, BoardStyle.MAX_WIDTH - 1), ROW = IntegerProperty.create("row", 0, BoardStyle.MAX_HEIGHT - 1);
    private static final double D = 16 - BoardStyle.CASE_DEPTH;
    private static final VoxelShape NORTH = box(0, 0, D, 16, 16, 16), SOUTH = box(0, 0, 0, 16, 16, 16 - D), WEST = box(D, 0, 0, 16, 16, 16), EAST = box(0, 0, 0, 16 - D, 16, 16);

    private final BoardStyle style;
    private final Map<BlockState, VoxelShape> outlines = new ConcurrentHashMap<>();

    public BlockStationBoard(Properties properties, BoardStyle style) {
        super(properties);
        this.style = style;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COL, 0).setValue(ROW, 0));
    }

    public BoardStyle style() { return style; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, COL, ROW); }

    /** From the viewer's left to right. */
    public static Direction across(Direction facing) { return facing.getCounterClockWise(); }

    /** Where the block entity is, for any cell of the board. */
    public static BlockPos origin(BlockPos cell, BlockState state) {
        return cell.relative(across(state.getValue(FACING)), -state.getValue(COL)).below(state.getValue(ROW));
    }

    private static BlockPos cell(BlockPos origin, Direction facing, int col, int row) { return origin.relative(across(facing), col).above(row); }

    /** The clicked block becomes the bottom centre of the board, or, where that does not fit, the nearest cell that lets the whole board fit. */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace(), facing = face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection().getOpposite();
        int mid = (style.blocksWide - 1) / 2;
        List<int[]> tries = new ArrayList<>();
        for (int row = 0; row < style.blocksHigh; row++) for (int col = 0; col < style.blocksWide; col++) tries.add(new int[] {col, row});
        tries.sort(Comparator.comparingInt(c -> c[1] * 100 + Math.abs(c[0] - mid)));
        for (int[] c : tries) {
            BlockState st = defaultBlockState().setValue(FACING, facing).setValue(COL, c[0]).setValue(ROW, c[1]);
            if (fits(ctx, origin(ctx.getClickedPos(), st), facing)) return st;
        }
        if (ctx.getPlayer() != null && !ctx.getLevel().isClientSide)
            ctx.getPlayer().displayClientMessage(Component.translatable("borderlink.board.no_room", style.blocksWide, style.blocksHigh), true);
        return null;
    }

    private boolean fits(BlockPlaceContext ctx, BlockPos origin, Direction facing) {
        Level level = ctx.getLevel();
        for (int col = 0; col < style.blocksWide; col++) for (int row = 0; row < style.blocksHigh; row++) {
            BlockPos p = cell(origin, facing, col, row);
            if (!level.isInWorldBounds(p) || !level.isLoaded(p) || !level.getWorldBorder().isWithinBounds(p)) return false;
            if (!p.equals(ctx.getClickedPos()) && !level.getBlockState(p).canBeReplaced()) return false;
            if (ctx.getPlayer() != null && !level.mayInteract(ctx.getPlayer(), p)) return false;
        }
        return true;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        BlockPos origin = origin(pos, state);
        for (int col = 0; col < style.blocksWide; col++) for (int row = 0; row < style.blocksHigh; row++) {
            BlockPos p = cell(origin, state.getValue(FACING), col, row);
            if (!p.equals(pos)) level.setBlock(p, state.setValue(COL, col).setValue(ROW, row), Block.UPDATE_ALL);
        }
    }

    /** Any cell that goes takes the others with it, without their own drops: the board is one item. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock())) {
            BlockPos origin = origin(pos, state);
            for (int col = 0; col < style.blocksWide; col++) for (int row = 0; row < style.blocksHigh; row++) {
                BlockPos p = cell(origin, state.getValue(FACING), col, row);
                if (!p.equals(pos) && level.getBlockState(p) == state.setValue(COL, col).setValue(ROW, row))
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        super.onRemove(state, level, pos, next, moved);
    }

    /** An empty hand opens the board's settings; the server decides who may. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(origin(pos, state)) instanceof BlockEntityStationBoard board) board.openSettings(sp);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The outline is drawn round the whole board, from whichever cell is aimed at; what players bump into is each cell's own slab. */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return outlines.computeIfAbsent(state, s -> {
            AABB b = getCollisionShape(s, level, pos, context).bounds();
            BlockPos first = origin(BlockPos.ZERO, s), last = cell(first, s.getValue(FACING), style.blocksWide - 1, style.blocksHigh - 1);
            return Shapes.create(b.move(first).minmax(b.move(last)));
        });
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) { case SOUTH -> SOUTH; case WEST -> WEST; case EAST -> EAST; default -> NORTH; };
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return getCollisionShape(state, level, pos, CollisionContext.empty()); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(COL) == 0 && state.getValue(ROW) == 0 ? new BlockEntityStationBoard(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.STATION_BOARD.get(), BlockEntityStationBoard::serverTick);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    /** A mirrored copy swaps left and right, so the columns count from the other end. */
    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(COL, Math.max(0, style.blocksWide - 1 - state.getValue(COL)));
    }
}
