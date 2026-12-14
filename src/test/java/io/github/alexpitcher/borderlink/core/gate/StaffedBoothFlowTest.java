package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.geometry.Zone;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A staffed booth is a chamber-scan lane whose decision is held back while the officer stamps and returns the passport. These tests pin
 * that hold: nothing is acted on early, nothing is decided twice, and every interruption during it ends the way it does without a hold.
 */
class StaffedBoothFlowTest {

    private static final BoothTimings BOOTH = new BoothTimings(8, 30, 6, 10);

    private static LaneSim booth() {
        return LaneSim.chamberScan(BOOTH.applyTo(GateTimings.defaults()));
    }

    /** The passenger stands in the closed chamber and has presented the passport; the inspection has started. */
    private static LaneSim inspecting() {
        LaneSim s = booth();
        s.until("entry open at rest", 60, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        return s;
    }

    @Test
    void theDecisionIsMadeAfterTheInspectionAndActedOnOnlyAfterTheReleaseDelay() {
        LaneSim s = inspecting();
        long start = s.now;
        assertTrue(s.machine.pendingVerdict().isEmpty());

        s.until("decision", 200, () -> s.machine.pendingVerdict().isPresent());
        long decided = s.machine.pendingSince();
        assertEquals(BOOTH.processingTicks(), decided - start, "the verdict appears when handover and inspection are over");
        assertEquals(Boolean.TRUE, s.machine.pendingVerdict().orElseThrow());
        assertEquals(GatePhase.PROCESSING, s.machine.phase());
        assertTrue(s.exit.solid() && s.entry.solid(), "the officer is still stamping: nothing has moved");

        s.untilPhase(GatePhase.OPENING_EXIT);
        assertEquals(BOOTH.releaseDelayTicks(), s.machine.snapshot().phaseSince() - decided, "the barrier lifts only after the stamp and the return of the passport");
        assertTrue(s.machine.pendingVerdict().isEmpty());
        s.until("exit open", 50, s.exit::passable);
        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.untilPhase(GatePhase.IDLE);
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
        assertEquals(List.of(TxOutcome.COMPLETED), s.outcomes());
    }

    @Test
    void anApprovalRevokedDuringTheStampAndReturnNeverOpensTheExit() {
        LaneSim s = inspecting();
        s.until("approved and being stamped", 200, () -> s.machine.pendingVerdict().isPresent());
        assertEquals(Boolean.TRUE, s.machine.pendingVerdict().orElseThrow());
        s.chamberOk = false;   // revoked / policy changed after the approval but before the barrier lifts
        s.chamberDenial = io.github.alexpitcher.borderlink.core.policy.DenialReason.DOCUMENT_REVOKED;
        s.until("the lane acts", 100, () -> s.machine.phase() != GatePhase.PROCESSING);
        assertEquals(GatePhase.OPENING_RETURN, s.machine.phase(), "a stale approval is refused at the release, not honoured");
        assertTrue(s.exit.solid(), "the exit never opens on a revoked approval");
        assertEquals(io.github.alexpitcher.borderlink.core.policy.DenialReason.DOCUMENT_REVOKED.translationKey(), s.machine.statusKey());
        s.tick(80);
        assertTrue(s.exit.solid());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty(), "no crossing from a stale approval");
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
        assertTrue(s.effects(Effect.Notify.class).stream().anyMatch(Effect.Notify::refusal));
    }

