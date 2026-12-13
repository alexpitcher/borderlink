package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The gate adapter's recording of authoritative border events into the ledger, and the operating overrides. */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class BorderRecordingGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static List<BorderEvent> eventsOf(LaneRig lane, ServerPlayer p) {
        return lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50).withPlayer(p.getGameProfile().getName())).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
    }

    private static void reload(GameTestHelper h, LaneRig lane) {
        BlockPos abs = h.absolutePos(lane.readerRel);
        var tag = lane.reader().saveWithFullMetadata();
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void completedCrossingIsRecordedOnceWithIdentityAndUtcTime(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        long before = System.currentTimeMillis();
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> {
                    if (eventsOf(lane, p).stream().anyMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("cleared must only be recorded after actual passage");
                    lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded"); })
                .thenExecute(() -> {
                    var ev = eventsOf(lane, p).stream().filter(e -> e.outcome() == Outcome.CLEARED).toList();
                    if (ev.size() != 1) h.fail("exactly one CLEARED event expected: " + eventsOf(lane, p));
                    BorderEvent e = ev.get(0);
                    if (e.epochMillisUtc() < before || e.epochMillisUtc() > System.currentTimeMillis() + 1000) h.fail("UTC time must be the real clock at passage: " + e);
                    if (e.playerId() == null || !e.playerId().equals(p.getUUID()) || e.passportId() == null || e.passportSerial().isEmpty()) h.fail("identity snapshot missing: " + e);
                    if (!e.checkpointId().equals(BOR_TO_AUR) || e.equipmentId() == null || e.txId() == null) h.fail("checkpoint/equipment/tx missing: " + e);
                    if (e.legacy()) h.fail("a live event is never legacy");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void refusalWithoutPassportIsRecordedWithReason(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (eventsOf(lane, p).isEmpty()) h.fail("refusal should be recorded, " + lane.dbg()); })
                .thenExecute(() -> {
                    BorderEvent e = eventsOf(lane, p).get(0);
                    if (e.outcome() != Outcome.REFUSED || !e.reason().equals("no_document")) h.fail("expected REFUSED/no_document: " + e);
                    if (lane.crossingsOf(p) != 0) h.fail("a refusal is not a crossing");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void leavingTheChamberWithoutEnteringIsAbandonedNotCleared(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenWaitUntil(() -> {
                    var ev = eventsOf(lane, p);
                    if (ev.isEmpty()) h.fail("the unused admission should end as an abandoned attempt, " + lane.dbg());
                })
                .thenExecute(() -> {
                    BorderEvent e = eventsOf(lane, p).get(0);
                    if (e.outcome() != Outcome.ABANDONED) h.fail("expected ABANDONED: " + e);
                    if (lane.crossingsOf(p) != 0) h.fail("no crossing");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void closedGateRefusesAndReopensWithoutAnyReset(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("equipment not registered yet"); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis()))
                .thenIdle(5)
                .thenExecute(() -> lane.tap(p))
                .thenIdle(20)
                .thenExecute(() -> { if (lane.entry() == DoorPhase.OPEN) h.fail("a closed gate must not admit, " + lane.dbg()); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.NORMAL, "tester", System.currentTimeMillis()))
                .thenIdle(10)
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("reopened gate should admit, " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void adminSafeResetReleasesPassengerAndRecordsInterruption(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.data.bms().requestReset(lane.reader().equipmentId()))
                .thenWaitUntil(() -> {
                    if (eventsOf(lane, p).stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("reset should record INTERRUPTED, " + lane.dbg());
                })
                .thenExecute(() -> {
                    if (lane.crossingsOf(p) != 0) h.fail("a reset is never a crossing");
                    if (eventsOf(lane, p).stream().anyMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("must not be cleared");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void ledgerSurvivesSaveAndLoadAndStaysIdempotent(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (eventsOf(lane, p).size() != 1) h.fail("one event expected"); })
                .thenExecute(() -> {
                    var saved = lane.data.save(new net.minecraft.nbt.CompoundTag());
                    var back = io.github.alexpitcher.borderlink.persist.DataNbt.read(saved);
                    var again = back.ledger().query(Scope.ALL, EventQuery.all(0, 50).withPlayer(p.getGameProfile().getName())).rows().stream().filter(x -> p.getUUID().equals(x.playerId())).toList();
                    if (again.size() != 1 || !again.get(0).equals(eventsOf(lane, p).get(0))) h.fail("ledger must round-trip unchanged: " + again);
                    // re-adding the same event id or transaction is a no-op
                    var e = again.get(0);
                    lane.data.ledger().add(e, io.github.alexpitcher.borderlink.core.border.BorderLedger.Retention.UNLIMITED, System.currentTimeMillis());
                    if (eventsOf(lane, p).size() != 1) h.fail("duplicate event must be ignored");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void remoteClosureOfAnOccupiedLaneKeepsThePassportAcrossAReload(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        java.util.UUID passport = lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis()))
                .thenWaitUntil(() -> { if (eventsOf(lane, p).stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("closure should record INTERRUPTED, " + lane.dbg()); })
                .thenIdle(10)
                .thenExecute(() -> {
                    var ev = eventsOf(lane, p);
                    if (ev.size() != 1) h.fail("exactly one terminal event expected: " + ev);
                    BorderEvent e = ev.get(0);
                    if (!passport.equals(e.passportId())) h.fail("the passport captured at acceptance must be on the event, was " + e.passportId());
                    if (!"borderlink_example:aurelia".equals(e.authorityCountryId()) && e.authorityCountryId().isEmpty()) h.fail("authority lost: " + e);
                    if (!e.checkpointId().equals(BOR_TO_AUR) || !lane.reader().equipmentId().equals(e.equipmentId())) h.fail("gate identity wrong: " + e);
                    if (lane.crossingsOf(p) != 0) h.fail("a closure is never a crossing");
                })
                .thenExecute(() -> reload(h, lane))   // a save/load afterwards must not add or change anything
                .thenIdle(10)
                .thenExecute(() -> { if (eventsOf(lane, p).size() != 1) h.fail("still exactly one event after reload: " + eventsOf(lane, p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void reloadingAnOccupiedLaneRecoversWithTheOriginalPassportAndGate(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        java.util.UUID passport = lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> reload(h, lane))
                .thenWaitUntil(() -> { if (eventsOf(lane, p).isEmpty()) h.fail("recovery should record the interrupted attempt"); })
                .thenIdle(10)
                .thenExecute(() -> {
                    var ev = eventsOf(lane, p);
                    if (ev.size() != 1 || ev.get(0).outcome() != Outcome.INTERRUPTED) h.fail("exactly one INTERRUPTED expected: " + ev);
                    BorderEvent e = ev.get(0);
                    if (!passport.equals(e.passportId())) h.fail("passport lost across reload: " + e);
                    if (!"borderlink_example:aurelia".equals(e.authorityCountryId())) h.fail("authority lost: " + e);
                    if (e.equipmentId() == null || !e.equipmentId().equals(lane.reader().equipmentId())) h.fail("gate identity lost: " + e);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void closingAndTappingInTheSameTickDoesNotAdmit(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("equipment not registered yet"); })
                .thenExecute(() -> {
                    lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis());
                    lane.tap(p);   // no tick between the closure and the tap
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (lane.entry() == DoorPhase.OPEN) h.fail("a gate closed this tick must not admit, " + lane.dbg());
                    if (lane.crossingsOf(p) != 0) h.fail("no crossing may exist");
                })
                .thenSucceed();
    }
}
