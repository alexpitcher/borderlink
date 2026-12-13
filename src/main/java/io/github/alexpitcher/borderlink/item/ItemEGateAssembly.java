package io.github.alexpitcher.borderlink.item;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.block.BlockEGateWall;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateDoorWide;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.DoorPart;
import io.github.alexpitcher.borderlink.block.LaneSides;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * One item that places a complete chamber-layout lane in a single action: entry and exit door lines, the reader inside the chamber and
 * the chamber side walls. It places the existing blocks (gate controller, doors, reader, side walls) with the existing rules, so the
 * assembled lane is exactly what {@link io.github.alexpitcher.borderlink.block.LaneAssembler} validates and every single block stays
 * individually placeable for custom layouts. Standard = one cell wide, accessible = two cells wide (paired wide door).
 *
 * <p>Footprint in lane coordinates (a along travel, l to the player's left): a = -2..1, l = -1..width, i.e. 4 x (width + 2) cells.
 * The clicked cell is the first (a = -2) cell of the lane's right-most door; the lane runs in the direction the player faces.
 */
public class ItemEGateAssembly extends Item {
    private final int width;

    public ItemEGateAssembly(Properties properties, int width) {
        super(properties);
        this.width = width;
    }

    /** Pure geometry: every cell of the footprint for a base cell (the a=-2, l=0 cell), travel direction and width. */
    public static List<BlockPos> footprint(BlockPos base, Direction facing, int width) {
        List<BlockPos> out = new ArrayList<>();
        for (int a = -2; a <= 1; a++) for (int l = -1; l <= width; l++) out.add(cell(base, facing, a, l));
        return out;
    }

    /** Lane coordinates to a world cell: a runs along the direction of travel, l towards the player's left (as the reader's DOORS_LEFT side). */
    public static BlockPos cell(BlockPos base, Direction facing, int a, int l) {
        Direction left = facing.getCounterClockWise();
        return base.relative(facing, a + 2).relative(left, l);
    }

    /** Null when the footprint is free, otherwise why not. Every cell and the cell above it must be replaceable, with a solid floor below. */
    public static String problem(Level level, BlockPos base, Direction facing, int width) {
        for (BlockPos p : footprint(base, facing, width)) {
            if (!level.isLoaded(p)) return "that area is not loaded";
            if (!level.getBlockState(p).canBeReplaced() || !level.getBlockState(p.above()).canBeReplaced()) return "something is in the way at " + p.toShortString();
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return "there is no solid floor at " + p.toShortString();
            if (p.getY() < level.getMinBuildHeight() || p.above(2).getY() >= level.getMaxBuildHeight()) return "outside the build height";
        }
        return null;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        Direction facing = player != null ? player.getDirection() : ctx.getHorizontalDirection();
        BlockPos clicked = ctx.getClickedPos();
        BlockPos base = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(ctx.getClickedFace());
        String why = problem(level, base, facing, width);
        if (why != null) {
            if (player != null && !level.isClientSide) player.displayClientMessage(Component.literal("Cannot place the e-gate: " + why + "."), true);
            return InteractionResult.FAIL;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        place(level, base, facing, width);
        if (player == null || !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    /** Places the lane and returns its reader position. Public so tests and commands build exactly what the item builds. */
    public static BlockPos place(Level level, BlockPos base, Direction facing, int width) {
        for (int l = 0; l < width; l++) {
            level.setBlock(cell(base, facing, -2, l), door(facing, width, l), 3);
            level.setBlock(cell(base, facing, 1, l), door(facing, width, l), 3);
        }
        BlockPos reader = cell(base, facing, 1, -1);
        level.setBlock(reader, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, facing).setValue(BlockGateReader.BOOTH, true)
                .setValue(BlockGateReader.DOORS_LEFT, true).setValue(BlockGateReader.WIDTH, width), 3);
        // the integrated side walls: one piece per cell on both sides, entry piece first, exit piece last (the reader takes the exit cell of its own side)
        for (int a = -2; a <= 1; a++) for (int l : new int[]{-1, width}) {
            BlockPos p = cell(base, facing, a, l);
            if (p.equals(reader)) continue;
            boolean left = l == width;                       // l grows to the player's left, so the wall at l = width is on the lane's left
            int last = left ? 1 : 0;
            var part = a == -2 ? BlockEGateWall.Part.ENTRY : a == last ? BlockEGateWall.Part.EXIT : BlockEGateWall.Part.MID;
            level.setBlock(p, Blocks.EGATE_WALL.get().defaultBlockState().setValue(BlockEGateWall.FACING, facing)
                    .setValue(BlockEGateWall.LEFT, left).setValue(BlockEGateWall.PART, part), 3);
        }
        if (level.getBlockEntity(reader) instanceof BlockEntityGateReader be) be.sealSides();   // refreshes the lane (and fills nothing: the walls are in place)
        return reader;
    }

    private static BlockState door(Direction facing, int width, int l) {
        if (width == 1) return Blocks.GATE_DOOR_BOOTH.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing);
        return Blocks.GATE_DOOR_WIDE.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing)
                .setValue(BlockGateDoorWide.PART, l == 0 ? DoorPart.RIGHT : DoorPart.LEFT);
    }

    /** Removes everything the item placed (doors, reader and the side walls), from the reader's position. Returns the number of blocks removed. */
    public static int remove(Level level, BlockPos reader) {
        if (!(level.getBlockEntity(reader) instanceof BlockEntityGateReader be) || be.lane() == null) return 0;
        var lane = be.lane();
        List<BlockPos> all = new ArrayList<>(lane.entryDoors());   // never the chamber cells: whatever stands there is not ours
        all.addAll(lane.exitDoors());
        for (BlockPos p : LaneSides.cells(lane, reader)) if (level.getBlockState(p).getBlock() instanceof BlockEGateWall) all.add(p);
        all.add(reader);
        int n = 0;
        for (BlockPos p : all) if (!level.getBlockState(p).isAir()) { level.removeBlock(p, false); n++; }
        return n;
    }

    /**
     * Called when a player breaks any piece of an assembly (door pier, side wall, console): finds the lane the position belongs to,
     * removes the whole assembly and drops one assembly item unless the player is in creative mode.
     */
    public static void breakAssembly(Level level, BlockPos pos, Player player) {
        for (BlockEntityGateReader reader : io.github.alexpitcher.borderlink.block.ReaderIndex.near(level, pos, 8)) {
            var lane = reader.lane();
            if (lane == null) continue;
            boolean ours = pos.equals(reader.getBlockPos()) || lane.entryDoors().contains(pos) || lane.exitDoors().contains(pos)
                    || LaneSides.cells(lane, reader.getBlockPos()).contains(pos);
            if (!ours) continue;
            int width = lane.entryDoors().size();
            if (remove(level, reader.getBlockPos()) > 0 && !player.getAbilities().instabuild) {
                net.minecraft.world.level.block.Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(
                        width >= 2 ? io.github.alexpitcher.borderlink.Items.EGATE_ACCESSIBLE.get() : io.github.alexpitcher.borderlink.Items.EGATE_STANDARD.get()));
            }
            return;
        }
    }
}
