package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GateMachineTest {

    // -------------------------------------------------------------- happy path

    @Test
    void approvedPassengerWalksThroughAndCrossingIsRecordedOnlyAfterExit() {
        LaneSim s = new LaneSim();
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        assertEquals(GatePhase.ADMITTING, s.machine.phase());
        s.until("entry open", 50, s.entry::passable);
        assertTrue(s.exit.solid(), "exit stays shut while admitting");

        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.PROCESSING);
        assertTrue(s.entry.solid() && s.exit.solid(), "both doors shut during checks");
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());

        s.untilPhase(GatePhase.EXIT_OPEN);
        assertTrue(s.exit.passable());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty(), "approval alone is not a crossing");

        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing recorded", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.untilPhase(GatePhase.IDLE);
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
        assertEquals(List.of(TxOutcome.COMPLETED), s.outcomes());
        assertTrue(s.entry.solid() && s.exit.solid(), "lane resets with both doors closed");
        assertEquals(Status.READY, s.machine.statusKey());
    }

    @Test
    void phaseOrderIsExactlyAsDocumented() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.moveTo(Zone.EXIT_SIDE);
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(GatePhase.IDLE, GatePhase.ADMITTING, GatePhase.SECURING, GatePhase.PROCESSING,
                GatePhase.OPENING_EXIT, GatePhase.EXIT_OPEN, GatePhase.RESETTING, GatePhase.IDLE),
                prependIdle(s));
    }

    private static List<GatePhase> prependIdle(LaneSim s) {
        // phaseHistory only records changes after the first tick, so IDLE at start is implicit.
        List<GatePhase> out = new java.util.ArrayList<>();
        out.add(GatePhase.IDLE);
        out.addAll(s.phaseHistory);
        return out;
    }

    @Test
    void briefTouchOfExitSideIsNotACrossing() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.moveTo(Zone.EXIT_SIDE);
        s.tick(s.timings.exitDwellTicks() - 2);
        s.moveTo(Zone.CHAMBER);
        s.tick(5);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    // -------------------------------------------------------------- refusal

    @Test
    void readerRefusalAdmitsNobodyAndShowsReasonThenResets() {
        LaneSim s = new LaneSim();
        s.readerOk = false;
        ScanResult r = s.scan();
        assertEquals(ScanResult.Kind.REFUSED, r.kind());
        assertEquals(DenialReason.DOCUMENT_EXPIRED, r.refusal().reason());
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertTrue(s.entry.solid(), "no door opens for an invalid scan");
        assertEquals(DenialReason.DOCUMENT_EXPIRED.translationKey(), s.machine.statusKey());
        s.tick(s.timings.displayHoldTicks() + 2);
        assertEquals(Status.READY, s.machine.statusKey(), "refusal message clears itself");
        assertTrue(s.effects(Effect.Notify.class).stream().anyMatch(Effect.Notify::refusal));
    }

    @Test
    void chamberRefusalReopensEntryAndNeverOpensExit() {
        LaneSim s = new LaneSim();
        s.chamberOk = false;
        s.admitAndEnter();
        s.untilPhase(GatePhase.RETURN_OPEN);
        assertTrue(s.entry.passable());
        assertTrue(s.exit.solid(), "refused passenger can never reach the exit");
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED.translationKey(), s.machine.statusKey());
        assertEquals(List.of("Borealis"), s.machine.statusArgs());

        // Passenger lingers: door must not close on them.
        s.tick(100);
        assertEquals(GatePhase.RETURN_OPEN, s.machine.phase());
        assertTrue(s.entry.passable());

        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void revocationDuringProcessingIsHonouredAtTheFinalCheck() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.chamberOk = false; // revoked after the reader accepted it
        s.chamberDenial = DenialReason.DOCUMENT_REVOKED;
        s.untilPhase(GatePhase.RETURN_OPEN);
        assertEquals(DenialReason.DOCUMENT_REVOKED.translationKey(), s.machine.statusKey());
        assertTrue(s.exit.solid());
    }

    // -------------------------------------------------------------- concurrency / repeat scans

    @Test
    void secondPassengerCannotHijackOrDisturbAnActiveLane() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        GateMachine.Snapshot before = s.machine.snapshot();
        ScanResult r = s.scanAs(UUID.randomUUID(), UUID.randomUUID());
        assertEquals(ScanResult.Kind.BUSY, r.kind());
        assertEquals(before, s.machine.snapshot(), "a rejected concurrent scan changes nothing");
    }

    @Test
    void repeatScanByTheSamePlayerIsIdempotent() {
        LaneSim s = new LaneSim();
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        UUID tx = s.machine.txId();
        assertEquals(ScanResult.Kind.IN_PROGRESS, s.scan().kind());
        assertEquals(ScanResult.Kind.IN_PROGRESS, s.scan().kind());
        assertEquals(tx, s.machine.txId());
        assertEquals(1, s.effects(Effect.PlayCue.class).stream().filter(c -> c.cue() == Effect.Cue.SCAN_ACCEPTED).count());
    }

    @Test
    void scanIsBusyWhileSomeoneStandsInTheChamber() {
        LaneSim s = new LaneSim();
        s.foreignOccupants = 1;
        assertEquals(ScanResult.Kind.BUSY, s.scan().kind());
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertTrue(s.entry.solid());
    }

    @Test
    void secondEntityInsideBlocksClosingUntilAlone() {
        LaneSim s = new LaneSim();
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        s.until("entry open", 50, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.foreignOccupants = 1; // e.g. a friend squeezed in
        s.tick(40);
        assertEquals(GatePhase.ADMITTING, s.machine.phase(), "not alone, so no closing and no processing");
        assertEquals(Status.ONE_AT_A_TIME, s.machine.statusKey());
        s.foreignOccupants = 0;
        s.untilPhase(GatePhase.PROCESSING);
    }

    @Test
    void persistentSecondOccupantTimesOutIntoSafeReturn() {
        LaneSim s = new LaneSim();
        s.scan();
        s.until("entry open", 50, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.foreignOccupants = 1;
        s.untilPhase(GatePhase.RETURN_OPEN);
        assertTrue(s.entry.passable());
        assertEquals(List.of(TxOutcome.TIMED_OUT), s.outcomes());
        s.foreignOccupants = 0;
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
    }

    // -------------------------------------------------------------- timeouts and absence

    @Test
    void noShowTimesOutAndClosesAgain() {
        LaneSim s = new LaneSim();
        s.scan();
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.TIMED_OUT), s.outcomes());
        assertTrue(s.entry.solid());
    }

    @Test
    void disconnectWhileAdmittingClosesEntryOnceClear() {
        LaneSim s = new LaneSim();
        s.scan();
        s.playerOnline = false;
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.DISCONNECTED), s.outcomes());
    }

    @Test
    void disconnectDuringProcessingEndsTransactionWithoutCrossing() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.playerOnline = false;
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.DISCONNECTED), s.outcomes());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void relogInsideAClosedChamberIsRescuedByEgress() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.playerOnline = false;
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.entry.solid() && s.exit.solid(), "lane is sealed and idle");

        // Player logs back in where they logged out: inside, with both doors closed.
        s.playerOnline = true;
        s.placePlayer(Zone.CHAMBER);
        s.until("entry opens for egress", 100, s.entry::passable);
        assertTrue(s.exit.solid(), "egress never opens the exit");
        assertEquals(Status.PLEASE_EXIT_ENTRANCE, s.machine.statusKey());
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void disconnectAfterApprovalButBeforeExitDoesNotRecordACrossing() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.playerOnline = false;
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
        assertEquals(List.of(TxOutcome.DISCONNECTED), s.outcomes());
        assertTrue(s.exit.solid());
    }

    @Test
    void retreatingFromAnOpenExitIsNotACrossingAndIsRecoveredSafely() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        // Approved but the passenger just stands there until the exit window expires.
        s.untilPhase(GatePhase.RESETTING);
        assertEquals(List.of(TxOutcome.TIMED_OUT), s.outcomes());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
        // Exit closes behind a still-inside passenger; they must get the entry side to leave.
        s.until("entry opens for egress", 200, s.entry::passable);
        assertTrue(s.exit.solid());
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
    }

    // -------------------------------------------------------------- obstruction

    @Test
    void entryDoesNotCloseOnSomeoneStandingInItsCell() {
        LaneSim s = new LaneSim();
        s.scan();
        s.until("entry open", 50, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.entryBlocked = true; // queue-jumper in the door cell
        s.tick(60);
        assertEquals(GatePhase.ADMITTING, s.machine.phase());
        assertTrue(s.entry.passable(), "door stays open");
        s.entryBlocked = false;
        s.untilPhase(GatePhase.PROCESSING);
    }

    @Test
    void exitDoesNotCloseOnSomeoneStandingInItsCellAfterCrossing() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.moveTo(Zone.EXIT_SIDE);
        s.exitBlocked = true;
        s.until("crossing", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.tick(40);
        assertEquals(GatePhase.EXIT_OPEN, s.machine.phase());
        assertTrue(s.exit.passable());
        s.exitBlocked = false;
        s.untilPhase(GatePhase.IDLE);
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
    }

    @Test
    void returnDoorDoesNotCloseWhileCellOrChamberOccupied() {
        LaneSim s = new LaneSim();
        s.chamberOk = false;
        s.admitAndEnter();
        s.untilPhase(GatePhase.RETURN_OPEN);
        s.moveTo(Zone.OTHER);
        s.entryBlocked = true;
        s.tick(80);
        assertEquals(GatePhase.RETURN_OPEN, s.machine.phase());
        s.entryBlocked = false;
        s.untilPhase(GatePhase.IDLE);
    }

    // -------------------------------------------------------------- restart recovery

    @Test
    void restartMidProcessingReopensEntryAndDoesNotCross() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.restart();
        assertEquals(GatePhase.OPENING_RETURN, s.machine.phase());
        assertEquals(DoorTarget.OPEN, s.machine.entryTarget());
        assertEquals(DoorTarget.CLOSED, s.machine.exitTarget());
        s.until("entry passable", 100, s.entry::passable);
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void restartWhileExitOpenBeforeCrossingIsSafe() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.restart();
        assertEquals(GatePhase.OPENING_RETURN, s.machine.phase());
        assertEquals(DoorTarget.CLOSED, s.machine.exitTarget(), "an unconfirmed approval does not survive a restart");
        s.until("entry open", 100, s.entry::passable);
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
    }

    @Test
    void restartAfterCrossingNeverRecordsTwice() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.EXIT_OPEN);
        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.restart();
        s.untilPhase(GatePhase.IDLE);
        s.restart();
        s.tick(50);
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
    }

    @Test
    void restartWhileAdmittingKeepsEntryOpenAndWaitsForClear() {
        LaneSim s = new LaneSim();
        s.scan();
        s.until("entry open", 50, s.entry::passable);
        s.restart();
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
    }

    @Test
    void snapshotRoundTripIsLossless() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        GateMachine.Snapshot snap = s.machine.snapshot();
        GateMachine copy = GateMachine.restore(snap, s.timings, (a, b, c) -> null);
        assertEquals(snap, copy.snapshot());
    }

    @Test
    void recoverIsIdempotent() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.restart();
        GateMachine.Snapshot once = s.machine.snapshot();
        s.machine.recover(s.now);
        assertEquals(once.phase(), s.machine.snapshot().phase());
        assertEquals(1, s.outcomes().size());
    }

    // -------------------------------------------------------------- operator controls

    @Test
    void emergencyOpensBothDoorsAndReleaseWalksEveryoneBackOut() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.machine.setEmergency(s.now, true);
        s.until("both open", 100, () -> s.entry.passable() && s.exit.passable());
        assertEquals(GatePhase.EMERGENCY, s.machine.phase());
        assertEquals(List.of(TxOutcome.RESET), s.outcomes());
        s.tick(500);
        assertEquals(GatePhase.EMERGENCY, s.machine.phase(), "emergency holds until released");
        s.machine.setEmergency(s.now, false);
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void adminResetNeverClosesOnAnOccupant() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.machine.adminReset(s.now);
        s.until("entry open", 100, s.entry::passable);
        s.tick(200);
        assertTrue(s.entry.passable(), "stays open while the passenger is still inside");
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertEquals(List.of(TxOutcome.RESET), s.outcomes());
    }

    @Test
    void outOfServiceKeepsDoorsShutButStillLetsAnOccupantOut() {
        LaneSim s = new LaneSim();
        s.machine.setOutOfService(s.now);
        assertEquals(ScanResult.Kind.OUT_OF_SERVICE, s.scan().kind());
        s.tick(20);
        assertTrue(s.entry.solid() && s.exit.solid());
        s.placePlayer(Zone.CHAMBER); // someone is inside when the lane faults
        s.until("entry opens", 50, s.entry::passable);
        s.placePlayer(Zone.OTHER);
        s.until("entry closes again", 50, s.entry::solid);
        s.machine.clearOutOfService(s.now);
        assertEquals(GatePhase.IDLE, s.machine.phase());
    }

    @Test
    void faultMidTransactionEndsItAndStillAllowsEgress() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.machine.setOutOfService(s.now);
        s.tick(); // effects are drained by the adapter on its next tick
        assertEquals(List.of(TxOutcome.FAULT), s.outcomes());
        s.until("entry opens", 50, s.entry::passable);
        assertTrue(s.exit.solid());
    }

    @Test
    void timingsRejectNonsense() {
        assertThrows(IllegalArgumentException.class, () -> new GateTimings(5, 1, 1, 1, 1, 20, 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new GateTimings(200, 0, 1, 1, 1, 20, 1, 1, 0));
    }

    // -------------------------------------------------------------- door confirmation (not just elapsed time)

    @Test
    void lateDoorBlocksHoldTheMachineUntilTheDoorsActuallyReportSettled() {
        LaneSim s = new LaneSim();
        s.doorLag = 30; // block ticks arrive 30 ticks after the nominal door time
        s.scan();
        s.until("entry open", 200, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.SECURING);
        // Past the nominal door time, but the entry has not confirmed closed: no checks may start behind an open entry.
        for (int i = 0; i < s.timings.doorTicks() + 10; i++) {
            s.tick();
            if (s.machine.phase() == GatePhase.PROCESSING) assertTrue(s.entry.solid(), "processing began with the entry door not closed");
        }
        s.untilPhase(GatePhase.EXIT_OPEN);
        assertTrue(s.exit.passable(), "EXIT_OPEN must mean the exit door really is open");
    }

    @Test
    void exitPhaseNeverClaimsOpenWhileTheExitDoorIsStillMoving() {
        LaneSim s = new LaneSim();
        s.doorLag = 20;
        s.scan();
        s.until("entry open", 200, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        for (int i = 0; i < 2_000 && s.machine.phase() != GatePhase.IDLE; i++) {
            s.tick();
            if (s.machine.phase() == GatePhase.EXIT_OPEN) assertTrue(s.exit.passable(), "EXIT_OPEN while the exit door is not open");
            if (s.machine.phase() == GatePhase.EXIT_OPEN && s.playerZone == Zone.CHAMBER) s.moveTo(Zone.EXIT_SIDE);
        }
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
    }

    @Test
    void aDoorThatNeverSettlesFailsSafeIntoTheReturnPathInsteadOfHanging() {
        LaneSim s = new LaneSim();
        s.scan();
        s.until("entry open", 200, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.untilPhase(GatePhase.SECURING);
        s.doorLag = Integer.MAX_VALUE; // the entry never reports closed
        s.until("fault is recovered", 2 * (s.timings.doorTicks() + GateMachine.DOOR_SETTLE_GRACE_TICKS) + 50,
                () -> s.machine.phase() == GatePhase.OPENING_RETURN || s.machine.phase() == GatePhase.RETURN_OPEN);
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty(), "no crossing may be recorded");
        assertTrue(s.outcomes().contains(TxOutcome.FAULT));
        assertNotEquals(GatePhase.EXIT_OPEN, s.machine.phase());
    }

    // -------------------------------------------------------------- facts the border register is built from

    @Test
    void aReaderRefusalCarriesItsAttemptIdAndReasonAndStartsNoTransaction() {
        LaneSim s = new LaneSim();
        s.readerOk = false;
        s.scan();
        var refused = s.effects(Effect.ScanRefused.class);
        assertEquals(1, refused.size());
        assertEquals(DenialReason.DOCUMENT_EXPIRED, refused.get(0).reason());
        assertNotNull(refused.get(0).attemptId());
        assertTrue(s.effects(Effect.TransactionEnded.class).isEmpty(), "nothing started, so nothing ended");
    }

    @Test
    void aChamberRefusalNamesItsReasonOnTheEndedTransaction() {
        LaneSim s = new LaneSim();
        s.chamberOk = false;
        s.admitAndEnter();
        s.untilPhase(GatePhase.RETURN_OPEN);
        var ended = s.effects(Effect.TransactionEnded.class);
        assertEquals(1, ended.size());
        assertEquals(TxOutcome.REFUSED, ended.get(0).outcome());
        assertEquals("entry_not_permitted", ended.get(0).detail());
    }

    @Test
    void notSteppingInIsAbandonmentWithItsOwnDetail() {
        LaneSim s = new LaneSim();
        s.scan();
        s.until("timed out", 5_000, () -> !s.effects(Effect.TransactionEnded.class).isEmpty());
        var ended = s.effects(Effect.TransactionEnded.class).get(0);
        assertEquals(TxOutcome.TIMED_OUT, ended.outcome());
        assertEquals("did_not_enter", ended.detail());
    }

    @Test
    void closingTheGateMidAttemptRecordsTheStatedReasonAndShowsTheStatedMessage() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.machine.setOutOfService(1_000L, Status.CLOSED_BY_ADMIN, "closed_by_admin");
        s.tick();
        var ended = s.effects(Effect.TransactionEnded.class).get(0);
        assertEquals(TxOutcome.FAULT, ended.outcome());
        assertEquals("closed_by_admin", ended.detail());
        assertEquals(Status.CLOSED_BY_ADMIN, s.machine.statusKey());
        assertEquals(GatePhase.OUT_OF_SERVICE, s.machine.phase());
    }

    @Test
    void anAdminResetIsRecordedAsSuch() {
        LaneSim s = new LaneSim();
        s.admitAndEnter();
        s.untilPhase(GatePhase.PROCESSING);
        s.machine.adminReset(1_000L);
        s.tick();
        assertEquals("admin_reset", s.effects(Effect.TransactionEnded.class).get(0).detail());
    }
}
