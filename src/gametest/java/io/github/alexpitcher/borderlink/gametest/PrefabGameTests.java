package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Layout;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The checkpoint builder: every variant, layout, facing and side produces a lane the controller accepts, owned door by door by its
 * own reader and walled in on both sides; a blocked or unsupported footprint writes nothing; neighbouring prefabs stay independent.
 * These run the real server placement code on a real level; the item, the preview and the screen are client features and are not
 * exercised here.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class PrefabGameTests {

    private static final int T = 300;
    private static final int Y = LaneRig.Y;

    private static CheckpointPrefab.Built build(GameTestHelper h, BlockPos relAnchor, Direction facing, Spec spec) {
        return CheckpointPrefab.place(h.getLevel(), h.absolutePos(relAnchor), facing, spec, null);
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void everyVariantBuildsAValidOwnedWalledLane(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        int built = 0;
        for (Variant v : Variant.values()) for (Layout l : Layout.values()) for (Direction f : Direction.Plane.HORIZONTAL) for (boolean mirror : new boolean[]{false, true}) {
            Spec spec = new Spec(v, l, 3, mirror);
            String what = spec.describe() + " facing " + f;
            LaneRig.clearTestVolume(h);
            var b = build(h, new BlockPos(5, Y, 5), f, spec);
            if (!b.placed()) h.fail(what + ": refused " + b.survey().issues());
            if (!b.laneValid()) h.fail(what + ": the lane is not valid: " + b.laneProblem());
            var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
            if (reader.lane() == null) h.fail(what + ": the controller has no lane: " + reader.problem());
            GateFlow want = l == Layout.CHAMBER ? GateFlow.CHAMBER_SCAN : GateFlow.ENTRY_SCAN;
            if (reader.lane().flow() != want) h.fail(what + ": flow " + reader.lane().flow() + ", wanted " + want);
            if (reader.equipmentId() == null) h.fail(what + ": the reader has no identity");
            int w = v.width();
            if (reader.lane().entryDoors().size() != w || reader.lane().exitDoors().size() != w) h.fail(what + ": door lines are not " + w + " wide");
            for (BlockPos d : reader.lane().entryDoors()) owned(h, d, reader, what);
            for (BlockPos d : reader.lane().exitDoors()) owned(h, d, reader, what);
            var open = LaneSides.open(h.getLevel(), reader.lane(), reader.getBlockPos());
            if (!open.isEmpty()) h.fail(what + ": the side walls are open at " + open);
            boolean display = false;
            for (var c : b.survey().cells()) if (h.getLevel().getBlockState(c.pos()).getBlock() instanceof BlockCheckpointDisplay) display = true;
            if (!display) h.fail(what + ": no overhead indicator");
            built++;
        }
        if (built != 32) h.fail("expected 32 builds, made " + built);
        h.succeed();
    }

    private static void owned(GameTestHelper h, BlockPos door, BlockEntityGateReader reader, String what) {
        if (!(h.getLevel().getBlockEntity(door) instanceof BlockEntityGateDoor d)) { h.fail(what + ": no door at " + door); return; }
        if (!reader.equipmentId().equals(d.owner())) h.fail(what + ": door " + door.toShortString() + " is owned by " + d.owner() + ", not by its own reader");
    }

    private static Map<BlockPos, BlockState> snapshot(GameTestHelper h) {
        Map<BlockPos, BlockState> m = new HashMap<>();
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 10; z++) for (int y = Y - 1; y <= Y + 5; y++) {
            BlockPos p = new BlockPos(x, y, z);
            m.put(p, h.getBlockState(p));
        }
        return m;
    }

    private static void expectSame(GameTestHelper h, Map<BlockPos, BlockState> before, String what) {
        for (var e : before.entrySet()) if (!h.getBlockState(e.getKey()).equals(e.getValue())) h.fail(what + ": " + e.getKey().toShortString() + " changed from " + e.getValue() + " to " + h.getBlockState(e.getKey()));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aBlockedFootprintWritesNothing(GameTestHelper h) {
        new TerminalRig(h);
        // a stone block where a door would stand (anchor (5,5), facing SOUTH, doors left: reader x=4, door x=5)
        h.setBlock(new BlockPos(5, Y, 5), net.minecraft.world.level.block.Blocks.STONE);
        var before = snapshot(h);
        var b = build(h, new BlockPos(5, Y, 5), Direction.SOUTH, Spec.DEFAULT);
        if (b.placed()) h.fail("a prefab was built over a stone block");
        if (b.survey().issues().stream().noneMatch(i -> i.problem() == CheckpointPrefab.Problem.OCCUPIED)) h.fail("no 'occupied' issue: " + b.survey().issues());
        expectSame(h, before, "refused build");
        // a block inside the chamber is an obstruction, not a cell to overwrite
        h.setBlock(new BlockPos(5, Y, 5), net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(new BlockPos(5, Y + 1, 7), net.minecraft.world.level.block.Blocks.STONE);
        before = snapshot(h);
        b = build(h, new BlockPos(5, Y, 5), Direction.SOUTH, Spec.DEFAULT);
        if (b.placed()) h.fail("a prefab was built under a ceiling block in the chamber");
        if (b.survey().issues().stream().noneMatch(i -> i.problem() == CheckpointPrefab.Problem.OBSTRUCTED)) h.fail("no 'obstructed' issue: " + b.survey().issues());
        expectSame(h, before, "obstructed chamber");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aFloatingFootprintIsRefused(GameTestHelper h) {
        new TerminalRig(h);
        BlockPos floor = new BlockPos(5, Y - 1, 7);
        BlockState saved = h.getBlockState(floor);
        h.setBlock(floor, net.minecraft.world.level.block.Blocks.AIR);
        var before = snapshot(h);
        var b = build(h, new BlockPos(5, Y, 5), Direction.SOUTH, Spec.DEFAULT);
        if (b.placed()) h.fail("a prefab was built over a hole in the floor");
        if (b.survey().issues().stream().noneMatch(i -> i.problem() == CheckpointPrefab.Problem.NO_FLOOR)) h.fail("no 'no floor' issue: " + b.survey().issues());
        expectSame(h, before, "unsupported footprint");
        h.setBlock(floor, saved.getBlock());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aSecondPrefabCannotOverlapTheFirst(GameTestHelper h) {
        new TerminalRig(h);
        var first = build(h, new BlockPos(5, Y, 1), Direction.SOUTH, Spec.DEFAULT);
        if (!first.placed()) h.fail("the first prefab was refused: " + first.survey().issues());
        var before = snapshot(h);
        // overlapping its chamber from the side, and in its own doors' line
        var overlap = build(h, new BlockPos(5, Y, 3), Direction.EAST, Spec.DEFAULT);
        if (overlap.placed()) h.fail("a second prefab was built through the first lane");
        expectSame(h, before, "overlapping build");
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(first.reader());
        if (reader.lane() == null) h.fail("the first lane was damaged: " + reader.problem());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void neighbouringPrefabsStayIndependent(GameTestHelper h) {
        new TerminalRig(h);
        // A: reader x=4, door x=5, wall x=6.   B (mirrored): reader x=10, door x=9, wall x=8 ... one free column between would be x=7
        var a = build(h, new BlockPos(5, Y, 3), Direction.SOUTH, new Spec(Variant.STANDARD, Layout.CHAMBER, 2, false));
        var b = build(h, new BlockPos(9, Y, 3), Direction.SOUTH, new Spec(Variant.STANDARD, Layout.CHAMBER, 2, true));
        if (!a.placed() || !b.placed()) h.fail("one of the neighbours was refused: " + a.survey().issues() + " / " + b.survey().issues());
        var ra = (BlockEntityGateReader) h.getLevel().getBlockEntity(a.reader());
        var rb = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        if (ra.lane() == null || rb.lane() == null) h.fail("a neighbour has no lane: " + ra.problem() + " / " + rb.problem());
        Set<UUID> owners = new HashSet<>();
        for (BlockPos d : ra.lane().allBlocks()) if (h.getLevel().getBlockEntity(d) instanceof BlockEntityGateDoor door) owners.add(door.owner());
        if (owners.size() != 1 || !owners.contains(ra.equipmentId())) h.fail("lane A's doors are not all A's own: " + owners);
        owners.clear();
        for (BlockPos d : rb.lane().allBlocks()) if (h.getLevel().getBlockEntity(d) instanceof BlockEntityGateDoor door) owners.add(door.owner());
        if (owners.size() != 1 || !owners.contains(rb.equipmentId())) h.fail("lane B's doors are not all B's own: " + owners);
        if (ra.equipmentId().equals(rb.equipmentId())) h.fail("two readers share one identity");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPlacedPrefabCanBeRotatedAndMirroredLikeAnyStructure(GameTestHelper h) {
        new TerminalRig(h);
        var b = build(h, new BlockPos(5, Y, 3), Direction.SOUTH, new Spec(Variant.ACCESSIBLE, Layout.CHAMBER, 2, false));
        if (!b.placed()) h.fail("refused: " + b.survey().issues());
        // the reader's state is what a structure rotation or mirror rewrites; the prefab uses only the block states a hand-built lane uses
        BlockState rs = h.getLevel().getBlockState(b.reader());
        if (!(rs.getBlock() instanceof BlockGateReader) || rs.getValue(BlockGateReader.WIDTH) != 2 || rs.getValue(BlockGateReader.FACING) != Direction.SOUTH) h.fail("unexpected reader state " + rs);
        for (var c : b.survey().cells()) {
            BlockState s = h.getLevel().getBlockState(c.pos());
            if (s.getBlock() instanceof BlockGateDoor && s.getValue(BlockGateDoor.FACING) != Direction.SOUTH) h.fail("door facing " + s);
        }
        h.succeed();
    }
}
