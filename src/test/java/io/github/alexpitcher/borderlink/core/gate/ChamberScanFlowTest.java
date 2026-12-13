package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The sequence for a gate whose reader stands inside the chamber, beside the exit line. */
class ChamberScanFlowTest {

    private static void walkIn(LaneSim s) {
        s.until("entry open at rest", 60, s.entry::passable);
        assertTrue(s.exit.solid(), "the exit never opens at rest");
        s.moveTo(Zone.CHAMBER);
    }

    @Test
    void restsWithTheEntryOpenAndTheExitClosed() {
        LaneSim s = LaneSim.chamberScan();
        s.tick(40);
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertTrue(s.entry.passable() && s.exit.solid());
    }

    @Test
    void fullSequenceFirstGateClosesThenScanThenExitOpens() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.SECURING);
        assertEquals(Status.CLOSING, s.machine.statusKey());
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        assertTrue(s.entry.solid() && s.exit.solid(), "the first gate has closed behind the passenger; the exit is still closed");
        assertEquals(Status.PRESENT_PASSPORT, s.machine.statusKey());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());

        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
        assertEquals(GatePhase.PROCESSING, s.machine.phase());
        s.untilPhase(GatePhase.EXIT_OPEN);
        assertTrue(s.exit.passable() && s.entry.solid());
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty(), "approval alone is not a crossing");

        s.moveTo(Zone.EXIT_SIDE);
        s.until("crossing recorded", 50, () -> !s.effects(Effect.RecordCrossing.class).isEmpty());
        s.untilPhase(GatePhase.IDLE);
        s.until("entry reopened for the next passenger", 60, s.entry::passable);
        assertTrue(s.exit.solid());
        assertEquals(List.of(TxOutcome.COMPLETED), s.outcomes());
        assertEquals(1, s.effects(Effect.RecordCrossing.class).size());
    }

    @Test
    void refusedInsideReopensTheEntranceAndNeverOpensTheExit() {
        LaneSim s = LaneSim.chamberScan();
        s.chamberOk = false;
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());   // the document is fine; the destination refuses after the check
        s.until("refusal reopens the entry", 400, () -> s.machine.phase() == GatePhase.RETURN_OPEN);
        assertTrue(s.entry.passable(), "the entrance reopens for a safe return");
        assertTrue(s.exit.solid());
        assertEquals(List.of(TxOutcome.REFUSED), s.outcomes());
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
        assertTrue(s.entry.passable() && s.exit.solid(), "back at rest without the entry having to close and reopen");
        assertTrue(s.effects(Effect.RecordCrossing.class).isEmpty());
    }

    @Test
    void documentRefusedAtTheReaderAlsoSendsThemBackOut() {
        LaneSim s = LaneSim.chamberScan();
        s.readerOk = false;
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        ScanResult r = s.scan();
        assertEquals(ScanResult.Kind.REFUSED, r.kind());
        assertEquals(DenialReason.DOCUMENT_EXPIRED, r.refusal().reason());
        assertEquals(1, s.effects(Effect.ScanRefused.class).size(), "recorded like a refusal at an entry reader");
        s.until("entrance reopens", 100, s.entry::passable);
        assertTrue(s.exit.solid());
        assertFalse(s.machine.hasActiveTransaction());
    }

    @Test
    void readerOnlyWorksFromInsideAfterTheEntryClosed() {
        LaneSim s = LaneSim.chamberScan();
        s.tick(40);
        assertEquals(ScanResult.Kind.NOT_IN_CHAMBER, s.scan().kind(), "a passenger still outside cannot scan");
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertFalse(s.machine.hasActiveTransaction());
        s.moveTo(Zone.CHAMBER);
        assertEquals(ScanResult.Kind.NOT_READY, s.scan().kind(), "the entrance has not closed yet");
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.moveTo(Zone.CHAMBER);
        s.playerZone = Zone.CHAMBER;
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
    }

    @Test
    void scanFromTheOtherSideOfTheExitDoesNothing() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.placePlayer(Zone.EXIT_SIDE);
        assertEquals(ScanResult.Kind.NOT_IN_CHAMBER, s.scan().kind());
        assertEquals(GatePhase.AWAITING_PASSPORT, s.machine.phase());
    }

    @Test
    void nobodyIsLeftWaitingForeverBehindTheClosedEntry() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.until("timeout reopens the entrance", 2_000, () -> s.machine.phase() == GatePhase.OPENING_RETURN || s.machine.phase() == GatePhase.RETURN_OPEN);
        s.until("entry open", 100, s.entry::passable);
        assertEquals(Status.TIMED_OUT, s.machine.statusKey());
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
    }

    @Test
    void aSecondPersonStopsTheEntryFromClosingAndOneAtATimeIsShown() {
        LaneSim s = LaneSim.chamberScan();
        s.until("open", 60, s.entry::passable);
        s.moveTo(Zone.CHAMBER);
        s.foreignOccupants = 1;
        s.tick(60);
        assertEquals(GatePhase.IDLE, s.machine.phase(), "two people: the entrance stays open");
        assertTrue(s.entry.passable());
        assertEquals(Status.ONE_AT_A_TIME, s.machine.statusKey());
        s.foreignOccupants = 0;
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
    }

    @Test
    void aMobAloneDoesNotCloseTheEntranceOnItself() {
        LaneSim s = LaneSim.chamberScan();
        s.until("open", 60, s.entry::passable);
        s.playerZone = Zone.OTHER;
        s.foreignOccupants = 1;
        s.foreignMobs = 1;
        s.tick(80);
        assertEquals(GatePhase.IDLE, s.machine.phase());
        assertTrue(s.entry.passable());
    }

    @Test
    void aLateJoinerWhileAwaitingBlocksTheScanAndIsReportedBusy() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.foreignOccupants = 1;
        assertEquals(ScanResult.Kind.BUSY, s.scan().kind());
        s.tick(2);
        assertEquals(Status.ONE_AT_A_TIME, s.machine.statusKey());
        s.foreignOccupants = 0;
        s.tick(2);
        assertEquals(Status.PRESENT_PASSPORT, s.machine.statusKey());
    }

    @Test
    void emergencyOpensBothAndReleasesThroughTheEntrance() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.machine.setEmergency(s.now, true);
        s.until("both open", 60, () -> s.entry.passable() && s.exit.passable());
        s.machine.setEmergency(s.now, false);
        s.until("entry open for the walk back", 100, () -> s.machine.phase() == GatePhase.RETURN_OPEN);
        assertTrue(s.entry.passable());
    }

    @Test
    void adminResetWhileAwaitingReleasesThroughTheEntrance() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.machine.adminReset(s.now);
        s.until("entry open", 100, s.entry::passable);
        assertTrue(s.exit.solid());
    }

    @Test
    void closedByAdministratorWhileAwaitingOpensTheEntryForWhoeverIsInside() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.machine.setOutOfService(s.now, Status.CLOSED_BY_ADMIN, "closed_by_admin");
        s.until("entry open", 100, s.entry::passable);
        assertTrue(s.exit.solid());
    }

    @Test
    void restartWhileAwaitingReopensTheEntry() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.restart();
        s.until("entry open", 100, s.entry::passable);
        assertTrue(s.exit.solid());
        s.moveTo(Zone.OTHER);
        s.untilPhase(GatePhase.IDLE);
    }

    @Test
    void restartDuringTheCheckInterruptsAndReopensTheEntry() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.AWAITING_PASSPORT);
        s.scan();
        s.restart();
        s.until("entry open", 100, s.entry::passable);
        assertTrue(s.exit.solid());
        assertEquals(List.of(TxOutcome.INTERRUPTED), s.outcomes());
    }

    @Test
    void walkingBackOutWhileTheEntryClosesLeavesAnOpenIdleLane() {
        LaneSim s = LaneSim.chamberScan();
        walkIn(s);
        s.untilPhase(GatePhase.SECURING);
        s.playerZone = Zone.OTHER;   // gone before the entry confirmed closed
        s.tick(60);
        s.until("rest", 300, () -> s.machine.phase() == GatePhase.IDLE);
        s.until("entry open", 60, s.entry::passable);
        assertTrue(s.exit.solid());
    }

    @Test
    void theOriginalFlowIsUnchangedByTheNewOne() {
        LaneSim s = new LaneSim();
        assertEquals(GateFlow.ENTRY_SCAN, s.machine.flow());
        s.tick(40);
        assertTrue(s.entry.solid() && s.exit.solid(), "an entry-scan lane still rests closed");
        assertEquals(ScanResult.Kind.ACCEPTED, s.scan().kind());
    }

    @Test
    void aLaneWhoseReaderWasMovedFromChamberToEntryScanClosesItsOpenEntry() {
        LaneSim s = LaneSim.chamberScan();
        s.tick(40);
        assertTrue(s.entry.passable());
        s.machine.setFlow(GateFlow.ENTRY_SCAN);
        s.tick(40);
        assertTrue(s.entry.solid() && s.exit.solid());
    }
}
