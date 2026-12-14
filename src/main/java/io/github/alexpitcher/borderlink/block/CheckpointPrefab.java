package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Piece;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Surveys and places a complete lane from a {@link CheckpointPlan}: doors, reader, side partitions and overhead indicator, all
 * configured to work together. {@link #survey} is read-only and is what the client previews; {@link #place} only ever writes into
 * cells {@code survey} accepted, so a prefab can never overwrite a block, another lane's equipment or anything a person built. The
 * result is ordinary blocks: nothing is stored, and the reader's controller derives the lane from them like from a hand-built one.
 */
public final class CheckpointPrefab {

    private CheckpointPrefab() {}

    /** Why a cell cannot be built on. {@code code} is the suffix of the lang key {@code borderlink.builder.problem.<code>}. */
    public enum Problem {
        NOT_LOADED("not_loaded"), OUT_OF_WORLD("out_of_world"), OCCUPIED("occupied"), OBSTRUCTED("obstructed"), NO_FLOOR("no_floor"),
        OTHER_LANE("other_lane"), PROTECTED("protected");

        public final String code;
        Problem(String code) { this.code = code; }
    }

    public record Issue(Problem problem, BlockPos pos, String detail) {}

    /** One planned cell. {@code optional}: the piece is a nicety (indicator, a partition panel) whose absence does not stop the build. */
    public record Cell(Piece piece, BlockPos pos, boolean ok, boolean optional) {}

    public record Survey(List<Cell> cells, List<Issue> issues, BlockPos anchor, Direction facing, Spec spec) {
        public boolean ok() { return issues.isEmpty(); }
    }

    /** Where a build aimed at {@code hit} starts: the free cell on the clicked face (the clicked cell itself when it can be built over). */
    public static BlockPos anchorOf(Level level, BlockHitResult hit) {
        BlockPos clicked = hit.getBlockPos();
        return canBuildOver(level, clicked) ? clicked : clicked.relative(hit.getDirection());
    }

    public static BlockPos pos(BlockPos anchor, Direction facing, Spec spec, Piece p) {
        int[] d = CheckpointPlan.toWorld(spec, facing.getStepX(), facing.getStepZ(), p);
        return anchor.offset(d[0], d[1], d[2]);
    }

    static boolean canBuildOver(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || (s.canBeReplaced() && s.getFluidState().isEmpty());
    }

    private static boolean supported(Level level, BlockPos p) {
        BlockPos below = p.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    public static Survey survey(Level level, BlockPos anchor, Direction facing, Spec spec, @Nullable Player player) {
        List<Cell> cells = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        Set<BlockPos> foreign = new HashSet<>();
        for (BlockEntityGateReader other : ReaderIndex.near(level, anchor, 24)) {
            if (other.lane() != null) foreign.addAll(other.lane().allBlocks());
            foreign.add(other.getBlockPos());
        }
        Set<BlockPos> reported = new HashSet<>();
        for (Piece piece : CheckpointPlan.pieces(spec)) {
            BlockPos p = pos(anchor, facing, spec, piece);
            boolean optional = piece.kind() == Kind.PARTITION || piece.kind() == Kind.DISPLAY || piece.kind() == Kind.WALL || piece.kind() == Kind.WALL_TOP || piece.kind() == Kind.CANOPY || piece.kind() == Kind.STOP_LINE || piece.kind() == Kind.FASCIA || piece.kind() == Kind.WAIT_MARK || piece.kind() == Kind.GATE_ARROW || piece.kind() == Kind.GATE_POST;
            Problem problem = optional ? optionalProblem(level, p, piece) : cellProblem(level, p, foreign, player, false);
            if (problem == null && piece.kind() == Kind.POST && !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) problem = Problem.OBSTRUCTED;
            if (problem != null && !optional && reported.add(p)) issues.add(new Issue(problem, p, level.getBlockState(p).getBlock().getName().getString()));
            cells.add(new Cell(piece, p, problem == null, optional));
        }
        for (Piece piece : CheckpointPlan.chamber(spec)) {
            BlockPos p = pos(anchor, facing, spec, piece);
            Problem problem = cellProblem(level, p, foreign, player, true);
            if (problem != null && reported.add(p)) issues.add(new Issue(problem, p, level.getBlockState(p).getBlock().getName().getString()));
        }
        return new Survey(cells, issues, anchor, facing, spec);
    }

    private static Problem cellProblem(Level level, BlockPos p, Set<BlockPos> foreign, @Nullable Player player, boolean chamber) {
        if (!level.isLoaded(p)) return Problem.NOT_LOADED;
        if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)) return Problem.OUT_OF_WORLD;
        if (foreign.contains(p)) return Problem.OTHER_LANE;
        if (player != null && !level.mayInteract(player, p)) return Problem.PROTECTED;
        if (chamber) {
            for (BlockPos c : new BlockPos[]{p, p.above()}) {
                if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty()) return Problem.OBSTRUCTED;
            }
        } else if (!canBuildOver(level, p)) return Problem.OCCUPIED;
        if (!supported(level, p)) return Problem.NO_FLOOR;
        return null;
    }

    /** A partition or the indicator that cannot be placed is skipped, never forced: an existing wall or a cell with no floor is left as it is. */
    private static Problem optionalProblem(Level level, BlockPos p, Piece piece) {
        if (!level.isLoaded(p) || level.isOutsideBuildHeight(p)) return Problem.NOT_LOADED;
        if (!canBuildOver(level, p)) return Problem.OCCUPIED;
        if (piece.kind() == Kind.WALL && !supported(level, p)) return Problem.NO_FLOOR;
        if (piece.kind() == Kind.PARTITION && (!supported(level, p) || !canBuildOver(level, p.above()))) return Problem.NO_FLOOR;
        return null;
    }

    /** What a build produced. {@code reader} is null only when the survey refused it. */
    public record Built(Survey survey, BlockPos reader, int partitions, boolean display, boolean laneValid, String laneProblem) {
        public boolean placed() { return reader != null; }
    }

    /**
     * The walls, glass and roof of a staffed booth. Every panel is flush against one edge of its cell, so the booth is a clean room
     * whose walls meet: the lane-side wall against the edge that touches the lane (like the glass partitions it continues), the back wall
     * and the far wall against their inner edges. Pieces whose cells the survey skipped (something already stands there) are left out,
     * never forced.
     */
    private static void placeCubicle(ServerLevel level, Survey survey, Direction facing, Spec spec) {
        Direction toLane = spec.doorsLeft() ? facing.getCounterClockWise() : facing.getClockWise();
        Direction front = facing.getOpposite();   // the side the passengers come from
        for (Cell cell : survey.cells()) {
            Kind k = cell.piece().kind();
            if (!cell.ok()) continue;
            if (k == Kind.STOP_LINE || k == Kind.WAIT_MARK || k == Kind.GATE_ARROW) {
                String mark = k == Kind.STOP_LINE ? "stop_line" : k == Kind.WAIT_MARK ? "wait_corners" : "arrow";
                level.setBlock(cell.pos(), Blocks.FLOOR.get(mark).get().defaultBlockState().setValue(BlockFloorMarking.FACING, facing), Block.UPDATE_ALL);
            } else if (k == Kind.GATE_POST) {
                level.setBlock(cell.pos(), BlockBoothWall.withPost(Blocks.BOOTH_WALL_GLASS.get().defaultBlockState().setValue(BlockBoothWall.FACING, toLane.getOpposite())
                        .setValue(BlockBoothWall.PANEL, false), front), Block.UPDATE_ALL);
            } else if (k == Kind.FASCIA) {
                level.setBlock(cell.pos(), Blocks.BOOTH_FASCIA.get().defaultBlockState().setValue(BlockBoothFascia.FACING, front), Block.UPDATE_ALL);
            } else if (k == Kind.CANOPY) {
                level.setBlock(cell.pos(), Blocks.BOOTH_CANOPY.get().defaultBlockState(), Block.UPDATE_ALL);
            } else if (k == Kind.WALL || k == Kind.WALL_TOP) {
                Piece p = cell.piece();
                Direction flush = p.a() == CheckpointPlan.BOOTH_BACK ? front : toLane;   // the back on its inner edge; the lane side on the lane's edge; the far side on its inner edge
                var block = k == Kind.WALL ? Blocks.BOOTH_WALL.get() : Blocks.BOOTH_WALL_GLASS.get();
                BlockState st = block.defaultBlockState().setValue(BlockBoothWall.FACING, flush);
                for (Direction end : cornerEnds(p, facing, toLane)) st = BlockBoothWall.withPost(st, end);
                level.setBlock(cell.pos(), st, Block.UPDATE_ALL);
            }
        }
    }

    /** The ends of a wall piece that lie on one of the booth's corners, where it carries a corner support. */
    private static List<Direction> cornerEnds(Piece p, Direction facing, Direction toLane) {
        int back = CheckpointPlan.BOOTH_BACK, far = CheckpointPlan.BOOTH_FAR;
        List<Direction> ends = new ArrayList<>();
        if (p.a() == back) {
            if (p.k() == 0) ends.add(toLane);
            if (p.k() == far + 1) ends.add(toLane.getOpposite());
        } else if (p.k() == 0 || p.k() == far) {
            if (p.a() == 0) ends.add(facing.getOpposite());
            if (p.a() == back - 1) ends.add(facing);
        }
        return ends;
    }

    /** The far side of a staffed booth's gate: the e-gate side wall, an entry piece, middle pieces and an exit piece, only into cells the survey accepted. */
    private static void placeEGateSide(ServerLevel level, Survey survey, Direction facing, Spec spec) {
        int far = spec.width() + 1, last = spec.depth() + 1;
        for (Cell cell : survey.cells()) {
            Piece p = cell.piece();
            if (p.kind() != Kind.PARTITION || p.k() != far || !cell.ok()) continue;
            BlockEGateWall.Part part = p.a() == 0 ? BlockEGateWall.Part.ENTRY : p.a() == last ? BlockEGateWall.Part.EXIT : BlockEGateWall.Part.MID;
            level.setBlock(cell.pos(), Blocks.EGATE_WALL.get().defaultBlockState().setValue(BlockEGateWall.FACING, facing)
                    .setValue(BlockEGateWall.LEFT, spec.doorsLeft()).setValue(BlockEGateWall.PART, part), Block.UPDATE_ALL);
        }
    }

    /** Place the prefab. Refuses (and writes nothing) unless the survey is clean; the caller has already checked authority. */
    public static Built place(ServerLevel level, BlockPos anchor, Direction facing, Spec spec, @Nullable ServerPlayer placer) {
        Survey survey = survey(level, anchor, facing, spec, placer);
        if (!survey.ok()) return new Built(survey, null, 0, false, false, "");
        int w = spec.width();
        BlockPos reader = null;
        BlockPos deskAt = null;
        List<BlockPos> counters = new ArrayList<>();
        for (Cell cell : survey.cells()) {
            Kind k = cell.piece().kind();
            if (k == Kind.DESK) deskAt = cell.pos();
            else if (k == Kind.COUNTER) counters.add(cell.pos());
            else if (k == Kind.DOOR) level.setBlock(cell.pos(), (spec.hasDesk() ? Blocks.GATE_DOOR_BOOTH : Blocks.GATE_DOOR).get().defaultBlockState().setValue(BlockGateDoor.FACING, facing), Block.UPDATE_ALL);
            else if (k == Kind.DOOR_WIDE_LEFT || k == Kind.DOOR_WIDE_RIGHT) {
                level.setBlock(cell.pos(), Blocks.GATE_DOOR_WIDE.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing)
                        .setValue(BlockGateDoorWide.PART, k == Kind.DOOR_WIDE_LEFT ? DoorPart.LEFT : DoorPart.RIGHT), Block.UPDATE_ALL);
            } else if (k == Kind.READER) {
                level.setBlock(cell.pos(), Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, facing)
                        .setValue(BlockGateReader.DOORS_LEFT, spec.doorsLeft()).setValue(BlockGateReader.WIDTH, w).setValue(BlockGateReader.STAFFED, spec.hasDesk()), Block.UPDATE_ALL);
                reader = cell.pos();
            }
        }
        if (deskAt != null) placeCubicle(level, survey, facing, spec);
        for (BlockPos c : counters) {
            level.setBlock(c, Blocks.BOOTH_COUNTER.get().defaultBlockState().setValue(BlockBoothCounter.FACING, BlockBoothDesk.passengerSide(level.getBlockState(reader))), Block.UPDATE_ALL);
        }
        if (deskAt != null) {
            // The desk faces the approach; its block entity brings the officer to the post behind it.
            level.setBlock(deskAt, Blocks.BOOTH_DESK.get().defaultBlockState().setValue(BlockBoothDesk.FACING, BlockBoothDesk.passengerSide(level.getBlockState(reader))), Block.UPDATE_ALL);
        }
        boolean display = false;
        for (Cell cell : survey.cells()) {
            if (cell.piece().kind() != Kind.DISPLAY || !cell.ok()) continue;
            BlockState d = Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState().setValue(BlockCheckpointDisplay.FACING, facing);
            if (BlockCheckpointDisplay.overlaps(level, cell.pos(), facing, d.getValue(BlockCheckpointDisplay.SPAN))) continue;   // a neighbour's sign hangs here
            level.setBlock(cell.pos(), d, Block.UPDATE_ALL);
            display = true;
        }
        if (placer != null && level.getBlockEntity(reader) instanceof BlockEntityGateReader be) be.setPlacer(placer.getUUID());
        LaneAssembler.Assembly asm = LaneAssembler.assemble(level, reader, facing, spec.doorsLeft(), w);
        // A staffed booth's gate is the integrated e-gate's: its doors, and its own side wall (plinth, status line, glass) on the far side, the booth
        // itself being the near side. Every other lane keeps glass partitions with steel posts.
        if (spec.hasDesk()) placeEGateSide(level, survey, facing, spec);
        int partitions = asm.valid() ? LaneSides.seal(level, asm.lane(), reader, Blocks.GLASS_PARTITION.get()) : 0;
        if (level.getBlockEntity(reader) instanceof BlockEntityGateReader be) be.settleNow();
        return new Built(survey, reader, partitions, display, asm.valid(), asm.problem() == null ? "" : asm.problem());
    }
}
