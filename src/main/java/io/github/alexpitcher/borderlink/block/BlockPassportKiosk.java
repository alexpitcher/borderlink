package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentHints;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;


/**
 * Self-service passport kiosk bound to an issuing country. Right-click opens the self-service terminal
 * ({@code PassengerSessions}): apply, renew, replace a lost passport, apply for visas and ETAs, check what a journey needs.
 */
public final class BlockPassportKiosk extends BaseEntityBlock {

    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

    public BlockPassportKiosk(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return EquipmentShapes.kiosk(s.getValue(FACING)); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntityPassportKiosk(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, io.github.alexpitcher.borderlink.BlockEntityTypes.PASSPORT_KIOSK.get(), BlockEntityPassportKiosk::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel sl && placer instanceof ServerPlayer sp && Authorization.mayAdministerAt(sp, sl, pos)
                && level.getBlockEntity(pos) instanceof BlockEntityPassportKiosk be) {
            sp.displayClientMessage(EquipmentHints.forKiosk(be.assignment(sl), BorderLinkData.get(sl.getServer()).definitions()), false);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) EquipmentSync.unregisterAt(sl, pos);
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof BlockEntityPassportKiosk be && player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            BorderLinkData data = BorderLinkData.get(sl.getServer());
            String country = be.effectiveCountryId(sl);
            if (data.definitions().country(country).isEmpty()) {
                sp.displayClientMessage(Component.translatable("borderlink.kiosk.unbound"), true);
                if (Authorization.mayAdministerAt(sp, sl, pos)) sp.displayClientMessage(EquipmentHints.forKiosk(be.assignment(sl), data.definitions()), false);
            } else {
                io.github.alexpitcher.borderlink.admin.PassengerSessions.openKiosk(sp, pos, country);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
