package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The header band across the front of a staffed booth, above its window: a slim panel flush against the cell edge named by {@code FACING} (the
 * side the passengers come from). A row of them is one live sign: the left-most block of the row draws the booth's lane number, its open/closed
 * state and "Passport control" in the governing country's languages, taken from the lane of the booth desk below the row
 * ({@link BlockEntityBoothFascia}). Nothing is stored: the row and its lane are found again every refresh.
 */
public final class BlockBoothFascia extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public BlockBoothFascia(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()); }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return BlockBoothWall.slab(state.getValue(FACING)); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntityBoothFascia(pos, state); }

    /** MTR's brush item, by registry id (BorderLink has no compile-time dependency on MTR). */
    private static final String MTR_BRUSH = "mtr:brush";

    /**
     * A right-click with MTR's brush opens the dashboard on the booth's title, for an administrator of the gate it is linked to (#261). Any cell of the
     * row will do: the lead cell holds the link, so the click walks left to it. Anyone else is told, and nothing opens.
     */
    @Override
    public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
            net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide || !(player instanceof net.minecraft.server.level.ServerPlayer sp)) return net.minecraft.world.InteractionResult.PASS;
        var held = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(player.getItemInHand(hand).getItem());
        if (held == null || !held.toString().equals(MTR_BRUSH)) return net.minecraft.world.InteractionResult.PASS;
        Direction left = BlockEntityBoothFascia.right(state.getValue(FACING)).getOpposite();
        BlockPos at = pos;
        for (int i = 0; i < BlockEntityBoothFascia.MAX_SPAN; i++, at = at.relative(left)) {
            if (!(level.getBlockEntity(at) instanceof BlockEntityBoothFascia be)) break;
            if (!be.lead()) continue;
            BlockPos reader = be.linkedReader();
            if (reader == null) return net.minecraft.world.InteractionResult.PASS;
            if (!io.github.alexpitcher.borderlink.admin.DashboardSessions.openForGate(sp, reader)) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.dash.err.unauthorized"), true);
            }
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        return net.minecraft.world.InteractionResult.PASS;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.BOOTH_FASCIA.get(), BlockEntityBoothFascia::serverTick);
    }
}
