package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockDecorFlag;
import io.github.alexpitcher.borderlink.block.BlockFlagSegment;
import io.github.alexpitcher.borderlink.block.FlagStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Tall flagstaffs (issue #30): the stack is real blocks, its height is always what stands, and resizing never removes a block that is not a piece of it. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class FlagGameTests {

    private static final BlockPos BASE = new BlockPos(1, 2, 1);

    private static void stand(GameTestHelper h, Direction facing) {
        // earlier lane tests may have left their invisible gravel ceiling (y 8) in this volume: clear the whole column the staff can use
        for (int y = 1; y <= FlagStack.MAX_HEIGHT + 1; y++) h.setBlock(BASE.above(y), net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(BASE.below(), net.minecraft.world.level.block.Blocks.STONE);
        h.setBlock(BASE, Blocks.FLAG_POLE.get().defaultBlockState().setValue(BlockDecorFlag.FACING, facing));
    }

    private static int height(GameTestHelper h) { return h.getBlockState(BASE).getValue(BlockDecorFlag.HEIGHT); }

    private static void grow(GameTestHelper h, ServerPlayer p) { FlagStack.resize(h.getLevel(), h.absolutePos(BASE), p, true); }

    private static void shrink(GameTestHelper h, ServerPlayer p) { FlagStack.resize(h.getLevel(), h.absolutePos(BASE), p, false); }

    private static void expect(GameTestHelper h, boolean ok, String msg) { if (!ok) h.fail(msg); }

    @GameTest(template = "empty")
    public static void flagstaffGrowsToTheMaximumAndStops(GameTestHelper h) {
        stand(h, Direction.EAST);
        ServerPlayer p = LaneRig.mockPlayer(h);
        for (int i = 0; i < 12; i++) grow(h, p);
        expect(h, height(h) == FlagStack.MAX_HEIGHT, "height " + height(h));
        for (int i = 1; i < FlagStack.MAX_HEIGHT; i++) {
            BlockState s = h.getBlockState(BASE.above(i));
            expect(h, s.is(Blocks.FLAG_SEGMENT.get()), "piece " + i + " is " + s);
            expect(h, s.getValue(BlockFlagSegment.TOP) == (i == FlagStack.MAX_HEIGHT - 1), "only the uppermost piece is the top: " + i);
            expect(h, s.getValue(BlockFlagSegment.FACING) == Direction.EAST, "pieces keep the facing: " + s);
        }
        expect(h, h.getBlockState(BASE.above(FlagStack.MAX_HEIGHT)).isAir(), "nothing above the maximum");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void somethingInTheWayStopsGrowthWithoutRemovingIt(GameTestHelper h) {
        stand(h, Direction.SOUTH);
        ServerPlayer p = LaneRig.mockPlayer(h);
        h.setBlock(BASE.above(2), net.minecraft.world.level.block.Blocks.STONE);
        grow(h, p);
        grow(h, p);
        grow(h, p);
        expect(h, height(h) == 2, "grew through an obstruction: " + height(h));
        expect(h, h.getBlockState(BASE.above(2)).is(net.minecraft.world.level.block.Blocks.STONE), "the obstruction must stay");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void shrinkingAndBreakingKeepTheStackHonest(GameTestHelper h) {
        stand(h, Direction.NORTH);
        ServerPlayer p = LaneRig.mockPlayer(h);
        for (int i = 0; i < 5; i++) grow(h, p);
        expect(h, height(h) == 6, "height " + height(h));
        shrink(h, p);
        expect(h, height(h) == 5 && h.getBlockState(BASE.above(5)).isAir(), "shrunk by one: " + height(h));
        expect(h, h.getBlockState(BASE.above(4)).getValue(BlockFlagSegment.TOP), "the new uppermost piece is the top");
        // breaking a middle piece: everything above it goes, the base falls back to what still stands
        h.getLevel().destroyBlock(h.absolutePos(BASE.above(2)), false);
        expect(h, height(h) == 2, "after breaking a middle piece, height " + height(h));
        for (int i = 2; i <= 5; i++) expect(h, h.getBlockState(BASE.above(i)).isAir(), "piece " + i + " should be gone");
        expect(h, h.getBlockState(BASE.above(1)).getValue(BlockFlagSegment.TOP), "the remaining piece is the top");
        // breaking the base takes the whole stack
        h.getLevel().destroyBlock(h.absolutePos(BASE), false);
        expect(h, h.getBlockState(BASE.above(1)).isAir(), "no ghost pole above a broken base");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void losingTheSupportTakesTheWholeStack(GameTestHelper h) {
        stand(h, Direction.WEST);
        ServerPlayer p = LaneRig.mockPlayer(h);
        for (int i = 0; i < 3; i++) grow(h, p);
        h.setBlock(BASE.below(), net.minecraft.world.level.block.Blocks.AIR);
        for (int i = 0; i <= 3; i++) expect(h, h.getBlockState(BASE.above(i)).isAir(), "cell " + i + " should be empty, is " + h.getBlockState(BASE.above(i)));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aStaleHeightCannotDeleteAnUnrelatedBlock(GameTestHelper h) {
        stand(h, Direction.SOUTH);
        ServerPlayer p = LaneRig.mockPlayer(h);
        // a half-pasted flagstaff: the base claims 8 blocks but none of its pieces exist, and other blocks stand where they would be
        h.setBlock(BASE, h.getBlockState(BASE).setValue(BlockDecorFlag.HEIGHT, FlagStack.MAX_HEIGHT));
        h.setBlock(BASE.above(7), net.minecraft.world.level.block.Blocks.STONE);
        h.setBlock(BASE.above(2), net.minecraft.world.level.block.Blocks.OAK_PLANKS);
        shrink(h, p);
        expect(h, h.getBlockState(BASE.above(7)).is(net.minecraft.world.level.block.Blocks.STONE), "unrelated block removed at the stale top");
        expect(h, h.getBlockState(BASE.above(2)).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS), "unrelated block removed");
        expect(h, height(h) == 1, "height re-derived from what stands: " + height(h));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theStackSurvivesTheStateRoundTripUsedBySaving(GameTestHelper h) {
        stand(h, Direction.EAST);
        ServerPlayer p = LaneRig.mockPlayer(h);
        for (int i = 0; i < 4; i++) grow(h, p);
        for (int i = 0; i <= 4; i++) {
            BlockState s = h.getBlockState(BASE.above(i));
            BlockState back = NbtUtils.readBlockState(h.getLevel().holderLookup(net.minecraft.core.registries.Registries.BLOCK), NbtUtils.writeBlockState(s));
            expect(h, back.equals(s), "state " + i + " did not round-trip: " + s + " -> " + back);
        }
        expect(h, h.getBlockState(BASE).getValue(BlockDecorFlag.HEIGHT) == 5, "height " + height(h));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anOldSingleBlockFlagstaffReadsAsHeightOne(GameTestHelper h) {
        // saved before the height existed: the state has no "height" entry, so it must load as the default (1) and stay one block
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("Name", "borderlink:flag_pole");
        var props = new net.minecraft.nbt.CompoundTag();
        props.putString("facing", "south");
        tag.put("Properties", props);
        BlockState old = NbtUtils.readBlockState(h.getLevel().holderLookup(net.minecraft.core.registries.Registries.BLOCK), tag);
        expect(h, old.getValue(BlockDecorFlag.HEIGHT) == 1, "old flagstaff height " + old);
        h.succeed();
    }
}
