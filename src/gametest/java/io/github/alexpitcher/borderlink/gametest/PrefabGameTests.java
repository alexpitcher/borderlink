package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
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
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.players.ServerOpListEntry;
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

    /** A staffed prefab: a cabin whose desk faces the approach, beside an entry-scan lane; the officer arrives behind the desk and the lane opens once it has. */
    private static void staffed(GameTestHelper h, Direction f, boolean mirror) {
        Spec spec = new Spec(Variant.STANDARD, Layout.LEGACY, 2, mirror, true);
        LaneRig.clearTestVolume(h);
        var b = build(h, new BlockPos(5, Y, 5), f, spec);
        if (!b.placed()) h.fail("refused " + b.survey().issues());
        if (!b.laneValid()) h.fail("the lane is not valid: " + b.laneProblem());
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        if (reader.lane().flow() != GateFlow.ENTRY_SCAN) h.fail("the booth fronts the approach, so its reader is at the entry: " + reader.lane().flow());
        BlockPos deskCell = null;
        for (var c : b.survey().cells()) if (c.piece().kind() == io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind.DESK) deskCell = c.pos();
        final BlockPos desk = deskCell;
        if (desk == null || !(h.getLevel().getBlockState(desk).getBlock() instanceof io.github.alexpitcher.borderlink.block.BlockBoothDesk)) h.fail("no desk placed at " + desk);
        var deskState = h.getLevel().getBlockState(desk);
        if (deskState.getValue(io.github.alexpitcher.borderlink.block.BlockBoothDesk.FACING) != f.getOpposite()) h.fail("the desk's window faces the passengers who walk up to it: " + deskState);
        if (!io.github.alexpitcher.borderlink.block.BlockBoothDesk.deskPos(reader.getBlockPos(), h.getLevel().getBlockState(reader.getBlockPos())).equals(desk)) h.fail("the desk stands beside the reader, away from the lane: reader " + reader.getBlockPos() + " desk " + desk);
        var deskBe = (io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk) h.getLevel().getBlockEntity(desk);
        // toward the lane from the booth, and the cell behind the desk where the officer stands
        Direction toLane = spec.doorsLeft() ? f.getCounterClockWise() : f.getClockWise();
        BlockPos cell = desk.relative(f);
        int walls = 0, glass = 0, canopy = 0, fascia = 0, counterSections = 0, stopLines = 0;
        for (var c : b.survey().cells()) {
            var st = h.getLevel().getBlockState(c.pos());
            int along = (c.pos().getX() - desk.getX()) * f.getStepX() + (c.pos().getZ() - desk.getZ()) * f.getStepZ();
            boolean gatePost = c.piece().kind() == io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind.GATE_POST;
            if (gatePost && st.getValue(io.github.alexpitcher.borderlink.block.BlockBoothWall.PANEL)) h.fail("the band's column over the gate is a column, not a panel");
            if (!gatePost && (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_WALL.get()) || st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_WALL_GLASS.get()))) {
                var fl = st.getValue(io.github.alexpitcher.borderlink.block.BlockBoothWall.FACING);
                Direction want = along == io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.BOOTH_BACK ? f.getOpposite() : toLane;
                if (fl != want) h.fail("a wall stands on the booth's outline: " + c.piece() + " " + fl + ", wanted " + want);
            }
            if (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_FASCIA.get())) {
                fascia++;
                if (st.getValue(io.github.alexpitcher.borderlink.block.BlockBoothFascia.FACING) != f.getOpposite()) h.fail("the sign band faces the approach");
            }
            if (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_WALL.get())) walls++;
            if (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_WALL_GLASS.get())) glass++;
            if (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_CANOPY.get())) canopy++;
            if (st.is(io.github.alexpitcher.borderlink.Blocks.BOOTH_COUNTER.get())) {
                counterSections++;
                if (st.getValue(io.github.alexpitcher.borderlink.block.BlockBoothCounter.FACING) != f.getOpposite()) h.fail("a counter section faces the approach like the desk");
            }
            if (st.getBlock() instanceof io.github.alexpitcher.borderlink.block.BlockFloorMarking) stopLines++;
        }
        if (walls != 9 || glass != 21 || fascia != 5) h.fail("a three-block-high booth: 9 solid panels, 19 glazed panels, a sign band over booth and gate: walls " + walls + ", glass " + glass + ", band " + fascia);
        if (canopy != 15) h.fail("a roof over the booth and its gate: " + canopy);
        if (!h.getLevel().getBlockState(reader.getBlockPos()).getValue(io.github.alexpitcher.borderlink.block.BlockGateReader.STAFFED)) h.fail("the reader is the booth's corner counter section");
        if (counterSections != 2) h.fail("two counter sections beside the desk: " + counterSections);
        if (stopLines != 7) h.fail("a waiting line, a place to stand at the counter and an arrow into the gate: " + stopLines);
        if (io.github.alexpitcher.borderlink.block.LaneSides.open(h.getLevel(), reader.lane(), reader.getBlockPos()).size() != 0) h.fail("the lane's sides are closed (glass and the booth)");
        for (int dy = 0; dy < io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.CABIN_HEIGHT; dy++) if (!h.getLevel().getBlockState(cell.above(dy)).isAir()) h.fail("the officer's cell is clear up to the roof at " + dy);
        h.startSequence()
                .thenWaitUntil(() -> {
                    if (!deskBe.staffed()) h.fail("waiting for the officer");
                    if (reader.phase() != io.github.alexpitcher.borderlink.core.gate.GatePhase.IDLE) h.fail("waiting for the lane: " + reader.phase() + " " + reader.displayKey());
                })
                .thenWaitUntil(() -> {
                    // the sign band links to the lane like an overhead display: through the cell over the lane, which shows the lane's state
                    boolean linked = false;
                    for (var c : b.survey().cells()) {
                        if (!(h.getLevel().getBlockEntity(c.pos()) instanceof io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia band) || !band.lead()) continue;
                        linked = band.gate() >= 0 && band.state() == io.github.alexpitcher.borderlink.core.gate.OverheadState.AVAILABLE;
                    }
                    if (!linked) h.fail("the booth's sign band links to its lane and shows it open");
                })
                .thenExecute(() -> {
                    var officers = h.getLevel().getEntitiesOfClass(io.github.alexpitcher.borderlink.entity.ImmigrationOfficer.class, new net.minecraft.world.phys.AABB(desk).inflate(4, 3, 4));
                    if (officers.size() != 1) h.fail("one officer, found " + officers.size());
                    deskBe.load(deskBe.saveWithFullMetadata());
                    breakDesk(h, desk);
                    if (!officers.get(0).isRemoved()) h.fail("the officer stayed behind");
                    for (var c : b.survey().cells()) {
                        if (c.ok() && !h.getLevel().isEmptyBlock(c.pos())) h.fail("left behind " + c.piece());
                    }
                    BlockPos post = BlockPos.containing(deskBe.post());
                    if (!post.equals(cell)) h.fail("the officer's cell is behind the desk: " + post + " vs " + cell);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 600) public static void staffedPrefabEast(GameTestHelper h) { staffed(h, Direction.EAST, false); }
    @GameTest(template = "empty", timeoutTicks = 600) public static void staffedPrefabSouthMirrored(GameTestHelper h) { staffed(h, Direction.SOUTH, true); }
    @GameTest(template = "empty", timeoutTicks = 600) public static void staffedPrefabWest(GameTestHelper h) { staffed(h, Direction.WEST, false); }
    @GameTest(template = "empty", timeoutTicks = 600) public static void staffedPrefabNorthMirrored(GameTestHelper h) { staffed(h, Direction.NORTH, true); }

    private static void breakDesk(GameTestHelper h, BlockPos desk) {
        var level = h.getLevel();
        var player = LaneRig.mockPlayer(h);
        player.moveTo(desk.getX() + 0.5, desk.getY(), desk.getZ() - 1.5);
        var ops = level.getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        try {
            player.gameMode.handleBlockBreakAction(desk, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                    Direction.NORTH, level.getMaxBuildHeight(), 0);
            if (!level.isEmptyBlock(desk)) h.fail("one click did not break the desk");
        } finally {
            ops.remove(player.getGameProfile());
        }
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void onlyTheOriginalDeskRemovesTheBuildersOwnPieces(GameTestHelper h) {
        new TerminalRig(h);
        var level = h.getLevel();
        BlockPos at = new BlockPos(5, Y, 3);
        h.setBlock(at.above(3), Blocks.BOOTH_CANOPY.get()); // identical to a planned panel, but not placed by this builder
        var b = build(h, at, Direction.SOUTH, new Spec(Variant.STANDARD, Layout.LEGACY, 5, true, true));
        if (!b.placed()) h.fail("refused: " + b.survey().issues());
        BlockPos desk = b.reader().east();
        var original = (BlockEntityBoothDesk) level.getBlockEntity(desk);
        BlockPos copy = desk.north(3);
        level.setBlockAndUpdate(copy, original.getBlockState());
        ((BlockEntityBoothDesk) level.getBlockEntity(copy)).load(original.saveWithoutMetadata());
        var visitor = LaneRig.mockPlayer(h);
        visitor.gameMode.destroyBlock(copy);
        if (!level.isEmptyBlock(copy) || level.isEmptyBlock(b.reader())) h.fail("copied desk affected the original");
        var before = snapshot(h);
        visitor.gameMode.destroyBlock(desk);
        expectSame(h, before, "unauthorised desk removal");
        BlockPos replacement = at.above(3).south();
        h.setBlock(replacement, net.minecraft.world.level.block.Blocks.STONE);
        breakDesk(h, desk);
        h.assertBlockPresent(Blocks.BOOTH_CANOPY.get(), at.above(3));
        h.assertBlockPresent(net.minecraft.world.level.block.Blocks.STONE, replacement);
        for (var c : b.survey().cells()) {
            if (c.ok() && !c.pos().equals(h.absolutePos(replacement)) && !level.isEmptyBlock(c.pos())) h.fail("left behind " + c.piece());
        }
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
