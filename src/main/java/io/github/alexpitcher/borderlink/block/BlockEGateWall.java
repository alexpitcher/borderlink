package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One piece of an e-gate assembly's chamber side wall. Only {@link io.github.alexpitcher.borderlink.item.ItemEGateAssembly} places it; the
 * independent glass partition remains a separate block for custom builds. The wall stands at the lane-side edge of its cell, flush with the
 * outer face of the gate housings, so base, glass and edging run continuously from the entry housing to the exit housing; the end pieces
 * carry steel posts that match the housings (this is the multiblock technique MTR uses: ordinary blocks with state properties picking the
 * model variant). Breaking any piece removes the whole assembly (see {@link #playerWillDestroy}).
 */
public class BlockEGateWall extends Block {
    /** The lane's direction of travel. */
    public static final DirectionProperty FACING = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
    /** True when the wall stands on the LEFT of the lane (looking along the direction of travel). */
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public enum Part implements StringRepresentable {
        ENTRY, MID, EXIT;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public BlockEGateWall(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LEFT, true).setValue(PART, Part.MID));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, PART);
    }

    /** The direction from the wall towards the lane: the wall's inner face. */
    public static Direction inner(BlockState s) {
        Direction f = s.getValue(FACING);
        return s.getValue(LEFT) ? f.getClockWise() : f.getCounterClockWise();
    }

    /** A 4 px thick, 24 px (1.5 block) high slab on the lane-side edge of the cell: the fence height the lane sealing rules require. */
    public static VoxelShape shape(Direction inner) {
        return switch (inner) {
            case WEST -> Block.box(0, 0, 0, 4, 24, 16);
            case EAST -> Block.box(12, 0, 0, 16, 24, 16);
            case NORTH -> Block.box(0, 0, 0, 16, 24, 4);
            default -> Block.box(0, 0, 12, 16, 24, 16);
        };
    }

    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shape(inner(s)); }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shape(inner(s)); }
    @Override public VoxelShape getVisualShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return net.minecraft.world.phys.shapes.Shapes.empty(); }
    @Override public float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1.0F; }
    @Override public boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) { return state.setValue(FACING, rot.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    /** Breaking any piece takes the whole assembly down (and gives one assembly item back outside creative mode). A stray piece with no lane is an ordinary block. */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            for (BlockEntityGateReader reader : ReaderIndex.near(level, pos, 8)) {
                var lane = reader.lane();
                if (lane == null || !LaneSides.cells(lane, reader.getBlockPos()).contains(pos)) continue;
                int width = lane.entryDoors().size();
                if (io.github.alexpitcher.borderlink.item.ItemEGateAssembly.remove(level, reader.getBlockPos()) > 0 && !player.getAbilities().instabuild) {
                    Block.popResource(level, pos, new ItemStack(width >= 2 ? io.github.alexpitcher.borderlink.Items.EGATE_ACCESSIBLE.get() : io.github.alexpitcher.borderlink.Items.EGATE_STANDARD.get()));
                }
                break;
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
