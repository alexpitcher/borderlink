package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.SecurityDevices;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The security ceiling light (#65): a slim terminal luminaire under a ceiling. It is an ordinary neutral-white light until the lane or checkpoint it is
 * explicitly bound to has a security incident; then its diffuser flashes red (drawn by the client, see {@code RenderSecurityLight}). The block's light
 * level is a fixed 12 so the lighting engine never works per flash. {@code ACTIVE} changes only when an incident starts or ends (the redstone output).
 */
public final class BlockSecurityCeilingLight extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    /** Housing 14 x 8 x 2 hanging from the ceiling (authored for NORTH/SOUTH; EAST/WEST swap the plan). */
    private static final VoxelShape NS = Shapes.box(1 / 16.0, 14 / 16.0, 4 / 16.0, 15 / 16.0, 1.0, 12 / 16.0);
    private static final VoxelShape EW = Shapes.box(4 / 16.0, 14 / 16.0, 1 / 16.0, 12 / 16.0, 1.0, 15 / 16.0);

    public BlockSecurityCeilingLight(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ACTIVE); }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos above = pos.above();
        return level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        return s.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? s : null;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return dir == Direction.UP && !state.canSurvive(level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? EW : NS;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntitySecurityLight(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.SECURITY_LIGHT.get(), BlockEntitySecurityLight::serverTick);
    }

    /** Empty hand: staff see what the device is bound to and whether that resolves; everyone else gets the plain name. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof BlockEntitySecurityLight be) {
            if (!Authorization.actor(sp).any()) return InteractionResult.CONSUME;
            BorderLinkData data = BorderLinkData.get(sp.getServer());
            var b = be.binding();
            sp.displayClientMessage(Component.translatable("borderlink.security.device.info", Component.translatable(getDescriptionId()),
                    b.bound() ? SecurityDevices.describe(data, b) : Component.translatable("borderlink.security.unbound").getString(),
                    Component.translatable(be.status().translationKey())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // ---- redstone: the device emits while its incident output runs; never into a gate reader (its emergency input)
    @Override
    public boolean isSignalSource(BlockState state) { return state.getValue(ACTIVE) && BorderLinkConfig.securityRedstoneOutput(); }

    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        if (!isSignalSource(state)) return 0;
        return level.getBlockState(pos.relative(side.getOpposite())).getBlock() instanceof BlockGateReader ? 0 : 15;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel sl) io.github.alexpitcher.borderlink.admin.EquipmentSync.unregisterAt(sl, pos);
        super.onRemove(state, level, pos, newState, moving);
    }
}
