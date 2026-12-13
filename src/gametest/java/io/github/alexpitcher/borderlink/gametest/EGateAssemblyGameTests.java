package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.item.ItemEGateAssembly;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The one-item e-gate: placement geometry, validation, the lane it builds, and complete removal. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class EGateAssemblyGameTests {

    private static BlockPos clear(GameTestHelper h, BlockPos centre) {
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) for (int y = 0; y <= 4; y++) {
            BlockPos p = centre.offset(x, y, z);
            if (!h.getLevel().getBlockState(h.absolutePos(p)).isAir()) h.setBlock(p, net.minecraft.world.level.block.Blocks.AIR);
        }
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) h.setBlock(centre.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE);
        return centre;
    }

    private static void placeAndRemove(GameTestHelper h, Direction facing, int width) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        String why = ItemEGateAssembly.problem(level, base, facing, width);
        if (why != null) h.fail("free area must validate: " + why);
        BlockPos reader = ItemEGateAssembly.place(level, base, facing, width);
        var be = (BlockEntityGateReader) level.getBlockEntity(reader);
        if (be == null || be.lane() == null) h.fail("the placed lane must assemble: " + (be == null ? "no reader" : be.problem()));
        if (be.lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("the placed lane is the chamber layout: " + be.lane().flow());
        if (be.lane().entryDoors().size() != width || be.lane().exitDoors().size() != width) h.fail("door lines have the configured width");
        if (!LaneSides.open(level, be.lane(), reader).isEmpty()) h.fail("the side walls must close the chamber: " + LaneSides.open(level, be.lane(), reader));
        // the footprint is occupied now: a second item on the same spot is refused
        if (ItemEGateAssembly.problem(level, base, facing, width) == null) h.fail("an occupied footprint must be refused");
        int removed = ItemEGateAssembly.remove(level, reader);
        if (removed < 2 * width + 1) h.fail("removal removes doors, reader and walls: " + removed);
        for (BlockPos p : ItemEGateAssembly.footprint(base, facing, width)) if (!level.getBlockState(p).isAir()) h.fail("footprint must be empty after removal: " + p + " " + level.getBlockState(p));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardNorth(GameTestHelper h) { placeAndRemove(h, Direction.NORTH, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardEast(GameTestHelper h) { placeAndRemove(h, Direction.EAST, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardSouth(GameTestHelper h) { placeAndRemove(h, Direction.SOUTH, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardWest(GameTestHelper h) { placeAndRemove(h, Direction.WEST, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateAccessibleEast(GameTestHelper h) { placeAndRemove(h, Direction.EAST, 2); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateAccessibleSouth(GameTestHelper h) { placeAndRemove(h, Direction.SOUTH, 2); }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void eGateRefusesBlockedOrFloorlessFootprints(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.STONE);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("a solid block in the footprint blocks placement");
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(centre.offset(2, -1, 0), net.minecraft.world.level.block.Blocks.AIR);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("a missing floor blocks placement");
        h.succeed();
    }
}
