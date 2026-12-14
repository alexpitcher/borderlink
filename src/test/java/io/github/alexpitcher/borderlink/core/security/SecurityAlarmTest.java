package io.github.alexpitcher.borderlink.core.security;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SecurityAlarmTest {

    private static final AlarmBoard.Timing T = new AlarmBoard.Timing(120, 200);
    private static final SecurityAlarm.Kind HM = SecurityAlarm.Kind.HOLDER_MISMATCH;

    @Test
    void onlyHolderMismatchRevokedAndBlacklistedDocumentsAreSecurityMatters() {
        assertEquals(SecurityAlarm.Kind.HOLDER_MISMATCH, SecurityAlarm.classify(DenialReason.WRONG_HOLDER).orElseThrow());
        assertEquals(SecurityAlarm.Kind.REVOKED_DOCUMENT, SecurityAlarm.classify(DenialReason.DOCUMENT_REVOKED).orElseThrow());
        assertEquals(SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, SecurityAlarm.classify(DenialReason.DOCUMENT_BLACKLISTED).orElseThrow());
        for (DenialReason r : DenialReason.values()) {
            if (r == DenialReason.WRONG_HOLDER || r == DenialReason.DOCUMENT_REVOKED || r == DenialReason.DOCUMENT_BLACKLISTED) continue;
            assertTrue(SecurityAlarm.classify(r).isEmpty(), r + " is an ordinary refusal and must not raise the alarm");
        }
        assertTrue(SecurityAlarm.classify((DenialReason) null).isEmpty());
    }

    @Test
    void ledgerReasonKeysClassifyTheSameWay() {
        assertEquals(SecurityAlarm.Kind.HOLDER_MISMATCH, SecurityAlarm.classify("wrong_holder").orElseThrow());
        assertEquals(SecurityAlarm.Kind.REVOKED_DOCUMENT, SecurityAlarm.classify("document_revoked").orElseThrow());
        assertEquals(SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, SecurityAlarm.classify("document_blacklisted").orElseThrow());
        assertTrue(SecurityAlarm.classify("document_expired").isEmpty());
        assertTrue(SecurityAlarm.classify("server_restart").isEmpty());
        assertTrue(SecurityAlarm.classify("").isEmpty());
        assertTrue(SecurityAlarm.classify((String) null).isEmpty());
    }

    private static BorderEvent event(Outcome o, String reason) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.ENTRY, o, reason, UUID.randomUUID(), "P", UUID.randomUUID(), "S", "x:a", "x:a", "x:cp", "Cp", UUID.randomUUID(), "x:b", "x:a", 1L, false);
    }

    @Test
    void onlyARefusedLedgerEventWithASecurityReasonIsAnIncident() {
        assertEquals(SecurityAlarm.Kind.HOLDER_MISMATCH, SecurityAlarm.incidentKind(event(Outcome.REFUSED, "wrong_holder")).orElseThrow());
        assertTrue(SecurityAlarm.incidentKind(event(Outcome.REFUSED, "document_expired")).isEmpty());
        assertTrue(SecurityAlarm.incidentKind(event(Outcome.INTERRUPTED, "wrong_holder")).isEmpty(), "only a refusal is an incident");
        assertTrue(SecurityAlarm.incidentKind(event(Outcome.CLEARED, "")).isEmpty());
        assertTrue(SecurityAlarm.incidentKind(null).isEmpty());
    }

    @Test
    void aReplayedIncidentNeverRingsAgainEvenAfterTheCooldownAndAnInterveningOne() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        assertEquals(AlarmBoard.Raised.STARTED_AUDIBLE, board.raise(a, lane, "cp", HM, 0, T));
        assertEquals(AlarmBoard.Raised.STARTED_SILENT, board.raise(b, lane, "cp", HM, 50, T), "B inside the cooldown: visual only");
        assertEquals(AlarmBoard.Raised.DUPLICATE, board.raise(a, lane, "cp", HM, 5000, T), "A, B, A: the replay of A long after the cooldown must not ring");
        assertEquals(AlarmBoard.Raised.DUPLICATE, board.raise(b, lane, "cp", HM, 5000, T), "nor the cooldown-suppressed B");
        assertFalse(board.forLane(lane, 5000).visual());
    }

    @Test
    void theMemoryOfSeenIncidentsIsBounded() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID(), first = UUID.randomUUID();
        board.raise(first, lane, "cp", HM, 0, T);
        for (int i = 0; i < AlarmBoard.REMEMBERED_INCIDENTS + 5; i++) board.raise(UUID.randomUUID(), lane, "cp", HM, 10_000L * (i + 1), T);
        assertNotEquals(AlarmBoard.Raised.DUPLICATE, board.raise(first, lane, "cp", HM, 99_999_999L, T), "the oldest id has aged out of the bounded window");
    }

    @Test
    void visualAndAudibleWindowsAreBoundedAndTheCooldownOnlyAffectsSound() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID();
        board.raise(UUID.randomUUID(), lane, "cp", HM, 1000, T);
        assertTrue(board.forLane(lane, 1000).visual() && board.forLane(lane, 1000).audible());
        assertTrue(board.forLane(lane, 1119).audible());
        assertFalse(board.forLane(lane, 1120).visual() || board.forLane(lane, 1120).audible(), "both end after the duration");
        // a second incident inside the cooldown (1000+200): flashes, silent
        assertEquals(AlarmBoard.Raised.STARTED_SILENT, board.raise(UUID.randomUUID(), lane, "cp", HM, 1150, T));
        var o = board.forLane(lane, 1160);
        assertTrue(o.visual());
        assertFalse(o.audible());
        // after the cooldown the next one sounds again
        assertEquals(AlarmBoard.Raised.STARTED_AUDIBLE, board.raise(UUID.randomUUID(), lane, "cp", HM, 1200, T));
        assertTrue(board.forLane(lane, 1210).audible());
    }

    @Test
    void cooldownIsNeverShorterThanTheAlarmItself() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID();
        board.raise(UUID.randomUUID(), lane, "cp", HM, 0, new AlarmBoard.Timing(200, 0));
        assertEquals(AlarmBoard.Raised.STARTED_SILENT, board.raise(UUID.randomUUID(), lane, "cp", HM, 100, new AlarmBoard.Timing(200, 0)));
    }

    @Test
    void lanesAreIndependentAndACheckpointIsTheUnionOfItsLanes() {
        var board = new AlarmBoard();
        UUID l1 = UUID.randomUUID(), l2 = UUID.randomUUID(), other = UUID.randomUUID();
        board.raise(UUID.randomUUID(), l1, "cp", HM, 0, T);
        board.raise(UUID.randomUUID(), l2, "cp", HM, 60, T);
        board.raise(UUID.randomUUID(), other, "elsewhere", HM, 0, T);
        assertFalse(board.forLane(UUID.randomUUID(), 10).visual(), "an unrelated lane is untouched");
        assertTrue(board.forCheckpoint("cp", 10).visual());
        assertFalse(board.forCheckpoint("nowhere", 10).visual());
        // l1 ends at 120, l2 runs until 180: the checkpoint keeps flashing while any lane does
        assertFalse(board.forLane(l1, 150).visual());
        assertTrue(board.forCheckpoint("cp", 150).visual());
        assertFalse(board.forCheckpoint("cp", 180).visual());
        // resetting one lane cannot clear another
        board.resetLane(l2);
        assertFalse(board.forLane(l2, 70).visual());
        assertTrue(board.forLane(other, 70).visual());
    }

    @Test
    void silenceStopsOnlySoundAndResetStopsTheLane() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID();
        board.raise(UUID.randomUUID(), lane, "cp", HM, 0, T);
        board.silenceLane(lane, 10);
        var o = board.forLane(lane, 20);
        assertTrue(o.visual(), "silence never turns the light off");
        assertFalse(o.audible());
        board.silenceCheckpoint("cp", 30);
        assertFalse(board.forCheckpoint("cp", 40).audible());
        board.resetCheckpoint("cp");
        assertFalse(board.forLane(lane, 41).visual());
        assertFalse(board.anyActive(41));
    }

    @Test
    void pruneKeepsALaneThatIsStillInItsCooldown() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID();
        board.raise(UUID.randomUUID(), lane, "cp", HM, 0, T);
        board.prune(150);   // alarm over (120), cooldown to 200
        assertEquals(AlarmBoard.Raised.STARTED_SILENT, board.raise(UUID.randomUUID(), lane, "cp", HM, 160, T));
        board.prune(10_000);
        assertEquals(AlarmBoard.Raised.STARTED_AUDIBLE, board.raise(UUID.randomUUID(), lane, "cp", HM, 10_001, T));
    }

    @Test
    void theActivationTimeDevicesFlashFromIsTheStartOfTheWindowNotOfALaterIncident() {
        var board = new AlarmBoard();
        UUID lane = UUID.randomUUID();
        board.raise(UUID.randomUUID(), lane, "cp", HM, 100, T);
        assertEquals(100, board.forLane(lane, 110).visualFrom());
        board.raise(UUID.randomUUID(), lane, "cp", HM, 150, T);   // inside the running window: extends it, does not move the phase
        assertEquals(100, board.forLane(lane, 160).visualFrom());
        assertEquals(270, board.forLane(lane, 160).visualUntil());
        board.raise(UUID.randomUUID(), lane, "cp", HM, 600, T);   // a new window after the old one ended
        assertEquals(600, board.forLane(lane, 610).visualFrom());
    }

    @Test
    void aCheckpointFlashesFromTheEarliestLaneActivation() {
        var board = new AlarmBoard();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        board.raise(UUID.randomUUID(), a, "cp", HM, 100, T);
        board.raise(UUID.randomUUID(), b, "cp", HM, 160, T);
        assertEquals(100, board.forCheckpoint("cp", 170).visualFrom());
        assertEquals(160, board.forCheckpoint("cp", 230).visualFrom(), "after the first lane's window ended only the later one is left");
    }
}
