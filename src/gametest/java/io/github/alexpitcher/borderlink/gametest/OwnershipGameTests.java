package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static io.github.alexpitcher.borderlink.gametest.TerminalRig.BOR_TO_AUR;

/**
 * Equipment ownership: a door belongs to exactly one lane, and nothing one controller does (fail-open, removal, reconfiguration)
 * touches another lane's doors, however the lanes are arranged. Lanes run along +Z at x=2 unless stated; Y is the shared lane level.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class OwnershipGameTests {

    private static final int T = 300;
    private static final int Y = LaneRig.Y;

    private static BlockPos p(int x, int z) { return new BlockPos(x, Y, z); }

    /** Two lanes one behind the other with a single free cell between them, each with its reader at its exit line. */
    private static TerminalRig.Lane[] tandem(TerminalRig t) {
        TerminalRig.Lane a = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);   // doors z=1 and z=4, chamber 2..3, reader (1,4)
        TerminalRig.Lane b = t.lane(p(2, 6), Direction.SOUTH, 2, true, true, BOR_TO_AUR);   // doors z=6 and z=9, chamber 7..8, reader (1,9)
        return new TerminalRig.Lane[]{a, b};
    }

    private static UUID ownerOf(GameTestHelper h, BlockPos door) {
        return ((BlockEntityGateDoor) h.getBlockEntity(door)).owner();
    }

    // ---------------------------------------------------------------- lanes in line

    @GameTest(template = "empty", timeoutTicks = T)
    public static void tandemLanesEachKeepTheirOwnChamber(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        var lanes = tandem(t);
        h.startSequence().thenIdle(25).thenExecute(() -> {
            for (var lane : lanes) {
                var r = t.reader(lane.reader());
                if (r.lane() == null) h.fail("lane at " + lane.reader().toShortString() + " is out of service: " + r.problem());
                if (r.lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("lane at " + lane.reader().toShortString() + " was read as " + r.lane().flow() + ", its reader is at the exit line");
                if (r.lane().chamberCells().size() != 2) h.fail("lane at " + lane.reader().toShortString() + " has " + r.lane().chamberCells().size() + " chamber cells, expected its own 2");
                for (BlockPos d : lane.doors()) if (!t.reader(lane.reader()).equipmentId().equals(ownerOf(h, d))) h.fail("door " + d.toShortString() + " must be owned by its own lane's controller");
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void removingAReaderNeverTouchesAnotherLanesDoors(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        var lanes = tandem(t);
        var before = new java.util.concurrent.atomic.AtomicReference<java.util.Map<BlockPos, DoorPhase>>();
        h.startSequence().thenIdle(25).thenExecute(() -> { before.set(t.snapshot(lanes[1])); h.setBlock(lanes[0].reader(), Blocks.AIR); })
                .thenIdle(25).thenExecute(() -> {
                    t.expectUnchanged(lanes[1], before.get(), "the lane in line behind the removed reader");
                    t.expectDoors(lanes[0], DoorPhase.OPEN, "the lane whose reader was removed must fail open");
                    for (BlockPos d : lanes[0].doors()) if (ownerOf(h, d) != null) h.fail("a removed controller must release its doors: " + d.toShortString());
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aBrokenLaneFailsOpenOnlyItsOwnDoors(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        var lanes = tandem(t);
        var before = new java.util.concurrent.atomic.AtomicReference<java.util.Map<BlockPos, DoorPhase>>();
        h.startSequence().thenIdle(25).thenExecute(() -> { before.set(t.snapshot(lanes[1])); h.setBlock(p(2, 2), Blocks.STONE); })   // obstruct lane A's chamber
                .thenIdle(25).thenExecute(() -> {
                    if (t.reader(lanes[0].reader()).lane() != null) h.fail("an obstructed chamber must take lane A out of service");
                    t.expectDoors(lanes[0], DoorPhase.OPEN, "the broken lane fails open");
                    t.expectUnchanged(lanes[1], before.get(), "the lane in line with the broken one");
                    for (BlockPos d : lanes[0].doors()) if (!t.reader(lanes[0].reader()).equipmentId().equals(ownerOf(h, d))) h.fail("a lane keeps its doors through a fault: " + d.toShortString());
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aReaderBetweenTwoCompleteLanesRefusesUntilTheOtherLaneHasItsOwnReader(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        // lane A complete with its reader at the exit line; lane B only has doors so far
        TerminalRig.Lane a = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);
        t.lane(p(2, 6), Direction.SOUTH, 2, true, true, null);   // builds B's doors and a reader we replace below
        h.setBlock(p(1, 9), Blocks.AIR);
        h.startSequence().thenIdle(15).thenExecute(() -> {
            var r = t.reader(a.reader());
            if (r.lane() != null) h.fail("a reader that could serve two different lanes must not guess; it chose " + r.lane().flow());
            if (!r.problem().contains("could serve")) h.fail("the refusal must say why: " + r.problem());
            t.placeReader(p(1, 9), Direction.SOUTH, true, BOR_TO_AUR);   // B's reader arrives: its doors now have an owner
        }).thenIdle(25).thenExecute(() -> {
            var r = t.reader(a.reader());
            if (r.lane() == null || r.lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("once the neighbouring lane owns its doors, A is unambiguous: " + r.problem());
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aReaderFromBeforeLayoutsWereRememberedKeepsItsOriginalReading(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane a = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);
        t.lane(p(2, 6), Direction.SOUTH, 2, true, true, null);
        h.setBlock(p(1, 9), Blocks.AIR);
        var reader = t.reader(a.reader());
        var tag = reader.saveWithoutMetadata();
        tag.remove("layout");
        reader.load(tag);                       // exactly what loading a world saved by an earlier version does
        h.startSequence().thenIdle(25).thenExecute(() -> {
            var r = t.reader(a.reader());
            if (r.lane() == null || r.lane().flow() != GateFlow.ENTRY_SCAN) h.fail("an installed gate is never reinterpreted: " + r.problem());
        }).thenSucceed();
    }

    // ---------------------------------------------------------------- one door line, two controllers

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDoorLineHasOnlyOneController(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane first = t.lane(p(2, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);          // reader (1,1), doors on its east
        BlockPos second = p(3, 1);                                                                       // a reader on the other side of the same entry line
        h.startSequence().thenIdle(25).thenExecute(() -> t.placeReader(second, Direction.SOUTH, false, BOR_TO_AUR))
                .thenIdle(25).thenExecute(() -> {
                    var r1 = t.reader(first.reader()); var r2 = t.reader(second);
                    if (r1.lane() == null) h.fail("the lane that owns the doors keeps working: " + r1.problem());
                    if (r2.lane() != null) h.fail("a second controller must not share the first one's doors");
                    if (!r2.problem().contains("already belongs")) h.fail("the refusal must name the cause: " + r2.problem());
                    for (BlockPos d : first.doors()) if (!r1.equipmentId().equals(ownerOf(h, d))) h.fail("the first controller keeps ownership of " + d.toShortString());
                    h.setBlock(first.reader(), Blocks.AIR);                                              // the owner goes away
                }).thenIdle(25).thenExecute(() -> {
                    var r2 = t.reader(second);
                    if (r2.lane() == null) h.fail("once the owner is gone the other reader takes the lane over: " + r2.problem());
                    for (BlockPos d : first.doors()) if (!r2.equipmentId().equals(ownerOf(h, d))) h.fail("ownership passes to the remaining controller: " + d.toShortString());
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRecordedOwnerThatNoLongerExistsDoesNotBlockTheLane(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane lane = t.lane(p(2, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        // what a pasted copy looks like: doors that remember a controller that is not here
        UUID stranger = UUID.randomUUID();
        for (BlockPos d : lane.doors()) ((BlockEntityGateDoor) h.getBlockEntity(d)).setOwner(stranger);
        h.startSequence().thenIdle(25).thenExecute(() -> {
            var r = t.reader(lane.reader());
            if (r.lane() == null) h.fail("a stale owner record must not block a lane: " + r.problem());
            for (BlockPos d : lane.doors()) if (!r.equipmentId().equals(ownerOf(h, d))) h.fail("a stale record is replaced by the real controller: " + d.toShortString());
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aReplacedReaderTakesOverItsOwnLane(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane lane = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);
        h.startSequence().thenIdle(25).thenExecute(() -> { h.setBlock(lane.reader(), Blocks.AIR); })
                .thenIdle(5).thenExecute(() -> t.placeReader(lane.reader(), Direction.SOUTH, true, BOR_TO_AUR))
                .thenIdle(25).thenExecute(() -> {
                    var r = t.reader(lane.reader());
                    if (r.lane() == null) h.fail("a replacement controller resumes the lane: " + r.problem());
                    for (BlockPos d : lane.doors()) if (!r.equipmentId().equals(ownerOf(h, d))) h.fail("ownership follows the replacement: " + d.toShortString());
                }).thenSucceed();
    }

    // ---------------------------------------------------------------- side by side

    @GameTest(template = "empty", timeoutTicks = T)
    public static void opposingLanesSideBySideStayIndependent(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane south = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);          // travels +Z
        TerminalRig.Lane north = t.lane(p(4, 4), Direction.NORTH, 2, true, true, BOR_TO_AUR);          // travels -Z, one cell east of it
        var before = new java.util.concurrent.atomic.AtomicReference<java.util.Map<BlockPos, DoorPhase>>();
        h.startSequence().thenIdle(30).thenExecute(() -> {
            for (var lane : new TerminalRig.Lane[]{south, north}) {
                var r = t.reader(lane.reader());
                if (r.lane() == null) h.fail("lane at " + lane.reader().toShortString() + " is out of service: " + r.problem());
                if (r.lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("wrong layout at " + lane.reader().toShortString());
                for (BlockPos d : lane.doors()) if (!r.equipmentId().equals(ownerOf(h, d))) h.fail("door " + d.toShortString() + " belongs to another lane");
            }
            before.set(t.snapshot(north));
            h.setBlock(south.reader(), Blocks.AIR);
        }).thenIdle(20).thenExecute(() -> {
            t.expectUnchanged(north, before.get(), "the opposing lane next to the removed one");
            t.expectDoors(south, DoorPhase.OPEN, "the removed lane fails open");
        }).thenSucceed();
    }

    // ---------------------------------------------------------------- reconfiguration and persistence

    @GameTest(template = "empty", timeoutTicks = T)
    public static void flippingTheReadersSideLeavesNoDoorClosedAndNoOwnerBehind(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane lane = t.lane(p(2, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        h.startSequence().thenIdle(25).thenExecute(() -> {
            var r = t.reader(lane.reader());
            if (r.lane() == null) h.fail("precondition: " + r.problem());
            h.setBlock(lane.reader(), h.getBlockState(lane.reader()).cycle(io.github.alexpitcher.borderlink.block.BlockGateReader.DOORS_LEFT));
        }).thenIdle(25).thenExecute(() -> {
            var r = t.reader(lane.reader());
            if (r.lane() != null) h.fail("the reader now looks at an empty side, so it has no lane");
            t.expectDoors(lane, DoorPhase.OPEN, "doors left behind by a reconfiguration must be open");
        }).thenExecute(() -> {
            // the doors are nobody's business now: a reader on their own side can take them
            t.placeReader(p(1, 1), Direction.SOUTH, true, BOR_TO_AUR);
        }).thenIdle(25).thenExecute(() -> {
            var r = t.reader(p(1, 1));
            if (r.lane() == null) h.fail("a reader placed on the doors' side takes the lane: " + r.problem());
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void ownerAndRememberedLayoutSurviveASaveAndLoad(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        TerminalRig.Lane lane = t.lane(p(2, 1), Direction.SOUTH, 2, true, true, BOR_TO_AUR);
        h.startSequence().thenIdle(25).thenExecute(() -> {
            var r = t.reader(lane.reader());
            var id = r.equipmentId();
            var door = (BlockEntityGateDoor) h.getBlockEntity(lane.entry().get(0));
            var doorTag = door.saveWithoutMetadata();
            if (!doorTag.hasUUID("owner") || !doorTag.getUUID("owner").equals(id)) h.fail("a door persists its owner: " + doorTag);
            var readerTag = r.saveWithoutMetadata();
            if (!GateFlow.CHAMBER_SCAN.name().equals(readerTag.getString("layout"))) h.fail("a reader persists the layout it resolved to: " + readerTag);
            door.setOwner(null);
            door.load(doorTag);
            if (!id.equals(door.owner())) h.fail("the owner is read back");
        }).thenSucceed();
    }
}
