package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * One half of the connected-housing wide (accessible) gate door. Two halves stand side by side and are always placed and removed
 * together (like the halves of a bed): the {@code LEFT} half carries the outer housing on the left of the direction of travel, the
 * {@code RIGHT} half the one on the right, and nothing stands between them, so the open lane is one contiguous 25 px (1.6 block)
 * passage with no pier. Each half is still an ordinary door cell for the controller: the reader of a width-2 lane drives both with
 * the same target, and {@link LaneAssembler} refuses a lane whose halves are not a matching pair.
 */
public final class BlockGateDoorWide extends BlockGateDoor {

    public static final EnumProperty<DoorPart> PART = EnumProperty.create("part", DoorPart.class, DoorPart.LEFT, DoorPart.RIGHT);

    public BlockGateDoorWide(Properties properties) {
        super(properties, GateStyle.WIDE);
        registerDefaultState(defaultBlockState().setValue(PART, DoorPart.LEFT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PART);
    }

    @Override
    public DoorPart part(BlockState state) { return state.getValue(PART); }

    /** Where the other half stands: to the right of a LEFT half, to the left of a RIGHT half (relative to the direction of travel). */
    public static Direction towardsPartner(BlockState state) {
        Direction f = state.getValue(FACING);
        return state.getValue(PART) == DoorPart.LEFT ? f.getClockWise() : f.getCounterClockWise();
    }

    /** True if {@code other} is the matching other half of {@code state}'s pair (same facing, opposite part). */
    public static boolean pairs(BlockState state, BlockState other) {
        return other.getBlock() instanceof BlockGateDoorWide && other.getValue(FACING) == state.getValue(FACING)
                && other.getValue(PART) != state.getValue(PART);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection();
        BlockPos partner = ctx.getClickedPos().relative(facing.getClockWise());
        Level level = ctx.getLevel();
        if (!level.getBlockState(partner).canBeReplaced(ctx) || !level.getWorldBorder().isWithinBounds(partner)
                || level.isOutsideBuildHeight(partner)) return null; // both cells must be free, as for a bed
        return defaultBlockState().setValue(FACING, facing).setValue(PART, DoorPart.LEFT);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            BlockPos partner = pos.relative(towardsPartner(state));
            level.setBlock(partner, state.setValue(PART, DoorPart.RIGHT), Block.UPDATE_ALL);
        }
    }

    /** A half whose partner has gone is removed too (no drop: the item dropped with the half that was broken). */
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == towardsPartner(state) && !pairs(state, neighbor)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /** A mirrored pair swaps its halves, so each outer housing stays on its own outer end (vanilla doors swap their hinge the same way). */
    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(PART, state.getValue(PART) == DoorPart.LEFT ? DoorPart.RIGHT : DoorPart.LEFT);
    }
}
