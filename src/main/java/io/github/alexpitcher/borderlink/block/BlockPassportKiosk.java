package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentHints;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.item.ItemPassport;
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

import java.util.Optional;
import java.util.UUID;

/**
 * Self-service passport kiosk bound to an issuing country. Right-click issues a passport to the player or, if the
 * player already holds an active one for that country, replaces it (the old record becomes permanently invalid, so a
 * lost or duplicated item cannot be used). Prototype interaction; the full touchscreen UI is issue #4.
 */
public final class BlockPassportKiosk extends BaseEntityBlock {

    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 26, 15);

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
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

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
        if (level instanceof ServerLevel sl && placer instanceof ServerPlayer sp && Authorization.isAdmin(sp)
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
            issue(sl, be, sp);
        }
        return InteractionResult.CONSUME;
    }

    static void issue(ServerLevel sl, BlockEntityPassportKiosk be, ServerPlayer player) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        Optional<Country> country = data.definitions().country(be.effectiveCountryId(sl));
        if (country.isEmpty()) {
            player.displayClientMessage(Component.translatable("borderlink.kiosk.unbound"), true);
            if (Authorization.isAdmin(player)) player.displayClientMessage(EquipmentHints.forKiosk(be.assignment(sl), data.definitions()), false);
            return;
        }
        boolean hasActive = data.passports().activeFor(player.getUUID(), country.get().id()).isPresent();
        // First use issues; using it again while holding the item is a no-op message; sneaking replaces ("lost passport").
        boolean replace = hasActive && player.isShiftKeyDown();
        // A traveller (holding any passport, or already a citizen here) gets the travel-authorization screen of this country.
        // Sneaking while holding one's own passport still replaces a lost one; an empty hand still issues the first passport.
        if (!replace && (hasActive || ItemPassport.passportId(player.getMainHandItem()).isPresent())) {
            io.github.alexpitcher.borderlink.admin.ImmSessions.openKiosk(player, be.getBlockPos(), country.get().id());
            return;
        }
        var issued = io.github.alexpitcher.borderlink.admin.CitizenshipService.issue(data, country.get(), player.getUUID(),
                player.getGameProfile().getName(), sl.getGameTime(), System.currentTimeMillis(), replace, UUID.randomUUID());
        if (issued.result() == null) {
            // The country's citizenship rules say no: tell the person exactly why (they can act on it), never "denied".
            player.displayClientMessage(Component.translatable(issued.eligibility().key(), issued.eligibility().args().toArray()), false);
            return;
        }
        Issuance.Result r = issued.result();
        switch (r.outcome()) {
            case ISSUED, REPLACED -> {
                BorderLinkData.flush(sl.getServer());
                ItemStack stack = ItemPassport.create(r.passport().id(), country.get().displayName(), r.passport().serial(), r.passport().holderName());
                if (!player.getInventory().add(stack)) player.drop(stack, false);
                player.displayClientMessage(Component.translatable(r.outcome() == Issuance.Outcome.ISSUED
                        ? "borderlink.kiosk.issued" : "borderlink.kiosk.replaced", country.get().displayName(), r.passport().serial()), false);
            }
            case ALREADY_HOLDS -> player.displayClientMessage(Component.translatable("borderlink.kiosk.already_holds"), true);
            case DISABLED -> player.displayClientMessage(Component.translatable("borderlink.kiosk.disabled"), true);
        }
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