    @Test
    void theHoldRechecksAnApprovalButNeverUpgradesARefusal() {
        LaneSim s = inspecting();
        s.chamberOk = false;
        s.until("refused verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        assertEquals(Boolean.FALSE, s.machine.pendingVerdict().orElseThrow());
        s.chamberOk = true;   // the passenger is suddenly fine again: a refusal already reached still stands
        s.until("the lane acts", 100, () -> s.machine.phase() != GatePhase.PROCESSING);
        assertEquals(GatePhase.OPENING_RETURN, s.machine.phase());
        assertTrue(s.exit.solid());
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
    }

    @Test
    void anApprovalThatStillHoldsAtTheReleaseOpensTheExitAsBefore() {
        LaneSim s = inspecting();
        s.until("approved", 200, () -> s.machine.pendingVerdict().isPresent());
        s.untilPhase(GatePhase.OPENING_EXIT);
        assertTrue(s.outcomes().isEmpty());
    }

    @Test
    void aRefusalIsAlsoHeldSoTheOfficerCanStampItBeforeThePassengerIsSentBack() {
        LaneSim s = inspecting();
        s.chamberOk = false;
        s.until("verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        assertEquals(Boolean.FALSE, s.machine.pendingVerdict().orElseThrow());
        assertTrue(s.entry.solid() && s.exit.solid(), "refused, but the passport has not been handed back yet");
        assertTrue(s.outcomes().isEmpty());
        s.until("return starts", 100, () -> s.machine.phase() == GatePhase.OPENING_RETURN);
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
        assertTrue(s.exit.solid(), "the exit never opens for a refusal");
        s.until("entry open", 50, s.entry::passable);
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void walkingAwayDuringTheHoldEndsTheInspectionWithoutACrossing() {
        LaneSim s = inspecting();
        s.until("verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        s.playerOnline = false;
        s.until("ended", 50, () -> !s.outcomes().isEmpty());
        assertEquals(List.of(TxOutcome.DISCONNECTED), s.outcomes());
        assertTrue(s.machine.pendingVerdict().isEmpty(), "no stale verdict survives");
        assertTrue(s.exit.solid());
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void aRestartDuringTheHoldInterruptsItAndNeverApprovesAfterwards() {
        LaneSim s = inspecting();
        s.until("verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        s.restart();
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
        assertTrue(s.machine.pendingVerdict().isEmpty());
        s.tick(80);
        assertTrue(s.exit.solid(), "a stale approval is never replayed after a restart");
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void anEmergencyDuringTheHoldReleasesEveryoneAndDropsTheVerdict() {
        LaneSim s = inspecting();
        s.until("verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        s.machine.setEmergency(s.now, true);
        assertTrue(s.machine.pendingVerdict().isEmpty());
        s.tick(2 * s.timings.doorTicks() + 10);
        assertTrue(s.entry.passable() && s.exit.passable());
        assertEquals(List.of(TxOutcome.RESET), s.outcomes());
    }

    @Test
    void goingOutOfServiceDuringTheHoldEndsItAsAFaultAndOpensTheEntry() {
        LaneSim s = inspecting();
        s.until("verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        s.machine.setOutOfService(s.now, Status.OUT_OF_SERVICE, "unstaffed");
        s.tick();
        assertEquals(List.of(TxOutcome.FAULT), s.outcomes());
        s.tick(2 * s.timings.doorTicks() + 10);
        assertTrue(s.entry.passable(), "somebody is inside: the entry opens");
        assertTrue(s.exit.solid());
    }

    @Test
    void aSecondPassengerCannotJoinOrHijackAnInspection() {
        LaneSim s = inspecting();
        UUID other = UUID.randomUUID();
        s.foreignOccupants = 1;
        assertEquals(ScanResult.Kind.BUSY, s.scanAs(other, UUID.randomUUID()).kind());
        assertEquals(s.player, s.machine.playerId());
        assertEquals(s.passport, s.machine.passportId());
    }

    @Test
    void timingsCannotBeChangedUnderARunningTransactionButApplyOnceIdle() {
        LaneSim s = inspecting();
        GateTimings before = s.machine.timings();
        s.machine.setTimings(GateTimings.defaults());
        assertEquals(before, s.machine.timings(), "the rules of a decision in flight do not change");
        s.until("finished", 400, () -> s.machine.phase() == GatePhase.EXIT_OPEN);
        s.moveTo(Zone.EXIT_SIDE);
        s.untilPhase(GatePhase.IDLE);
        s.machine.setTimings(GateTimings.defaults());
        assertEquals(0, s.machine.timings().releaseDelayTicks());
    }

    @Test
    void anAutomatedGateNeverHoldsAnything() {
        LaneSim s = LaneSim.chamberScan();
        s.until("entry open at rest", 60, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.scan();
        for (int i = 0; i < 200 && s.machine.phase() == GatePhase.PROCESSING; i++) {
            assertTrue(s.machine.pendingVerdict().isEmpty());
            s.tick();
        }
        assertEquals(0, GateTimings.defaults().releaseDelayTicks());
    }
}
