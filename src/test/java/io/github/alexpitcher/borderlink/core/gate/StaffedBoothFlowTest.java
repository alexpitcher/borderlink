package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.geometry.Zone;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A staffed booth (ADR 0013) is an entry-scan lane whose entry stays shut while an officer inspects the passport, so the first half of this
 * file pins that sequence: nothing opens early, the approval is looked at again when the officer is done, and every interruption ends the
 * way it does at an automated gate. The second half pins the machine's general release hold (a chamber-scan lane that waits after deciding).
 */
class StaffedBoothFlowTest {

    private static final BoothTimings BOOTH = new BoothTimings(8, 30, 6, 10);

    private static LaneSim holding() {
        return LaneSim.chamberScan(GateTimings.defaults().staffed(BOOTH.processingTicks(), BOOTH.releaseDelayTicks()));
    }

    private static LaneSim desk() {
        return new LaneSim(BOOTH.applyTo(GateTimings.defaults()));
    }

    /** The passenger has presented the passport to the officer; the entry is still shut. */
    private static LaneSim atTheDesk() {
        LaneSim s = desk();
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        return s;
    }

    @Test
    void theEntryOpensOnlyWhenTheOfficerIsDone() {
        LaneSim s = atTheDesk();
        long start = s.now;
        assertEquals(GatePhase.ADMITTING, s.machine.phase());
        assertTrue(s.machine.verifying());
        assertEquals(Status.CHECKING, s.machine.statusKey());
        assertEquals(DoorTarget.CLOSED, s.machine.entryTarget());
        assertTrue(s.machine.pendingVerdict().isEmpty(), "the officer has not read the passport yet");
        while (s.now - start < BOOTH.totalTicks() - 1) {
            s.tick();
            assertTrue(s.machine.verifying(), "still with the officer at +" + (s.now - start));
            assertEquals(s.now - start > BOOTH.processingTicks(), s.machine.pendingVerdict().isPresent(), "the verdict is reached when handover and inspection are over, at +" + (s.now - start));
            assertTrue(s.entry.solid() && s.exit.solid(), "no door moves while the officer works");
        }
        s.tick(2);
        assertFalse(s.machine.verifying());
        assertEquals(DoorTarget.OPEN, s.machine.entryTarget());
        assertEquals(Status.PLEASE_ENTER, s.machine.statusKey());
        s.until("entry open", 50, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.PROCESSING);
        long checking = s.now;
        s.untilPhase(GatePhase.OPENING_EXIT);
        assertEquals(BoothTimings.CHAMBER_CHECK_TICKS, s.now - checking, "after a person has seen the passport the chamber only runs a short check");
        s.until("exit open", 50, s.exit::passable);
        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.COMPLETED), s.outcomes());
    }

    @Test
    void aRefusalIsImmediateAndTheDoorsNeverMove() {
        LaneSim s = desk();
        s.readerOk = false;
        assertEquals(ScanResult.Kind.REFUSED, s.scan().kind());
        assertFalse(s.machine.verifying());
        assertEquals(GatePhase.IDLE, s.machine.phase());
        s.tick(40);
        assertTrue(s.entry.solid() && s.exit.solid());
    }

    @Test
    void anApprovalThatLapsesWhileTheOfficerStampsKeepsTheEntryShut() {
        LaneSim s = atTheDesk();
        s.until("approved and being stamped", 200, () -> s.machine.pendingVerdict().isPresent());
        assertEquals(Boolean.TRUE, s.machine.pendingVerdict().orElseThrow());
        s.readerOk = false;   // revoked while the passport is being stamped
        s.readerDenial = io.github.alexpitcher.borderlink.core.policy.DenialReason.DOCUMENT_REVOKED;
        s.until("the officer is done", 200, () -> !s.machine.verifying());
        assertEquals(GatePhase.IDLE, s.machine.phase(), "the lane did not admit a passenger whose approval no longer holds");
        assertEquals(io.github.alexpitcher.borderlink.core.policy.DenialReason.DOCUMENT_REVOKED.translationKey(), s.machine.statusKey());
        s.tick(40);
        assertTrue(s.entry.solid() && s.exit.solid());
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
        assertTrue(s.effects(Effect.Notify.class).stream().anyMatch(Effect.Notify::refusal));
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void anApprovalRevokedBeforeTheOfficerReachesAVerdictIsStampedRefusedAndTheEntryStaysShut() {
        LaneSim s = atTheDesk();
        s.tick(BOOTH.processingTicks() / 2);
        s.readerOk = false;
        s.until("the verdict", 200, () -> s.machine.pendingVerdict().isPresent());
        assertEquals(Boolean.FALSE, s.machine.pendingVerdict().orElseThrow(), "the officer stamps what the lane decided");
        assertTrue(s.entry.solid(), "refused, but the passport has not been handed back yet");
        s.until("the officer is done", 200, () -> !s.machine.verifying());
        assertEquals(GatePhase.IDLE, s.machine.phase());
        s.tick(40);
        assertTrue(s.entry.solid() && s.exit.solid());
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
    }

    @Test
    void aPassengerWhoWalksAwayWhileStillOnlineEndsTheInspectionAndNothingOpens() {
        LaneSim s = atTheDesk();
        s.tick(10);
        assertTrue(s.playerOnline, "still online: this is walking away, not disconnecting");
        s.machine.passengerLeft(s.now);   // the adapter's call when the passenger is seen far from the desk
        s.tick();
        assertFalse(s.machine.verifying());
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
        assertEquals("walked_away", s.effects(Effect.TransactionEnded.class).get(0).detail());
        s.tick(BOOTH.totalTicks() + 40);
        assertTrue(s.entry.solid() && s.exit.solid(), "the entry never opens for someone who walked away");
        // and it is a no-op at any other time
        LaneSim t = desk();
        t.machine.passengerLeft(t.now);
        t.tick();
        assertTrue(t.outcomes().isEmpty());
    }

    @Test
    void walkingAwayFromTheDeskEndsTheAttemptWithNothingOpened() {
        LaneSim s = atTheDesk();
        s.tick(10);
        s.playerOnline = false;
        s.tick(2);
        assertEquals(List.of(TxOutcome.DISCONNECTED), s.outcomes());
        assertFalse(s.machine.verifying());
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.entry.solid() && s.exit.solid());
    }

    @Test
    void somebodyInTheChamberDuringTheInspectionGetsTheEntryOpenedForThem() {
        LaneSim s = atTheDesk();
        s.tick(5);
        s.foreignOccupants = 1;   // came in by the exit side, or fell in
        s.tick(2);
        assertEquals(List.of(TxOutcome.FAULT), s.outcomes());
        assertEquals(DoorTarget.OPEN, s.machine.entryTarget(), "nobody is ever shut in");
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void aRestartDuringTheInspectionInterruptsItAndOpensNothingForThePassenger() {
        LaneSim s = atTheDesk();
        s.tick(20);
        s.restart();
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
        assertFalse(s.machine.verifying());
        s.tick(200);
        assertTrue(s.exit.solid());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void anEmergencyOrAClosureDuringTheInspectionEndsItSafely() {
        LaneSim e = atTheDesk();
        e.tick(10);
        e.machine.setEmergency(e.now, true);
        assertFalse(e.machine.verifying());
        e.tick(2 * e.timings.doorTicks() + 10);
        assertEquals(List.of(TxOutcome.RESET), e.outcomes());
        assertTrue(e.entry.passable() && e.exit.passable());

        LaneSim o = atTheDesk();
        o.tick(10);
        o.machine.setOutOfService(o.now, Status.UNSTAFFED, "unstaffed");
        o.tick();
        assertFalse(o.machine.verifying());
        assertEquals(List.of(TxOutcome.FAULT), o.outcomes());
        o.tick(60);
        assertTrue(o.entry.solid() && o.exit.solid(), "nobody was inside: the doors stay shut");
    }

    @Test
    void aSecondPassengerCannotJoinAnInspection() {
        LaneSim s = atTheDesk();
        assertEquals(ScanResult.Kind.BUSY, s.scanAs(UUID.randomUUID(), UUID.randomUUID()).kind());
        assertEquals(s.player, s.machine.playerId());
    }

    @Test
    void aPassengerWhoDoesNotWalkInAfterTheInspectionTimesOutAsAtAnyEntryGate() {
        LaneSim s = atTheDesk();
        s.until("admitted", BOOTH.totalTicks() + 5, () -> !s.machine.verifying());
        s.until("timed out", s.timings.admitTimeoutTicks() + 40, () -> s.machine.phase() != GatePhase.ADMITTING);
        assertEquals(List.of(TxOutcome.TIMED_OUT), s.outcomes());
    }

    // ------------------------------------------------------------------ the general release hold

    /** The passenger stands in the closed chamber and has presented the passport; the inspection has started. */
    private static LaneSim inspecting() {
        LaneSim s = holding();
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
