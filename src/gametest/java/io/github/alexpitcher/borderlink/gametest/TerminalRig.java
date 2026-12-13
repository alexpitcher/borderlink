package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds several lanes in one 11x7x11 template for the equipment-ownership and large-terminal scenarios, with lanes placed by their
 * door cells instead of {@link LaneRig}'s single fixed layout. Coordinates are template-relative; lanes run along their own facing.
 */
final class TerminalRig {

    static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    static final String AUR_TO_BOR = "borderlink_example:aurelia_to_borealis";

    /** One built lane: where its reader stands, and its door cells. */
    record Lane(BlockPos reader, Direction facing, List<BlockPos> entry, List<BlockPos> exit) {
        List<BlockPos> doors() {
            List<BlockPos> all = new ArrayList<>(entry);
            all.addAll(exit);
            return all;
        }
    }

    final GameTestHelper h;
    final BorderLinkData data;

    TerminalRig(GameTestHelper h) {
        this.h = h;
        this.data = BorderLinkData.get(h.getLevel().getServer());
        var example = ExampleData.load().definitions();
        var countries = new java.util.HashMap<>(data.definitions().countries());
        var checkpoints = new java.util.HashMap<>(data.definitions().checkpoints());
        countries.putAll(example.countries());
        checkpoints.putAll(example.checkpoints());
        data.setDefinitions(new io.github.alexpitcher.borderlink.core.model.Definitions(countries, checkpoints));
        LaneRig.clearTestVolume(h);
    }

    static BlockState door(Direction facing) {
        return Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, facing);
    }

    /**
     * A lane whose first door line starts at {@code entryDoor} (one door, width 1) and runs {@code depth} chamber cells along
     * {@code facing}. The reader stands beside the entry line, or beside the exit line when {@code readerAtExit}.
     *
     * @param doorsLeft which side of the reader the doors are on (the reader's DOORS_LEFT)
     */
    Lane lane(BlockPos entryDoor, Direction facing, int depth, boolean readerAtExit, boolean doorsLeft, String checkpoint) {
        BlockPos exitDoor = entryDoor.relative(facing, depth + 1);
        h.setBlock(entryDoor, door(facing));
        h.setBlock(exitDoor, door(facing));
        Lane lane = new Lane(readerBeside(readerAtExit ? exitDoor : entryDoor, facing, doorsLeft), facing, List.of(entryDoor), List.of(exitDoor));
        placeReader(lane.reader(), facing, doorsLeft, checkpoint);
        return lane;
    }

    /** The cell on the opposite side of a door line from where the reader's DOORS_LEFT says the doors are. */
    static BlockPos readerBeside(BlockPos door, Direction facing, boolean doorsLeft) {
        Direction towardsDoors = doorsLeft ? facing.getCounterClockWise() : facing.getClockWise();
        return door.relative(towardsDoors.getOpposite());
    }

    void placeReader(BlockPos at, Direction facing, boolean doorsLeft, String checkpoint) {
        h.setBlock(at, Blocks.GATE_READER.get().defaultBlockState()
                .setValue(BlockGateReader.FACING, facing).setValue(BlockGateReader.DOORS_LEFT, doorsLeft).setValue(BlockGateReader.WIDTH, 1));
        if (checkpoint != null) reader(at).bind(checkpoint);
    }

    BlockEntityGateReader reader(BlockPos at) {
        return (BlockEntityGateReader) h.getBlockEntity(at);
    }

    DoorPhase phase(BlockPos door) {
        BlockState s = h.getBlockState(door);
        return s.getBlock() instanceof BlockGateDoor ? s.getValue(BlockGateDoor.PHASE) : null;
    }

    /** The phase of every door of the lane, to compare before and after something happens to a neighbour. */
    java.util.Map<BlockPos, DoorPhase> snapshot(Lane lane) {
        java.util.Map<BlockPos, DoorPhase> m = new java.util.LinkedHashMap<>();
        for (BlockPos d : lane.doors()) m.put(d, phase(d));
        return m;
    }

    void expectUnchanged(Lane lane, java.util.Map<BlockPos, DoorPhase> before, String what) {
        var now = snapshot(lane);
        if (!now.equals(before)) h.fail(what + ": door phases changed from " + before + " to " + now);
    }

    /** Fails the test unless every door of the lane is in {@code want}. */
    void expectDoors(Lane lane, DoorPhase want, String what) {
        for (BlockPos d : lane.doors()) {
            if (phase(d) != want) h.fail(what + ": door at " + d.toShortString() + " is " + phase(d) + ", expected " + want);
        }
    }
}
