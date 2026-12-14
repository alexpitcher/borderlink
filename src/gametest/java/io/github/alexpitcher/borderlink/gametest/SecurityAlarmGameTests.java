package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Security alarm (#65): holder mismatch and revoked documents ring the lane once; ordinary refusals and valid crossings never do. */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class SecurityAlarmGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static List<BorderEvent> refusals(LaneRig lane, ServerPlayer p, String reason) {
        return lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50).withPlayer(p.getGameProfile().getName())).rows().stream()
                .filter(e -> p.getUUID().equals(e.playerId()) && e.outcome() == Outcome.REFUSED && e.reason().equals(reason)).toList();
    }

    private static int doorLed(GameTestHelper h, LaneRig lane, int a) {
        return ((BlockEntityGateDoor) h.getBlockEntity(lane.rel(a, 0))).led();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void someoneElsesPassportRingsTheLaneOnceAndIsRecorded(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer owner = lane.player();
        ServerPlayer thief = lane.player();
        lane.give(owner, "borealis");
        thief.getInventory().add(owner.getInventory().items.stream().filter(s -> !s.isEmpty()).findFirst().orElseThrow().copy());
        lane.moveTo(thief, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(thief))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("another holder's passport must raise the alarm, " + lane.dbg(thief)); })
                .thenWaitUntil(() -> {
                    if (doorLed(h, lane, -2) != GateLed.ALARM || doorLed(h, lane, 1) != GateLed.ALARM)
                        h.fail("both door lines must flash the alarm; entry led=" + doorLed(h, lane, -2) + " exit led=" + doorLed(h, lane, 1) + " (ALARM=" + GateLed.ALARM + ") " + lane.dbg(thief));
                })
                .thenExecute(() -> {
                    if (lane.reader().securityAlarmsStarted() != 1) h.fail("exactly one alarm, was " + lane.reader().securityAlarmsStarted());
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("the gate must stay shut");
                    if (refusals(lane, thief, "wrong_holder").size() != 1) h.fail("one security incident must be in the ledger: " + refusals(lane, thief, "wrong_holder").size());
                    if (lane.crossingsOf(thief) != 0) h.fail("no crossing may be recorded");
                    if (thief.getInventory().items.stream().noneMatch(st -> !st.isEmpty())) h.fail("the passport must be handed back, not confiscated");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokedPassportRingsAndRepeatPresentationDoesNotRingAgain(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        lane.data.passports().revoke(id, h.getLevel().getGameTime(), "blacklisted in test");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("a revoked passport must raise the alarm, " + lane.dbg(p)); })
                .thenExecute(() -> lane.tap(p))
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.reader().securityAlarmsStarted() != 1) h.fail("the repeat inside the cooldown must not ring again, started=" + lane.reader().securityAlarmsStarted());
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("still refused");
                    if (refusals(lane, p, "document_revoked").isEmpty()) h.fail("the incident must be recorded");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void alarmEndsAfterItsDurationAndTheLaneWorksAgain(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer bad = lane.player();
        var id = lane.give(bad, "borealis");
        lane.data.passports().revoke(id, h.getLevel().getGameTime(), "test");
        ServerPlayer good = lane.player();
        lane.give(good, "borealis");
        lane.moveTo(good, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(bad))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("alarm expected, " + lane.dbg(bad)); })
                .thenWaitUntil(() -> { if (lane.reader().securityAlarmActive()) h.fail("alarm must end by itself"); })
                .thenExecute(() -> {
                    if (doorLed(h, lane, -2) == GateLed.ALARM) h.fail("the LEDs must stop flashing");
                    lane.tap(good);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("a valid passenger must be admitted after the alarm, " + lane.dbg(good)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void ordinaryRefusalAndValidCrossingNeverRing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer expired = lane.player();
        var country = lane.country("borealis");
        var rec = lane.data.passports().issue(java.util.UUID.randomUUID(), expired.getUUID(), "e", country, -10L * 24000L * country.passportValidityDays()).orElseThrow();
        expired.getInventory().add(io.github.alexpitcher.borderlink.item.ItemPassport.create(rec.id(), "x", "y", "z"));
        ServerPlayer valid = lane.player();
        lane.give(valid, "borealis");
        lane.moveTo(valid, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(expired))
                .thenIdle(30)
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.document_expired")) h.fail("expected expired, was " + lane.reader().displayKey());
                    if (lane.reader().securityAlarmsStarted() != 0 || lane.reader().securityAlarmActive()) h.fail("an expired passport is an ordinary refusal: no alarm");
                    lane.tap(valid);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("valid passenger must be admitted, " + lane.dbg(valid)); })
                .thenExecute(() -> {
                    if (lane.reader().securityAlarmsStarted() != 0) h.fail("a valid passenger never rings the alarm");
                })
                .thenSucceed();
    }
}
