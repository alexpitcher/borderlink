package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Finding;
import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Severity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** What a builder is told about a real gate (#10): the reason it is not working and what to do, or that it works. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class GateDiagnosisGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static List<String> keys(GameTestHelper h, LaneRig lane) {
        return lane.reader().diagnose(h.getLevel()).stream().map(Finding::key).toList();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aGateOutsideEveryCountryIsToldSo(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered yet"); })
                .thenExecute(() -> {
                    var f = lane.reader().diagnose(h.getLevel());
                    if (f.isEmpty() || !f.get(0).key().equals("outside") || f.get(0).severity() != Severity.ERROR || !f.get(0).fix()) h.fail("expected the 'outside' error first, got " + f);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aGateBoundToACheckpointThatDoesNotExistIsToldSo(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered yet"); })
                .thenExecute(() -> lane.reader().bind("borderlink_example:no_such_checkpoint"))
                .thenIdle(3)
                .thenExecute(() -> {
                    var k = keys(h, lane);
                    if (!k.contains("checkpoint_missing") || k.contains("working")) h.fail("expected checkpoint_missing and no 'working', got " + k);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aWorkingHandBoundGateSaysWhatItDoes(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered yet"); })
                .thenIdle(3)
                .thenExecute(() -> {
                    var f = lane.reader().diagnose(h.getLevel());
                    if (f.stream().anyMatch(x -> x.severity() == Severity.ERROR)) h.fail("a working lane has no error: " + f);
                    if (!keys(h, lane).contains("bound_hand")) h.fail("a hand binding is reported as such: " + f);
                })
                .thenSucceed();
    }
}
