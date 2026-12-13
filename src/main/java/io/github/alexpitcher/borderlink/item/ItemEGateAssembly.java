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

    /** Null when the footprint is free, otherwise why not. Every cell and the cell above it must be replaceable, with a solid floor below; a wall column that an adjacent assembly already stands on is shared, not blocked. */
    public static String problem(Level level, BlockPos base, Direction facing, int width) {
        for (int a = -2; a <= 1; a++) for (int l = -1; l <= width; l++) {
            BlockPos p = cell(base, facing, a, l);
            if (!level.isLoaded(p)) return "that area is not loaded";
            boolean shared = (l == -1 || l == width) && joinable(level, base, facing, width, a, l);
            if (!shared && !level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) return "something is in the way at " + p.toShortString();
            if (!level.getWorldBorder().isWithinBounds(p)) return "outside the world border";
            if (!shared && !level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(p).expandTowards(0, 2, 0), e -> !e.isSpectator()).isEmpty()) return "someone is standing at " + p.toShortString();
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

    // ------------------------------------------------------------------ shared wall columns (lanes at the minimum pitch)

    /** The wall piece an assembly places at row a of its right (left == false) or left column. */
    private static BlockEGateWall.Part partOf(int a, boolean left) {
        if (a == -2) return BlockEGateWall.Part.ENTRY;
        if (!left && a == 0) return BlockEGateWall.Part.SCAN;
        return a == (left ? 1 : 0) ? BlockEGateWall.Part.EXIT : BlockEGateWall.Part.MID;
    }

    /** The divider piece of row a (a = -2..0; row 1 of a shared column is the scanner lane's reader). */
    private static BlockEGateWall.Part dividerOf(int a) {
        return a == -2 ? BlockEGateWall.Part.DIV_ENTRY : a == -1 ? BlockEGateWall.Part.DIV_MID : BlockEGateWall.Part.DIV_SCAN;
    }

    private static BlockState wall(Direction facing, boolean left, BlockEGateWall.Part part) {
        return Blocks.EGATE_WALL.get().defaultBlockState().setValue(BlockEGateWall.FACING, facing)
                .setValue(BlockEGateWall.LEFT, left).setValue(BlockEGateWall.PART, part);
    }

    private static boolean isWall(BlockState st, Direction facing, boolean left, BlockEGateWall.Part part) {
        return st.is(Blocks.EGATE_WALL.get()) && st.getValue(BlockEGateWall.FACING) == facing && st.getValue(BlockEGateWall.LEFT) == left
                && st.getValue(BlockEGateWall.PART) == part;
    }

    private static boolean isDivider(BlockState st, Direction facing, int a) {
        return st.is(Blocks.EGATE_WALL.get()) && st.getValue(BlockEGateWall.FACING) == facing && st.getValue(BlockEGateWall.PART) == dividerOf(a);
    }

    private static boolean isBoothReader(BlockState st, Direction facing) {
        return st.getBlock() instanceof BlockGateReader && st.getValue(BlockGateReader.BOOTH) && st.getValue(BlockGateReader.DOORS_LEFT)
                && st.getValue(BlockGateReader.FACING) == facing;
    }

    /**
     * True when the existing block at row a of the new lane's column (l == -1 right, l == width left) is exactly the piece of an adjacent, ordinary
     * assembly that this lane may share: the neighbour's plain wall piece (becomes a divider) or, in the new lane's left column at the reader row,
     * the neighbour's own reader (becomes a shared reader). Anything else (modified, foreign, hand-built) is an obstacle, never merged.
     */
    private static boolean joinable(Level level, BlockPos base, Direction facing, int width, int a, int l) {
        BlockState st = level.getBlockState(cell(base, facing, a, l));
        if (l == -1) return isWall(st, facing, true, partOf(a, true));                 // the lane on our right: its left wall piece
        if (a == 1) return isBoothReader(st, facing) && !st.getValue(BlockGateReader.SHARED);   // the lane on our left: its reader
        return isWall(st, facing, false, partOf(a, false));
    }

    /** Places the lane and returns its reader position. Public so tests and commands build exactly what the item builds. */
    public static BlockPos place(Level level, BlockPos base, Direction facing, int width) {
        // decide what is shared before anything is overwritten
        boolean[] joinRight = new boolean[4], joinLeft = new boolean[4];
        for (int a = -2; a <= 1; a++) {
            joinRight[a + 2] = joinable(level, base, facing, width, a, -1);
            joinLeft[a + 2] = joinable(level, base, facing, width, a, width);
        }
        for (int l = 0; l < width; l++) {
            level.setBlock(cell(base, facing, -2, l), door(facing, width, l), 3);
            level.setBlock(cell(base, facing, 1, l), door(facing, width, l), 3);
        }
        BlockPos reader = cell(base, facing, 1, -1);
        level.setBlock(reader, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, facing).setValue(BlockGateReader.BOOTH, true)
                .setValue(BlockGateReader.SHARED, joinRight[3]).setValue(BlockGateReader.DOORS_LEFT, true).setValue(BlockGateReader.WIDTH, width), 3);
        for (int a = -2; a <= 0; a++) {
            level.setBlock(cell(base, facing, a, -1), wall(facing, false, joinRight[a + 2] ? dividerOf(a) : partOf(a, false)), 3);
            level.setBlock(cell(base, facing, a, width), joinLeft[a + 2] ? wall(facing, false, dividerOf(a)) : wall(facing, true, partOf(a, true)), 3);
        }
        BlockPos leftRow = cell(base, facing, 1, width);
        if (joinLeft[3]) level.setBlock(leftRow, level.getBlockState(leftRow).setValue(BlockGateReader.SHARED, true), 3);
        else level.setBlock(leftRow, wall(facing, true, BlockEGateWall.Part.EXIT), 3);
        if (level.getBlockEntity(reader) instanceof BlockEntityGateReader be) be.sealSides();   // refreshes the lane (and fills nothing: the walls are in place)
        if (joinLeft[3] && level.getBlockEntity(leftRow) instanceof BlockEntityGateReader nb) nb.sealSides();
        return reader;
    }

    private static BlockState door(Direction facing, int width, int l) {
        if (width == 1) return Blocks.GATE_DOOR_BOOTH.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing);
        return Blocks.GATE_DOOR_WIDE.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing)
                .setValue(BlockGateDoorWide.PART, l == 0 ? DoorPart.RIGHT : DoorPart.LEFT);
    }

    /**
     * The cells an intact assembly of this reader occupies (doors, side walls, console), or null when the reader is not an assembly console or
     * any of them is not exactly what {@link #place} puts there. A manually built lane or an assembly someone has since modified is therefore
     * never torn down: ownership is the exact signature, not geometry that merely resembles it. A column shared with a neighbouring assembly
     * (dividers, the neighbour's reader) belongs to both of them, so it appears in both lists.
     */
    public static List<BlockPos> ownedCells(Level level, BlockPos reader) {
        BlockState rs = level.getBlockState(reader);
        if (!(rs.getBlock() instanceof BlockGateReader) || !isBoothReader(rs, rs.getValue(BlockGateReader.FACING))) return null;
        Direction facing = rs.getValue(BlockGateReader.FACING);
        int width = rs.getValue(BlockGateReader.WIDTH);
        BlockPos base = baseOf(reader, facing);
        List<BlockPos> owned = new ArrayList<>();
        for (int a = -2; a <= 1; a++) for (int l = -1; l <= width; l++) {
            BlockPos p = cell(base, facing, a, l);
            BlockState st = level.getBlockState(p);
            boolean doorLine = (a == -2 || a == 1) && l >= 0 && l < width;
            if (p.equals(reader)) { owned.add(p); continue; }
            if (l == -1) {
                if (!(isWall(st, facing, false, partOf(a, false)) || isDivider(st, facing, a))) return null;
                owned.add(p);
            } else if (l == width) {
                boolean ok = a == 1 ? isWall(st, facing, true, partOf(a, true)) || isBoothReader(st, facing) && st.getValue(BlockGateReader.SHARED)
                        : isWall(st, facing, true, partOf(a, true)) || isDivider(st, facing, a);
                if (!ok) return null;
                owned.add(p);
            } else if (doorLine) {
                if (!st.is(door(facing, width, l).getBlock()) || st.getValue(BlockGateDoor.FACING) != facing) return null;
                owned.add(p);
            }   // chamber cells are never ours
        }
        return owned;
    }

    private static BlockPos baseOf(BlockPos reader, Direction facing) {
        // cell(base, f, 1, -1) = base + 3 f - ccw(f)  =>  base = reader - 3 f + ccw(f)
        return reader.relative(facing, -3).relative(facing.getCounterClockWise(), 1);
    }

    private static boolean laneBeside(Level level, BlockPos base, Direction facing, int l) {
        BlockState st = level.getBlockState(cell(base, facing, -2, l));
        return st.getBlock() instanceof BlockGateDoor && st.getValue(BlockGateDoor.FACING) == facing;
    }

    /**
     * Removes everything the item placed, from the console's position, only if the whole assembly is intact. A column shared with a neighbouring
     * assembly is handed back to that neighbour (the divider becomes its ordinary wall piece, a shared reader loses its shared half), so removing
     * one lane never damages another. Returns the number of blocks changed (0 = refused). {@code restores} (may be null) receives every
     * cell that was converted rather than removed.
     */
    public static int remove(Level level, BlockPos reader) { return remove(level, reader, null); }

    public static int remove(Level level, BlockPos reader, java.util.Map<BlockPos, BlockState> restores) {
        List<BlockPos> owned = ownedCells(level, reader);
        if (owned == null) return 0;
        BlockState rs = level.getBlockState(reader);
        Direction facing = rs.getValue(BlockGateReader.FACING);
        int width = rs.getValue(BlockGateReader.WIDTH);
        BlockPos base = baseOf(reader, facing);
        boolean rightLane = laneBeside(level, base, facing, -2), leftLane = laneBeside(level, base, facing, width + 1);
        java.util.Map<BlockPos, BlockState> convert = new java.util.LinkedHashMap<>();
        for (BlockPos p : owned) {
            int a = ownedRow(base, facing, p), l = ownedCol(base, facing, p);
            BlockState st = level.getBlockState(p);
            if (p.equals(reader)) {
                if (rs.getValue(BlockGateReader.SHARED) && rightLane) convert.put(p, wall(facing, true, BlockEGateWall.Part.EXIT));
            } else if (l == -1 && isDivider(st, facing, a) && rightLane) {
                convert.put(p, wall(facing, true, partOf(a, true)));
            } else if (l == width && a == 1 && st.getBlock() instanceof BlockGateReader) {
                convert.put(p, st.setValue(BlockGateReader.SHARED, false));
            } else if (l == width && a <= 0 && isDivider(st, facing, a) && leftLane) {
                convert.put(p, wall(facing, false, partOf(a, false)));
            }
        }
        // the shared reader of the lane on our left keeps its place: only its shared half goes
        for (BlockPos p : owned) if (!convert.containsKey(p)) level.removeBlock(p, false);
        for (var e : convert.entrySet()) level.setBlock(e.getKey(), e.getValue(), 3);
        if (restores != null) restores.putAll(convert);
        for (BlockPos p : convert.keySet()) if (level.getBlockEntity(p) instanceof BlockEntityGateReader be && !p.equals(reader)) be.sealSides();
        return owned.size();
    }

    private static int ownedRow(BlockPos base, Direction facing, BlockPos p) {
        return (facing.getStepX() * (p.getX() - base.getX()) + facing.getStepZ() * (p.getZ() - base.getZ())) - 2;
    }

    private static int ownedCol(BlockPos base, Direction facing, BlockPos p) {
        Direction left = facing.getCounterClockWise();
        return left.getStepX() * (p.getX() - base.getX()) + left.getStepZ() * (p.getZ() - base.getZ());
    }

    /**
     * Called when a player breaks any piece of an assembly (door pier, side wall, console): finds the lane the position belongs to,
     * removes the whole assembly and drops one assembly item unless the player is in creative mode. A cell two assemblies claim goes to
     * the lane whose own console it is, otherwise to the lane on the divider's left (the scanner side); the other lane is left whole.
     */
    public static void breakAssembly(Level level, BlockPos pos, Player player) {
        BlockPos found = null;
        for (BlockEntityGateReader reader : io.github.alexpitcher.borderlink.block.ReaderIndex.near(level, pos, 8)) {
            BlockPos rp = reader.getBlockPos();
            List<BlockPos> owned = ownedCells(level, rp);
            if (owned == null || !owned.contains(pos)) continue;
            if (found != null) {
                boolean mine = rp.equals(pos), prevMine = found.equals(pos);
                if (prevMine) continue;
                if (mine) { found = rp; continue; }
                Direction f = level.getBlockState(rp).getValue(BlockGateReader.FACING);
                boolean rightColumn = pos.equals(rp.relative(f, -3)) || pos.equals(rp.relative(f, -2)) || pos.equals(rp.relative(f, -1));
                if (rightColumn) found = rp;      // the divider's left lane (its right column is this column)
                continue;
            }
            found = rp;
        }
        if (found == null) return;
        List<BlockPos> owned = ownedCells(level, found);
        for (BlockPos p : owned) if (!level.mayInteract(player, p)) return;   // protected area: break only the one block
        int width = level.getBlockState(found).getValue(BlockGateReader.WIDTH);
        java.util.Map<BlockPos, BlockState> restores = new java.util.HashMap<>();
        if (remove(level, found, restores) > 0) {
            // the block being broken is removed again by the game right after this call: put a converted piece back once it has finished
            BlockState back = restores.get(pos);
            if (back != null && level.getServer() != null) level.getServer().execute(() -> { if (level.getBlockState(pos).isAir()) level.setBlock(pos, back, 3); });
            if (!player.getAbilities().instabuild) {
                net.minecraft.world.level.block.Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(
                        width >= 2 ? io.github.alexpitcher.borderlink.Items.EGATE_ACCESSIBLE.get() : io.github.alexpitcher.borderlink.Items.EGATE_STANDARD.get()));
            }
        }
    }
}
