package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.gate.GateSchedule;
import io.github.alexpitcher.borderlink.core.gate.Status;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** A gate's daily opening hours (#10): closed outside them, the same safe way an administrator's closure is; never trapping anyone. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class GateScheduleGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static int now(GameTestHelper h) { return GateSchedule.clockMinute(h.getLevel().getDayTime()); }

    /** Hours that contain the present game-clock minute, with room either side so the clock moving a little during the test does not matter. */
    private static GateSchedule hoursNow(GameTestHelper h) { return new GateSchedule(Math.floorMod(now(h) - 120, 1440), Math.floorMod(now(h) + 120, 1440)); }

    /** Hours that exclude the present minute by a wide margin. */
    private static GateSchedule hoursNotNow(GameTestHelper h) { return new GateSchedule(Math.floorMod(now(h) + 240, 1440), Math.floorMod(now(h) + 360, 1440)); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aGateOutsideItsOpeningHoursIsClosedAndOpensAgainInThem(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null || lane.reader().phase() != GatePhase.IDLE) h.fail("not ready: " + lane.dbg()); })
                .thenExecute(() -> lane.data.bms().setSchedule(lane.reader().equipmentId(), hoursNotNow(h)))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.OUT_OF_SERVICE) h.fail("outside its hours the gate is out of service: " + lane.dbg()); })
                .thenExecute(() -> {
                    if (!Status.CLOSED_BY_SCHEDULE.equals(lane.reader().machineForTests().statusKey())) h.fail("and says why: " + lane.reader().machineForTests().statusKey());
                    if (lane.data.bms().opsOf(lane.reader().equipmentId()) != BmsState.Ops.NORMAL) h.fail("hours are not an administrator's closure");
                })
                .thenExecute(() -> lane.data.bms().setSchedule(lane.reader().equipmentId(), hoursNow(h)))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("inside its hours the gate is back in service: " + lane.dbg()); })
                .thenExecute(() -> lane.data.bms().setSchedule(lane.reader().equipmentId(), hoursNotNow(h)))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.OUT_OF_SERVICE) h.fail("closed again: " + lane.dbg()); })
                .thenExecute(() -> lane.data.bms().setSchedule(lane.reader().equipmentId(), null))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("clearing the hours reopens it: " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void closingForTheNightNeverTrapsAPassengerInsideTheLane(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.PROCESSING) h.fail("expected PROCESSING, " + lane.dbg(p)); })
                .thenExecute(() -> lane.data.bms().setSchedule(lane.reader().equipmentId(), hoursNotNow(h)))
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.OPEN && lane.exit() != DoorPhase.OPEN) h.fail("a passenger inside must be able to leave when the hours end: " + lane.dbg(p));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAdministratorsClosureOutranksTheHours(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null || lane.reader().phase() != GatePhase.IDLE) h.fail("not ready: " + lane.dbg()); })
                .thenExecute(() -> {
                    lane.data.bms().setSchedule(lane.reader().equipmentId(), hoursNow(h));   // open hours
                    lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.MAINTENANCE, "tester", System.currentTimeMillis());
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.OUT_OF_SERVICE) h.fail("maintenance closes it even inside its hours: " + lane.dbg()); })
                .thenExecute(() -> {
                    if (!Status.MAINTENANCE.equals(lane.reader().machineForTests().statusKey())) h.fail("and says maintenance, not the hours: " + lane.reader().machineForTests().statusKey());
                })
                .thenSucceed();
    }
}
