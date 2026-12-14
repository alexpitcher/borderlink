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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * The security sounder (#65): a compact wall- or ceiling-mounted unit that plays the BorderLink two-tone alarm from its own position while the lane or
 * checkpoint it is bound to has an incident, and is silent otherwise. {@code FACING} is the direction its speaker grille points; it is mounted on the
 * opposite face. Several lights can share one sounder, and several sounders can serve one checkpoint.
 */
public final class BlockSecuritySounder extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    /** Authored for FACING=NORTH: 10 wide, 8 high, 4 deep against the south wall (z 12..16), with a flange. */
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.values()) SHAPES.put(d, orient(d, 2, 3, 12, 14, 13, 16));
    }

    /** Turn a box authored for NORTH (front at z=0, mounted at z=16) to face {@code d}. */
    static VoxelShape orient(Direction d, double x0, double y0, double z0, double x1, double y1, double z1) {
        double[] b = switch (d) {
            case NORTH -> new double[]{x0, y0, z0, x1, y1, z1};
            case SOUTH -> new double[]{16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0};
            case EAST -> new double[]{16 - z1, y0, x0, 16 - z0, y1, x1};
            case WEST -> new double[]{z0, y0, 16 - x1, z1, y1, 16 - x0};
            case UP -> new double[]{x0, 16 - z1, y0, x1, 16 - z0, y1};
            case DOWN -> new double[]{x0, z0, 16 - y1, x1, z1, 16 - y0};
        };
        return Shapes.box(b[0] / 16, b[1] / 16, b[2] / 16, b[3] / 16, b[4] / 16, b[5] / 16);
    }

    public BlockSecuritySounder(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ACTIVE); }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction mount = state.getValue(FACING).getOpposite();
        BlockPos at = pos.relative(mount);
        return level.getBlockState(at).isFaceSturdy(level, at, state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = defaultBlockState().setValue(FACING, ctx.getClickedFace());   // the grille points away from the surface it was placed on
        return s.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? s : null;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return dir == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                : super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPES.get(state.getValue(FACING)); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BlockEntitySecuritySounder(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BlockEntityTypes.SECURITY_SOUNDER.get(), BlockEntitySecuritySounder::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof BlockEntitySecuritySounder be) {
            if (!Authorization.actor(sp).any()) return InteractionResult.CONSUME;
            BorderLinkData data = BorderLinkData.get(sp.getServer());
            var b = be.binding();
            sp.displayClientMessage(Component.translatable("borderlink.security.device.info", Component.translatable(getDescriptionId()),
                    b.bound() ? SecurityDevices.describe(data, b) : Component.translatable("borderlink.security.unbound").getString(),
                    Component.translatable(be.status().translationKey())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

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
        if (!state.is(newState.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel sl) {
            io.github.alexpitcher.borderlink.admin.SecurityAlarms.forgetSounder(sl, pos);
            io.github.alexpitcher.borderlink.admin.EquipmentSync.unregisterAt(sl, pos);
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
