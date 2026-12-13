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
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) return "something is in the way at " + p.toShortString();
            if (!level.getWorldBorder().isWithinBounds(p)) return "outside the world border";
            if (!level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(p).expandTowards(0, 2, 0), e -> !e.isSpectator()).isEmpty()) return "someone is standing at " + p.toShortString();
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
        BlockPos base = level.getBlockState(clicked).isAir() ? clicked : clicked.relative(ctx.getClickedFace());
        String why = problem(level, base, facing, width);
        if (why == null && player != null) {
            for (BlockPos p : footprint(base, facing, width)) {
                if (!level.mayInteract(player, p) || !player.mayUseItemAt(p, Direction.UP, ctx.getItemInHand())) { why = "building is not allowed at " + p.toShortString(); break; }
            }
        }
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
            var part = partOf(a, left);
            level.setBlock(p, Blocks.EGATE_WALL.get().defaultBlockState().setValue(BlockEGateWall.FACING, facing)
                    .setValue(BlockEGateWall.LEFT, left).setValue(BlockEGateWall.PART, part), 3);
        }
        if (level.getBlockEntity(reader) instanceof BlockEntityGateReader be) be.sealSides();   // refreshes the lane (and fills nothing: the walls are in place)
        return reader;
    }

    /** Entry piece first; on the reader's side the cell before the reader is the scanner piece, on the other side the exit piece is last. */
    private static BlockEGateWall.Part partOf(int a, boolean left) {
        if (a == -2) return BlockEGateWall.Part.ENTRY;
        if (!left && a == 0) return BlockEGateWall.Part.SCAN;
        return a == (left ? 1 : 0) ? BlockEGateWall.Part.EXIT : BlockEGateWall.Part.MID;
    }

    private static BlockState door(Direction facing, int width, int l) {
        if (width == 1) return Blocks.GATE_DOOR_BOOTH.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing);
        return Blocks.GATE_DOOR_WIDE.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing)
                .setValue(BlockGateDoorWide.PART, l == 0 ? DoorPart.RIGHT : DoorPart.LEFT);
    }

    /**
     * The cells an intact assembly of this reader occupies (doors, side walls, console), or null when the reader is not an assembly console or
     * any of them is not exactly what {@link #place} puts there. A manually built lane, a lane sharing a wall with another, or an assembly someone
     * has since modified is therefore never torn down: ownership is the exact signature, not geometry that merely resembles it.
     */
    public static List<BlockPos> ownedCells(Level level, BlockPos reader) {
        BlockState rs = level.getBlockState(reader);
        if (!(rs.getBlock() instanceof BlockGateReader) || !rs.getValue(BlockGateReader.BOOTH) || !rs.getValue(BlockGateReader.DOORS_LEFT)) return null;
        Direction facing = rs.getValue(BlockGateReader.FACING);
        int width = rs.getValue(BlockGateReader.WIDTH);
        // cell(base, f, 1, -1) = base + 3 f - ccw(f)  =>  base = reader - 3 f + ccw(f)
        BlockPos base = reader.relative(facing, -3).relative(facing.getCounterClockWise(), 1);
        List<BlockPos> owned = new ArrayList<>();
        for (int a = -2; a <= 1; a++) for (int l = -1; l <= width; l++) {
            BlockPos p = cell(base, facing, a, l);
            BlockState st = level.getBlockState(p);
            boolean side = l == -1 || l == width;
            boolean doorLine = (a == -2 || a == 1) && l >= 0 && l < width;
            if (p.equals(reader)) { owned.add(p); continue; }
            if (side) {
                boolean left = l == width;
                    var part = partOf(a, left);
                if (!st.is(Blocks.EGATE_WALL.get()) || st.getValue(BlockEGateWall.FACING) != facing || st.getValue(BlockEGateWall.LEFT) != left
                        || st.getValue(BlockEGateWall.PART) != part) return null;
                owned.add(p);
            } else if (doorLine) {
                if (!st.is(door(facing, width, l).getBlock()) || st.getValue(BlockGateDoor.FACING) != facing) return null;
                owned.add(p);
            }   // chamber cells are never ours
        }
        return owned;
    }

    /** Removes everything the item placed, from the console's position, only if the whole assembly is intact. Returns the number of blocks removed (0 = refused). */
    public static int remove(Level level, BlockPos reader) {
        List<BlockPos> owned = ownedCells(level, reader);
        if (owned == null) return 0;
        for (BlockPos p : owned) level.removeBlock(p, false);
        return owned.size();
    }

    /**
     * Called when a player breaks any piece of an assembly (door pier, side wall, console): finds the lane the position belongs to,
     * removes the whole assembly and drops one assembly item unless the player is in creative mode.
     */
    public static void breakAssembly(Level level, BlockPos pos, Player player) {
        BlockPos found = null;
        for (BlockEntityGateReader reader : io.github.alexpitcher.borderlink.block.ReaderIndex.near(level, pos, 8)) {
            List<BlockPos> owned = ownedCells(level, reader.getBlockPos());
            if (owned == null || !owned.contains(pos)) continue;
            if (found != null) return;                       // two intact assemblies claim this block: refuse, break only the block
            found = reader.getBlockPos();
        }
        if (found == null) return;
        List<BlockPos> owned = ownedCells(level, found);
        for (BlockPos p : owned) if (!level.mayInteract(player, p)) return;   // protected area: break only the one block
        int width = level.getBlockState(found).getValue(BlockGateReader.WIDTH);
        if (remove(level, found) > 0 && !player.getAbilities().instabuild) {
            net.minecraft.world.level.block.Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(
                    width >= 2 ? io.github.alexpitcher.borderlink.Items.EGATE_ACCESSIBLE.get() : io.github.alexpitcher.borderlink.Items.EGATE_STANDARD.get()));
        }
    }
}
