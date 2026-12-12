package io.github.alexpitcher.borderlink.core.registry;

import static io.github.alexpitcher.borderlink.core.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PassportRegistryTest {
    private final UUID alice = UUID.randomUUID();

    @Test
    void issuedPassportIsActiveWithConfiguredValidity() {
        PassportRegistry r = new PassportRegistry();
        PassportRecord p = r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 500).orElseThrow();
        assertEquals(PassportStatus.ACTIVE, p.status());
        assertEquals(500 + TimeUnits.daysToTicks(30), p.expiresAtTick());
        assertTrue(p.serial().startsWith("AUR-"), p.serial());
        assertEquals(p, r.activeFor(alice, AUR).orElseThrow());
    }

    @Test
    void onlyOneActivePassportPerHolderAndCountry() {
        PassportRegistry r = new PassportRegistry();
        r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        assertTrue(r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 5).isEmpty());
        assertTrue(r.issue(UUID.randomUUID(), alice, "Alice", BOREALIS, 5).isPresent(), "different country is independent");
    }

    @Test
    void replacementSupersedesOldAndKeepsHistory() {
        PassportRegistry r = new PassportRegistry();
        PassportRecord old = r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        PassportRecord fresh = r.replace(UUID.randomUUID(), alice, "Alice", AURELIA, 100).orElseThrow();
        assertEquals(PassportStatus.REPLACED, r.get(old.id()).orElseThrow().status());
        assertEquals(PassportStatus.ACTIVE, fresh.status());
        assertEquals(2, r.forHolder(alice).size());
        assertEquals(fresh.id(), r.activeFor(alice, AUR).orElseThrow().id());
    }

    @Test
    void revokeIsIdempotentAndReportsChange() {
        PassportRegistry r = new PassportRegistry();
        PassportRecord p = r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        assertTrue(r.revoke(p.id(), 10, "lost"));
        assertFalse(r.revoke(p.id(), 11, "again"));
        assertFalse(r.revoke(UUID.randomUUID(), 11, "unknown"));
        assertEquals("lost", r.get(p.id()).orElseThrow().statusNote());
        assertTrue(r.activeFor(alice, AUR).isEmpty());
    }

    @Test
    void changeListenerFiresOnlyOnRealChanges() {
        PassportRegistry r = new PassportRegistry();
        AtomicInteger changes = new AtomicInteger();
        r.setChangeListener(changes::incrementAndGet);
        PassportRecord p = r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        assertEquals(1, changes.get());
        r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0); // refused
        r.revoke(UUID.randomUUID(), 1, "x");                    // unknown
        assertEquals(1, changes.get());
        r.revoke(p.id(), 1, "x");
        assertEquals(2, changes.get());
    }

    @Test
    void selfServiceIssuanceRules() {
        PassportRegistry r = new PassportRegistry();
        var first = Issuance.selfService(r, AURELIA, alice, "Alice", 0, UUID.randomUUID(), false);
        assertEquals(Issuance.Outcome.ISSUED, first.outcome());
        var again = Issuance.selfService(r, AURELIA, alice, "Alice", 1, UUID.randomUUID(), false);
        assertEquals(Issuance.Outcome.ALREADY_HOLDS, again.outcome());
        assertEquals(first.passport().id(), again.passport().id());
        var replaced = Issuance.selfService(r, AURELIA, alice, "Alice", 2, UUID.randomUUID(), true);
        assertEquals(Issuance.Outcome.REPLACED, replaced.outcome());
        assertEquals(PassportStatus.REPLACED, r.get(first.passport().id()).orElseThrow().status());

        var disabled = new io.github.alexpitcher.borderlink.core.model.Country("test:closed", "Closed", "Closedish", "CLS", 5, false,
                io.github.alexpitcher.borderlink.core.model.EntryPolicy.open());
        assertEquals(Issuance.Outcome.DISABLED, Issuance.selfService(r, disabled, alice, "Alice", 0, UUID.randomUUID(), false).outcome());
        assertEquals(Issuance.Outcome.ISSUED, Issuance.admin(r, disabled, alice, "Alice", 0, UUID.randomUUID()).outcome(),
                "operators may issue even when self-service is off");
    }

    @Test
    void serialsAreStableAndFormatted() {
        UUID id = new UUID(0x0123456789ABCDEFL, 0xFEDCBA9876543210L);
        String s = PassportRegistry.serial("AUR", id);
        assertEquals(s, PassportRegistry.serial("AUR", id));
        assertTrue(s.matches("AUR-[0-9A-Z]{4}-[0-9A-Z]{4}"), s);
        assertFalse(s.matches(".*[ILOU]{1}.*-.*") && s.substring(4).matches(".*[ILOU].*"), "Crockford alphabet excludes I L O U");
    }

    @Test
    void revokeAllCanBeScopedToACountry() {
        PassportRegistry r = new PassportRegistry();
        r.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0);
        r.issue(UUID.randomUUID(), alice, "Alice", BOREALIS, 0);
        assertEquals(1, r.revokeAll(alice, AUR, 5, "scoped"));
        assertTrue(r.activeFor(alice, BOR).isPresent());
        assertEquals(1, r.revokeAll(alice, null, 6, "rest"));
        assertEquals(0, r.revokeAll(alice, null, 7, "none left"));
    }
}
