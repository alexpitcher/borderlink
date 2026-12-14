package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Security incidents (#65): holder mismatch, revoked and blacklisted documents refuse and raise the lane's output; ordinary refusals and valid crossings never do. */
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
    public static void someoneElsesPassportRaisesTheLaneOutputAndPausesAdmissions(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer owner = lane.player();
        ServerPlayer thief = lane.player();
        lane.give(owner, "borealis");
        thief.getInventory().add(owner.getInventory().items.stream().filter(s -> !s.isEmpty()).findFirst().orElseThrow().copy());
        ServerPlayer good = lane.player();
        lane.give(good, "borealis");
        lane.moveTo(thief, -4, -1);
        lane.moveTo(good, -4, 1);
        h.startSequence()
                .thenExecute(() -> lane.tap(thief))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("another holder's passport must raise the lane output, " + lane.dbg(thief)); })
                .thenWaitUntil(() -> {
                    if (doorLed(h, lane, -2) != GateLed.ALARM || doorLed(h, lane, 1) != GateLed.ALARM)
                        h.fail("both door lines must flash; entry led=" + doorLed(h, lane, -2) + " exit led=" + doorLed(h, lane, 1) + " " + lane.dbg(thief));
                })
                .thenExecute(() -> {
                    if (!lane.reader().securityOutput().audible()) h.fail("the first incident must be audible");
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("the gate must stay shut");
                    if (refusals(lane, thief, "wrong_holder").size() != 1) h.fail("one incident in the ledger, was " + refusals(lane, thief, "wrong_holder").size());
                    if (lane.crossingsOf(thief) != 0) h.fail("no crossing may be recorded");
                    if (thief.getInventory().items.stream().noneMatch(st -> !st.isEmpty())) h.fail("the passport must be handed back, not confiscated");
                    lane.tap(good);   // a perfectly valid passenger during the alarm
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("admissions are paused while the alarm runs");
                    if (lane.reader().phase() != GatePhase.IDLE) h.fail("the paused lane must stay idle, " + lane.dbg(good));
                })
                .thenWaitUntil(() -> { if (lane.reader().securityAlarmActive()) h.fail("the output must end by itself"); })
                .thenExecute(() -> lane.tap(good))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("the lane works again after the alarm, " + lane.dbg(good)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokedPassportRaisesAndAReplayedAttemptDoesNotRecordOrRingTwice(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        lane.data.passports().revoke(id, h.getLevel().getGameTime(), "revoked in test");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("a revoked passport must raise the output, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    var first = refusals(lane, p, "document_revoked");
                    if (first.size() != 1) h.fail("one incident recorded, was " + first.size());
                    // the recorder is idempotent per event: recording the same event again must neither add a ledger row nor ring again
                    boolean again = io.github.alexpitcher.borderlink.admin.BorderRecorder.record(h.getLevel().getServer(), first.get(0));
                    if (again) h.fail("a replayed event must not be accepted a second time");
                    if (refusals(lane, p, "document_revoked").size() != 1) h.fail("the replay must not add a ledger row");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void authorityBlacklistRefusesAndRingsThenRemovalRestoresPassage(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        var rec = lane.data.passports().get(id).orElseThrow();
        // the checkpoint's authority (the destination, Aurelia) blacklists a Borealis passport; the issuer's record is untouched
        String authority = lane.data.definitions().checkpoint(BOR_TO_AUR).orElseThrow().authorityCountryId();
        var entry = new BlacklistedDocument(UUID.randomUUID(), authority, id, rec.serial(), rec.holderName(), "test", System.currentTimeMillis(), 0, "tester", 0, "");
        lane.data.immigration().blacklist().add(entry, System.currentTimeMillis());
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("a blacklisted passport must raise the output, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.document_blacklisted")) h.fail("expected document_blacklisted, was " + lane.reader().displayKey());
                    if (refusals(lane, p, "document_blacklisted").size() != 1) h.fail("one blacklist incident in the ledger");
                    if (lane.data.passports().get(id).orElseThrow().status() != io.github.alexpitcher.borderlink.core.model.PassportStatus.ACTIVE) h.fail("the issuer's record must be untouched");
                    lane.data.immigration().blacklist().lift(entry.id(), System.currentTimeMillis(), "tester");
                    SecurityAlarms.board().resetLane(lane.reader().equipmentId());
                })
                .thenIdle(30)
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("after removal the passport passes again, " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revocationAfterTheFirstScanStillRaisesTheOutput(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> { lane.moveTo(p, -1, 0); lane.data.passports().revoke(id, h.getLevel().getGameTime(), "revoked mid-transaction"); })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("expected a refusal, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (!lane.reader().securityAlarmActive()) h.fail("a refusal at the final check is a security incident too, " + lane.dbg(p));
                    if (refusals(lane, p, "document_revoked").size() != 1) h.fail("exactly one incident for the attempt");
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must stay closed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void ordinaryRefusalAndValidCrossingNeverRing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer expired = lane.player();
        var country = lane.country("borealis");
        var rec = lane.data.passports().issue(UUID.randomUUID(), expired.getUUID(), "e", country, -10L * 24000L * country.passportValidityDays()).orElseThrow();
        expired.getInventory().add(io.github.alexpitcher.borderlink.item.ItemPassport.create(rec.id(), "x", "y", "z"));
        ServerPlayer valid = lane.player();
        lane.give(valid, "borealis");
        lane.moveTo(valid, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(expired))
                .thenIdle(30)
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.document_expired")) h.fail("expected expired, was " + lane.reader().displayKey());
                    if (lane.reader().securityAlarmActive()) h.fail("an expired passport is an ordinary refusal: no output");
                    lane.tap(valid);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("valid passenger must be admitted, " + lane.dbg(valid)); })
                .thenExecute(() -> { if (lane.reader().securityAlarmActive()) h.fail("a valid passenger never raises the output"); })
                .thenSucceed();
    }
}
