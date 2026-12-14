package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The two side walls of a lane: the cells in the columns just outside the lane, from the entry door line to the exit door line.
 * With glass partitions in all of them a passenger cannot walk around the doors or step out of the chamber; the partitions join
 * each other and the door housings at their ends, and the reader's front when the wall lies ahead of it; behind a reader its
 * screen faces the wall, so there the wall stops one post short ({@link BlockConnecting#connectsAt}).
 *
 * <p>Nothing here is required for a lane to work: an open side is reported (to administrators, and by {@code /borderlink gate
 * info}) and can be closed with {@link #seal}, but it never takes a lane out of service. A lane that was built without side
 * panels keeps working exactly as before.
 */
public final class LaneSides {

    /** A person cannot step or jump over this; a fence (1.5) is the reference, as for the barriers themselves. */
    static final double MIN_HEIGHT = 1.5;

    private LaneSides() {}

    /** The side-wall cells of a lane (both columns, entry row to exit row), without the reader's own cell. Pure geometry. */
    public static List<BlockPos> cells(LaneAssembler.Lane lane, BlockPos reader) {
        Direction f = lane.facing();
        boolean alongX = f.getAxis() == Direction.Axis.X;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (BlockPos d : lane.entryDoors()) {
            int l = alongX ? d.getZ() : d.getX();
            lo = Math.min(lo, l);
            hi = Math.max(hi, l);
        }
        BlockPos e = lane.entryDoors().get(0), x = lane.exitDoors().get(0);
        int a0 = alongX ? e.getX() : e.getZ(), a1 = alongX ? x.getX() : x.getZ();
        int y = e.getY();
        List<BlockPos> out = new ArrayList<>();
        for (int a = Math.min(a0, a1); a <= Math.max(a0, a1); a++) {
            for (int l : new int[]{lo - 1, hi + 1}) {
                BlockPos p = alongX ? new BlockPos(a, y, l) : new BlockPos(l, y, a);
                if (!p.equals(reader)) out.add(p);
            }
        }
        return out;
    }

    /**
     * The edge of a side cell that touches the lane. The glass stands on that edge (flush with the door housings, whose outer
     * face is the cell boundary) instead of in the middle of the cell, half a block away from them.
     */
    public static Direction towardLane(LaneAssembler.Lane lane, BlockPos cell) {
        boolean alongX = lane.facing().getAxis() == Direction.Axis.X;
        int lo = Integer.MAX_VALUE;
        for (BlockPos d : lane.entryDoors()) lo = Math.min(lo, alongX ? d.getZ() : d.getX());
        Direction positive = alongX ? Direction.SOUTH : Direction.EAST;   // the side cell below lo lies on the negative side of the lane
        return (alongX ? cell.getZ() : cell.getX()) < lo ? positive : positive.getOpposite();
    }

    /** The glass partition in its place against the lane: flush edge, and the arms it has with its neighbours. */
    private static BlockState flush(Level level, LaneAssembler.Lane lane, BlockPos p, BlockState s) {
        if (s.is(io.github.alexpitcher.borderlink.Blocks.GLASS_PARTITION.get()) && !s.getValue(BlockConnecting.UP) && !s.getValue(BlockConnecting.DOWN)) {
            s = s.setValue(BlockConnecting.OFFSET, BlockConnecting.Offset.of(towardLane(lane, p)));   // a stack stays centred (see BlockConnecting.Offset)
        }
        for (Direction d : BlockConnecting.SIDE.keySet()) {
            BlockPos np = p.relative(d);
            s = s.updateShape(d, level.getBlockState(np), level, p, np);
        }
        return s;
    }

    /** True when a person cannot walk or jump through this cell: a partition, a gate's own equipment, or other blocks that stand at least as tall as a fence. */
    public static boolean closed(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof BlockConnecting || s.getBlock() instanceof BlockGateDoor || s.getBlock() instanceof BlockGateReader || s.getBlock() instanceof BlockBoothDesk || s.getBlock() instanceof BlockBoothCounter || s.getBlock() instanceof BlockBoothWall) return true;   // a booth is the lane's side wall
        double h = 0;
        for (int i = 0; i < 2; i++) {
            VoxelShape shape = level.getBlockState(p.above(i)).getCollisionShape(level, p.above(i));
            if (shape.isEmpty()) break;
            h += shape.max(Direction.Axis.Y);
            if (shape.max(Direction.Axis.Y) < 1.0) break;
        }
        return h >= MIN_HEIGHT;
    }

    /** The side cells that are still open. */
    public static List<BlockPos> open(Level level, LaneAssembler.Lane lane, BlockPos reader) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : cells(lane, reader)) if (level.isLoaded(p) && !closed(level, p)) out.add(p);
        return out;
    }

    /**
     * Fill the open side cells that are empty air with glass partitions (connected to each other and to the equipment). Cells that
     * belong to another gate's lane, or that hold anything at all, are left alone. Returns the number of partitions placed.
     */
    public static int seal(Level level, LaneAssembler.Lane lane, BlockPos reader) {
        return seal(level, lane, reader, io.github.alexpitcher.borderlink.Blocks.GLASS_PARTITION.get());
    }

    /** {@link #seal(Level, LaneAssembler.Lane, BlockPos)} with a chosen barrier piece (glass partition, or queue post for a staffed booth). */
    public static int seal(Level level, LaneAssembler.Lane lane, BlockPos reader, Block barrier) {
        Set<BlockPos> foreign = new HashSet<>();
        for (BlockEntityGateReader other : ReaderIndex.near(level, reader, 24)) {
            if (other.getBlockPos().equals(reader) || other.lane() == null) continue;
            foreign.addAll(other.lane().allBlocks());
            foreign.add(other.getBlockPos());
        }
        var glass = barrier;
        List<BlockPos> placed = new ArrayList<>();
        for (BlockPos p : open(level, lane, reader)) {
            if (foreign.contains(p) || !level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;   // never float a panel over a gap
            level.setBlock(p, glass.defaultBlockState(), 2);
            placed.add(p);
        }
        // Resolve the connections in one pass, now that every neighbour exists (a block placed first would not yet see the next), and
        // stand each panel on the lane's edge of its cell. Partitions that were already there are resolved again too: a wall built
        // before a change to the join or placement rules keeps its saved state (it would still run into a reader's screen, or stand
        // half a block off the housings) until something next to it updates.
        List<BlockPos> resolve = new ArrayList<>(placed);
        for (BlockPos p : cells(lane, reader)) if (!placed.contains(p) && level.isLoaded(p) && level.getBlockState(p).getBlock() instanceof BlockConnecting) resolve.add(p);
        for (BlockPos p : resolve) {
            BlockState before = level.getBlockState(p);
            BlockState s = flush(level, lane, p, before);
            if (s != before || placed.contains(p)) level.setBlock(p, s, 3);
        }
        return placed.size();
    }
}
