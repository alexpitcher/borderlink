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
        ENTRY, MID, EXIT,
        /** The chamber-side wall piece right before the exit barrier, locally thickened to hold the recessed passport scanner (its models face the chamber). */
        SCAN,
        /** A column shared by two lanes at the minimum pitch: the lane on its left (the scanner side) and the lane on its right. A full block-wide housing, never placed by hand. */
        DIV_ENTRY, DIV_MID, DIV_SCAN;

        public boolean divider() { return this == DIV_ENTRY || this == DIV_MID || this == DIV_SCAN; }
        public boolean scanner() { return this == SCAN || this == DIV_SCAN; }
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

    /** The scanner piece: flush with the lane edge like the rest of the wall, but 12.4 px deep on the outside, where the recess and its hardware sit. */
    public static VoxelShape scanShape(Direction inner) {
        return switch (inner) {
            case WEST -> Block.box(0, 0, 0, 12.4, 24, 16);
            case EAST -> Block.box(3.6, 0, 0, 16, 24, 16);
            case NORTH -> Block.box(0, 0, 0, 16, 24, 12.4);
            default -> Block.box(0, 0, 3.6, 16, 24, 16);
        };
    }

    /** A shared divider fills its whole cell (24 px high) so both lanes keep a flush, fence-height side. */
    public static final VoxelShape DIVIDER = Block.box(0, 0, 0, 16, 24, 16);

    private static VoxelShape shapeOf(BlockState s) {
        Part part = s.getValue(PART);
        return part.divider() ? DIVIDER : part == Part.SCAN ? scanShape(inner(s)) : shape(inner(s));
    }

    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shapeOf(s); }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shapeOf(s); }

    /** Using the scanner is using the console right behind it: the controller owns the tap. */
    @Override
    public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand,
                                                      net.minecraft.world.phys.BlockHitResult hit) {
        if (!state.getValue(PART).scanner()) return net.minecraft.world.InteractionResult.PASS;
        BlockPos reader = pos.relative(state.getValue(FACING));
        BlockState rs = level.getBlockState(reader);
        if (!(rs.getBlock() instanceof BlockGateReader)) return net.minecraft.world.InteractionResult.PASS;
        return rs.use(level, player, hand, hit.withPosition(reader));
    }
    @Override public VoxelShape getVisualShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return net.minecraft.world.phys.shapes.Shapes.empty(); }
    @Override public float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1.0F; }
    @Override public boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }


    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** A mirrored lane swaps its left and right, so the wall that was on the lane's left is now on its right. */
    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        if (mirror == net.minecraft.world.level.block.Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(LEFT, !state.getValue(LEFT));
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) io.github.alexpitcher.borderlink.item.ItemEGateAssembly.breakAssembly(level, pos, player);
        super.playerWillDestroy(level, pos, state, player);
    }
}
