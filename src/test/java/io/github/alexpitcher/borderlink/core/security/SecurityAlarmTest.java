package io.github.alexpitcher.borderlink.core.security;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SecurityAlarmTest {

    @Test
    void onlyHolderMismatchAndRevokedDocumentsAreSecurityMatters() {
        assertEquals(SecurityAlarm.Kind.HOLDER_MISMATCH, SecurityAlarm.classify(DenialReason.WRONG_HOLDER).orElseThrow());
        assertEquals(SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, SecurityAlarm.classify(DenialReason.DOCUMENT_REVOKED).orElseThrow());
        for (DenialReason r : DenialReason.values()) {
            if (r == DenialReason.WRONG_HOLDER || r == DenialReason.DOCUMENT_REVOKED) continue;
            assertTrue(SecurityAlarm.classify(r).isEmpty(), r + " is an ordinary refusal and must not raise the alarm");
        }
        assertTrue(SecurityAlarm.classify((DenialReason) null).isEmpty());
    }

    @Test
    void ledgerReasonKeysClassifyTheSameWay() {
        assertEquals(SecurityAlarm.Kind.HOLDER_MISMATCH, SecurityAlarm.classify("wrong_holder").orElseThrow());
        assertEquals(SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, SecurityAlarm.classify("document_revoked").orElseThrow());
        assertTrue(SecurityAlarm.classify("document_expired").isEmpty());
        assertTrue(SecurityAlarm.classify("server_restart").isEmpty());
        assertTrue(SecurityAlarm.classify("").isEmpty());
        assertTrue(SecurityAlarm.classify((String) null).isEmpty());
    }

    @Test
    void oneAlarmPerAttemptAndRepeatsAreIgnored() {
        var lane = new SecurityAlarm.Lane();
        UUID a = UUID.randomUUID();
        assertEquals(SecurityAlarm.Raised.STARTED, lane.raise(a, SecurityAlarm.Kind.HOLDER_MISMATCH, 100, 120, 200));
        assertEquals(SecurityAlarm.Raised.DUPLICATE, lane.raise(a, SecurityAlarm.Kind.HOLDER_MISMATCH, 101, 120, 200));
        assertEquals(SecurityAlarm.Raised.DUPLICATE, lane.raise(a, SecurityAlarm.Kind.HOLDER_MISMATCH, 5000, 120, 200), "a replay long after must not ring again");
        assertEquals(1, lane.started());
    }

    @Test
    void alarmIsBoundedAndBeepsAreSpacedNotPerTick() {
        var lane = new SecurityAlarm.Lane();
        lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, 1000, 120, 200);
        assertFalse(lane.active(999));
        assertTrue(lane.active(1000));
        assertTrue(lane.active(1119));
        assertFalse(lane.active(1120), "the alarm ends after its duration");
        int beeps = 0;
        for (long t = 900; t < 1400; t++) if (lane.beat(t, 10)) beeps++;
        assertEquals(12, beeps, "120 ticks at one beep per 10 ticks");
    }

    @Test
    void cooldownSuppressesTheNextAlarmButNotTheNextAfterIt() {
        var lane = new SecurityAlarm.Lane();
        assertEquals(SecurityAlarm.Raised.STARTED, lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 0, 100, 300));
        assertEquals(SecurityAlarm.Raised.COOLDOWN, lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 150, 100, 300));
        assertEquals(SecurityAlarm.Raised.COOLDOWN, lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, 299, 100, 300));
        assertFalse(lane.active(150), "a suppressed incident does not restart the alarm");
        assertEquals(SecurityAlarm.Raised.STARTED, lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, 300, 100, 300));
        assertEquals(SecurityAlarm.Kind.BLACKLISTED_DOCUMENT, lane.kind());
        assertEquals(2, lane.started());
    }

    @Test
    void cooldownNeverShorterThanTheAlarmItself() {
        var lane = new SecurityAlarm.Lane();
        lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 0, 200, 0);
        assertEquals(SecurityAlarm.Raised.COOLDOWN, lane.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 100, 200, 0));
    }

    @Test
    void lanesAreIndependent() {
        var a = new SecurityAlarm.Lane();
        var b = new SecurityAlarm.Lane();
        a.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 10, 100, 100);
        assertTrue(a.active(50));
        assertFalse(b.active(50), "an alarm on one lane leaves its neighbour operational");
        assertEquals(SecurityAlarm.Raised.STARTED, b.raise(UUID.randomUUID(), SecurityAlarm.Kind.HOLDER_MISMATCH, 20, 100, 100));
    }
}
