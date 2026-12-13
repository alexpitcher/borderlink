package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.core.geometry.LaneLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Derives a lane from what is physically placed, starting at a reader pedestal. Nothing is stored, so copying,
 * schematic pasting, breaking and moving blocks are always re-evaluated; an incomplete or ambiguous lane yields
 * an {@link Assembly} with {@code lane == null} and a reason, and the controller then refuses admission.
 *
 * <p>Two layouts are recognised, both with the reader beside a door line (the reader's {@code FACING} is the lane's direction of
 * travel in both, and its scan deck faces back towards the approaching passenger):
 *
 * <pre>
 *   ENTRY_SCAN (the original; always tried first, so an installed gate keeps working unchanged)
 *   [reader] [door ...]  entry line, 1..3 cells wide, extending away from the reader
 *            [chamber cells: free, 2 high, 1..6 deep]
 *            [door ...]  exit line, same width and facing
 *
 *   CHAMBER_SCAN (the reader stands inside the checkpoint, at the exit line, facing the passenger in the chamber)
 *            [door ...]  entry line
 *            [chamber cells]
 *   [reader] [door ...]  exit line
 * </pre>
 *
 * Side barriers (glass partitions) are never required: they are checked separately ({@link #openSides}) and only reported.
 */
public final class LaneAssembler {

    public record Lane(LaneLayout layout, Direction facing, List<BlockPos> entryDoors, List<BlockPos> exitDoors,
                       List<BlockPos> chamberCells, GateFlow flow) {
        public List<BlockPos> allBlocks() {
            List<BlockPos> all = new ArrayList<>(entryDoors);
            all.addAll(exitDoors);
            all.addAll(chamberCells);
            return all;
        }
    }

    public record Assembly(Lane lane, String problem) {
        public boolean valid() { return lane != null; }
    }

    private LaneAssembler() {}

    /**
     * Every gate door that plausibly belongs to this reader's lane, found without requiring the lane to be valid.
     * Used only for fail-safe actions (open everything) when the geometry is broken, so it errs on the side of
     * finding too many doors rather than too few: any door of the right facing in the door line's columns, up to
     * the maximum lane length.
     */
    public static List<BlockPos> findDoors(Level level, BlockPos reader, Direction facing, boolean doorsOnLeft, int width) {
        Direction lat = lateral(facing, doorsOnLeft);
        List<BlockPos> out = new ArrayList<>();
        for (int k = 1; k <= Math.max(width, 1); k++) {
            BlockPos column = reader.relative(lat, k);
            for (int i = -(LaneLayout.MAX_CHAMBER + 1); i <= LaneLayout.MAX_CHAMBER + 1; i++) {   // both directions: the reader may stand at either door line
                BlockPos p = column.relative(facing, i);
                if (level.isLoaded(p) && isDoor(level, p, facing)) out.add(p);
            }
        }
        return out;
    }

    private static Assembly fail(String why) { return new Assembly(null, why); }

    private static boolean isDoor(Level level, BlockPos p, Direction facing) {
        BlockState s = level.getBlockState(p);
        return s.getBlock() instanceof BlockGateDoor && s.getValue(BlockGateDoor.FACING) == facing;
    }

    /**
     * A wide gate door is half of a connected pair: it is only valid in a width-2 line where both cells are the matching halves of
     * one pair, in the order the physical housings require (outer housings at the two ends). Anything else would leave a lone
     * half-housing in the lane, so the lane is refused (out of service) instead of guessed at.
     */
    static String widePairProblem(Level level, List<BlockPos> line, int width) {
        int wide = 0;
        for (BlockPos p : line) if (level.getBlockState(p).getBlock() instanceof BlockGateDoorWide) wide++;
        if (wide == 0) return null;
        if (width != 2 || wide != 2) return "a wide gate door is half of a pair: it needs a width-2 reader and both halves on the line";
        BlockState a = level.getBlockState(line.get(0)), b = level.getBlockState(line.get(1));
        boolean paired = BlockGateDoorWide.pairs(a, b)
                && line.get(0).relative(BlockGateDoorWide.towardsPartner(a)).equals(line.get(1))
                && line.get(1).relative(BlockGateDoorWide.towardsPartner(b)).equals(line.get(0));
        return paired ? null : "the two wide gate door halves do not form a matching pair";
    }

    /** The lateral direction (from reader towards its lane) for the reader's side setting. */
    public static Direction lateral(Direction facing, boolean doorsOnLeft) {
        return doorsOnLeft ? facing.getCounterClockWise() : facing.getClockWise();
    }

    /** One attempt at a layout: its result, and how far into a chamber it got (to report the most useful problem when neither fits). */
    private record Attempt(Assembly assembly, int progress) {}

    /** Both readings of a reader's surroundings, so the caller can tell an unambiguous lane from one that could be two different lanes. */
    public record Readings(Assembly entryScan, Assembly chamberScan, Assembly bestFailure) {}

    /**
     * Every complete lane this reader could be the controller of: the original entry-scan reading and the chamber-scan reading, each
     * evaluated independently. {@code bestFailure} is the more useful problem to show when neither is complete.
     */
    public static Readings readings(Level level, BlockPos reader, Direction facing, boolean doorsOnLeft, int width) {
        Attempt entryScan = assembleFrom(level, reader, facing, doorsOnLeft, width, false);
        Attempt chamberScan = assembleFrom(level, reader, facing, doorsOnLeft, width, true);
        Assembly best = chamberScan.progress() > entryScan.progress() ? chamberScan.assembly() : entryScan.assembly();
        return new Readings(entryScan.assembly(), chamberScan.assembly(), best);
    }

    /**
     * The geometry alone, with no knowledge of any other lane: the entry-scan reading when it is complete (an installed gate is never
     * re-interpreted), else the chamber-scan one. A controller uses {@link #readings} and {@link
     * io.github.alexpitcher.borderlink.core.gate.LaneResolution} so lanes built one behind another are not confused.
     */
    public static Assembly assemble(Level level, BlockPos reader, Direction facing, boolean doorsOnLeft, int width) {
        Readings r = readings(level, reader, facing, doorsOnLeft, width);
        if (r.entryScan().valid()) return r.entryScan();
        if (r.chamberScan().valid()) return r.chamberScan();
        return r.bestFailure();
    }

    /**
     * @param readerAtExit false: the reader is beside the entry line and the chamber lies ahead of it; true: it is beside the exit
     *                     line and the chamber lies behind it (against the direction of travel)
     */
    private static Attempt assembleFrom(Level level, BlockPos reader, Direction facing, boolean doorsOnLeft, int width, boolean readerAtExit) {
        Direction lat = lateral(facing, doorsOnLeft);
        Direction walk = readerAtExit ? facing.getOpposite() : facing;   // from the door line beside the reader towards the other one
        List<BlockPos> near = new ArrayList<>();   // the door line beside the reader
        // The configured width, not "as many doors as touch", decides the line: two adjacent standard lanes look
        // exactly like one wide lane otherwise, and a reader must never adopt its neighbour's doors.
        for (int k = 1; k <= width; k++) {
            BlockPos p = reader.relative(lat, k);
            if (!level.isLoaded(p)) return failed("chunk not loaded", 0);
            if (!isDoor(level, p, facing)) {
                return failed(k == 1 ? "no gate door beside the reader facing the lane direction"
                        : (readerAtExit ? "exit" : "entry") + " door line is narrower than the configured width " + width, 0);
            }
            near.add(p);
        }
        int y = reader.getY();
        for (BlockPos p : near) if (p.getY() != y) return failed("door not level with the reader", 0);

        List<BlockPos> chamber = new ArrayList<>();
        List<BlockPos> far = null;
        int depth = 0;
        for (int i = 1; i <= LaneLayout.MAX_CHAMBER + 1 && far == null; i++) {
            int doors = 0;
            List<BlockPos> row = new ArrayList<>();
            for (BlockPos e : near) {
                BlockPos p = e.relative(walk, i);
                if (!level.isLoaded(p)) return failed("chunk not loaded", i);
                row.add(p);
                if (isDoor(level, p, facing)) doors++;
            }
            if (doors == width) {
                if (i < 2) return failed("chamber needs at least one cell between the doors", i);
                far = row;
                depth = i - 1;
                break;
            }
            if (doors != 0) return failed((readerAtExit ? "entry" : "exit") + " door line is incomplete or narrower than the " + (readerAtExit ? "exit" : "entry") + " line", i);
            for (BlockPos p : row) {
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                        || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
                    BlockState low = level.getBlockState(p), high = level.getBlockState(p.above());
                    return failed("chamber cell " + p.toShortString() + " is obstructed by "
                            + (low.getCollisionShape(level, p).isEmpty() ? high.getBlock() + " above" : low.getBlock().toString()), i);
                }
                chamber.add(p);
            }
        }
        if (far == null) return failed((readerAtExit ? "no entry door within " : "no exit door within ") + LaneLayout.MAX_CHAMBER + " cells", chamber.isEmpty() ? 0 : chamber.size());
        List<BlockPos> entry = readerAtExit ? far : near;
        List<BlockPos> exit = readerAtExit ? near : far;
        if (readerAtExit) java.util.Collections.reverse(chamber);   // chamber cells are listed from the entry side
        String pairing = widePairProblem(level, entry, width);
        if (pairing == null) pairing = widePairProblem(level, exit, width);
        if (pairing != null) return failed(pairing, 1000);

        // Entry cell for the layout = lowest lateral coordinate (+Z for X travel, +X for Z travel).
        BlockPos low = entry.get(0);
        for (BlockPos p : entry) {
            int a = facing.getAxis() == Direction.Axis.X ? p.getZ() : p.getX();
            int b = facing.getAxis() == Direction.Axis.X ? low.getZ() : low.getX();
            if (a < b) low = p;
        }
        LaneLayout layout = new LaneLayout(facing.getStepX(), facing.getStepZ(), low.getX(), low.getY(), low.getZ(), depth, width);
        GateFlow flow = readerAtExit ? GateFlow.CHAMBER_SCAN : GateFlow.ENTRY_SCAN;
        return new Attempt(new Assembly(new Lane(layout, facing, List.copyOf(entry), List.copyOf(exit), List.copyOf(chamber), flow), null), depth + 1);
    }

    private static Attempt failed(String why, int progress) { return new Attempt(fail(why), progress); }
}
