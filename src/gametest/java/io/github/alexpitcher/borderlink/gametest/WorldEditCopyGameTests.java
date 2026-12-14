package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * A lane copied with the real WorldEdit (7.2.15, the release the modpack ships), by its own //pos1 //pos2 //copy //paste commands (#10). WorldEdit is
 * a runtime-only test dependency (build.gradle); nothing here is compiled against it. These are the same copy rules {@link CopyGameTests} checks
 * with the vanilla structure template, now through WorldEdit's clipboard, which copies block entities by their saved data.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class WorldEditCopyGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;
    /**
     * The copy goes five blocks up, so it never touches the original's doors (a lane built right in line with another is a different, already
     * handled case, ADR 0010), and, to put it in the other country, four blocks along; the lane stands at x 3..6 of the test's 11x11 volume.
     */
    private static final int UP = 5;

    private static void run(GameTestHelper h, ServerPlayer p, String command) {
        var server = h.getLevel().getServer();
        try {
            if (server.getCommands().getDispatcher().findNode(List.of("/pos1")) == null) h.fail("WorldEdit is not loaded in this test run (no //pos1 command)");
            server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), command);
        } catch (RuntimeException e) {
            h.fail("command " + command + " failed: " + e);
        }
    }

    /** //pos1, //pos2, //copy over the lane's volume, then //paste with the player standing {@code along} blocks along and {@link #UP} blocks up. */
    private static void copyAndPaste(GameTestHelper h, ServerPlayer p, int along) {
        BlockPos lo = h.absolutePos(new BlockPos(LaneRig.CX - 2, LaneRig.Y, LaneRig.CZ - 3)), hi = h.absolutePos(new BlockPos(LaneRig.CX + 1, LaneRig.Y + 3, LaneRig.CZ + 3));
        h.getLevel().getServer().getPlayerList().op(p.getGameProfile());
        p.moveTo(lo.getX() + 0.5, lo.getY(), lo.getZ() + 0.5);
        run(h, p, "//pos1");
        p.moveTo(hi.getX() + 0.5, hi.getY(), hi.getZ() + 0.5);
        run(h, p, "//pos2");
        p.moveTo(lo.getX() + 0.5, lo.getY(), lo.getZ() + 0.5);
        run(h, p, "//copy");
        p.moveTo(lo.getX() + along + 0.5, lo.getY() + UP, lo.getZ() + 0.5);
        run(h, p, "//paste");
    }

    private static BlockEntityGateReader pastedReader(GameTestHelper h, LaneRig lane, int along) {
        BlockPos at = h.absolutePos(lane.readerRel.offset(along, UP, 0));
        if (!(h.getLevel().getBlockState(at).getBlock() instanceof BlockGateReader)) h.fail("WorldEdit's //paste did not place a reader at " + at.toShortString());
        return (BlockEntityGateReader) h.getLevel().getBlockEntity(at);
    }

    private static void areas(GameTestHelper h, LaneRig lane, String left, String right) {
        BlockPos a = h.absolutePos(new BlockPos(0, LaneRig.Y, 0)), m = h.absolutePos(new BlockPos(6, LaneRig.Y, 10)), b = h.absolutePos(new BlockPos(7, LaneRig.Y, 0)), c = h.absolutePos(new BlockPos(10, LaneRig.Y, 10));
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(), List.of(
                new Edit.Add(left, TerritoryGameTests.dim(h), Rect.ofCorners(a.getX(), a.getZ(), m.getX(), m.getZ())),
                new Edit.Add(right, TerritoryGameTests.dim(h), Rect.ofCorners(b.getX(), b.getZ(), c.getX(), c.getZ()))), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLaneCopiedWithWorldEditIntoAnotherCountryComesUpUnbound(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        areas(h, lane, AUR, BOR);
        ServerPlayer p = LaneRig.mockPlayer(h);
        BlockEntityGateReader[] copy = new BlockEntityGateReader[1];
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("the original is not registered yet"); })
                .thenExecute(() -> { copyAndPaste(h, p, 4); copy[0] = pastedReader(h, lane, 4); })
                .thenIdle(25)
                .thenExecute(() -> {
                    if (copy[0].equipmentId() == null || copy[0].equipmentId().equals(lane.reader().equipmentId())) h.fail("a lane pasted by WorldEdit gets its own identity");
                    if (!copy[0].checkpointId().isEmpty()) h.fail("a hand binding must not follow a WorldEdit paste into another country: " + copy[0].checkpointId());
                    if (!BOR_TO_AUR.equals(lane.reader().checkpointId())) h.fail("the original keeps its binding, got '" + lane.reader().checkpointId() + "'");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLaneCopiedWithWorldEditWithinTheSameCountryKeepsItsBindingAndGetsItsOwnIdentity(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        areas(h, lane, AUR, AUR);
        ServerPlayer p = LaneRig.mockPlayer(h);
        BlockEntityGateReader[] copy = new BlockEntityGateReader[1];
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("the original is not registered yet"); })
                .thenExecute(() -> { copyAndPaste(h, p, 0); copy[0] = pastedReader(h, lane, 0); })
                .thenIdle(25)
                .thenExecute(() -> {
                    if (copy[0].equipmentId() == null || copy[0].equipmentId().equals(lane.reader().equipmentId())) h.fail("a lane pasted by WorldEdit gets its own identity");
                    if (!BOR_TO_AUR.equals(copy[0].checkpointId())) h.fail("a copy in the original's country keeps the binding, got '" + copy[0].checkpointId() + "'");
                    if (copy[0].lane() == null) h.fail("the pasted lane must assemble: " + copy[0].problem());
                })
                .thenSucceed();
    }
}
