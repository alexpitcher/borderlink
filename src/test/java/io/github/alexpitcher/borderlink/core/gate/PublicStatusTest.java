package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A refusal's reason and arguments are private to the passenger: the public broadcast only says "not cleared". */
class PublicStatusTest {

    @Test
    void everyDenialBroadcastsAsTheGenericOneWithNoArguments() {
        for (DenialReason r : DenialReason.values()) {
            assertEquals(PublicStatus.GENERIC_DENIAL, PublicStatus.key(r.translationKey()), r.name());
            assertEquals(List.of(), PublicStatus.args(r.translationKey(), List.of("Free-text note")), r.name());
        }
    }

    @Test
    void ordinaryStatusesAreUnchanged() {
        assertEquals(Status.READY, PublicStatus.key(Status.READY));
        assertEquals(Status.CHECKING, PublicStatus.key(Status.CHECKING));
    }

    @Test
    void theRealReasonStillReachesThePassengerThroughTheirNotification() {
        LaneSim s = new LaneSim();
        s.chamberOk = false;
        s.chamberDenial = DenialReason.ENTRY_RESTRICTED;
        s.admitAndEnter();
        s.untilPhase(GatePhase.RETURN_OPEN);
        // server-side machine state keeps the detail (used for the passenger and the ledger) ...
        assertEquals(DenialReason.ENTRY_RESTRICTED.translationKey(), s.machine.statusKey());
        assertEquals(List.of("Borealis"), s.machine.statusArgs());
        Effect.Notify n = s.effects(Effect.Notify.class).stream().filter(Effect.Notify::refusal).findFirst().orElseThrow();
        assertEquals(DenialReason.ENTRY_RESTRICTED.translationKey(), n.key());
        assertEquals(List.of("Borealis"), n.args());
        // ... but what the reader broadcasts to everyone nearby does not
        String pub = PublicStatus.key(s.machine.statusKey()) + PublicStatus.args(s.machine.statusKey(), s.machine.statusArgs());
        assertFalse(pub.contains("Borealis"));
        assertFalse(pub.contains("restricted"));
        assertTrue(pub.contains("generic"));
    }
}
