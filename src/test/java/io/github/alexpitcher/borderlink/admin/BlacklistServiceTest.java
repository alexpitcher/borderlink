package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The passport blacklist's admin operations (#65): authority-scoped, validated, reversible and audited. */
class BlacklistServiceTest {

    static final String FR = "x:fr", UK = "x:uk";
    static final long NOW = 1_800_000_000_000L, DAY = AccessResolver.DAY_MS;

    final BorderLinkData data = new BorderLinkData();
    final Actor frAdmin = new Actor(UUID.randomUUID(), "Frida", false, Set.of(FR));
    final Actor ukAdmin = new Actor(UUID.randomUUID(), "Ukko", false, Set.of(UK));
    final Actor operator = new Actor(UUID.randomUUID(), "Op", true, Set.of());
    final UUID holder = UUID.randomUUID();
    final PassportRecord ukPassport;

    BlacklistServiceTest() {
        Definitions d = Definitions.EMPTY;
        for (String id : new String[]{FR, UK}) d = d.withCountry(new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        data.setDefinitions(d);
        ukPassport = data.passports().issue(UUID.randomUUID(), holder, "Tess", d.country(UK).orElseThrow(), 5_000).orElseThrow();
    }

    @Test void aCountryBlacklistsAnotherCountrysPassportWithoutTouchingTheIssuer() {
        var r = ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "suspected forgery", 0, NOW);
        assertTrue(r.ok(), r.key());
        assertEquals(1, data.immigration().blacklist().all().size());
        assertTrue(data.immigration().blacklist().activeFor(FR, ukPassport.id(), NOW).isPresent());
        assertTrue(data.immigration().blacklist().activeFor(UK, ukPassport.id(), NOW).isEmpty(), "only the enforcing authority's checkpoints");
        assertEquals(PassportStatus.ACTIVE, data.passports().get(ukPassport.id()).orElseThrow().status(), "the issuer's record is untouched");
        assertEquals("borderlink.imm.err.already_blacklisted", ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "again", 0, NOW).key());
    }

    @Test void onlyThatAuthoritysAdministratorsMayListAndRemove() {
        assertEquals("borderlink.imm.err.denied", ImmigrationService.blacklist(data, ukAdmin, FR, ukPassport.id(), "x", 0, NOW).key(), "the issuer cannot blacklist for France");
        var b = ImmigrationService.blacklist(data, operator, FR, ukPassport.id(), "x", 0, NOW);
        assertTrue(b.ok());
        assertEquals("borderlink.imm.err.denied", ImmigrationService.unblacklist(data, ukAdmin, b.id(), NOW + 1).key());
        assertTrue(ImmigrationService.unblacklist(data, frAdmin, b.id(), NOW + 1).ok());
        assertEquals("borderlink.imm.err.not_active", ImmigrationService.unblacklist(data, frAdmin, b.id(), NOW + 2).key());
        assertTrue(data.immigration().blacklist().activeFor(FR, ukPassport.id(), NOW + 3).isEmpty());
        assertEquals(1, data.immigration().blacklist().all().size(), "history is kept");
    }

    @Test void validationAndExpiry() {
        assertEquals("borderlink.imm.err.reason_needed", ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "  ", 0, NOW).key());
        assertEquals("borderlink.imm.err.reason_needed", ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "x".repeat(121), 0, NOW).key());
        assertEquals("borderlink.imm.err.bad_duration", ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "x", NOW - 1, NOW).key());
        assertEquals("borderlink.imm.err.no_such_passport", ImmigrationService.blacklist(data, frAdmin, FR, UUID.randomUUID(), "x", 0, NOW).key());
        assertTrue(ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "temporary", NOW + 3 * DAY, NOW).ok());
        assertTrue(data.immigration().blacklist().activeFor(FR, ukPassport.id(), NOW + 2 * DAY).isPresent());
        assertTrue(data.immigration().blacklist().activeFor(FR, ukPassport.id(), NOW + 3 * DAY).isEmpty(), "it expires");
    }

    @Test void everyChangeIsAuditedWithItsCountry() {
        var b = ImmigrationService.blacklist(data, frAdmin, FR, ukPassport.id(), "x", 0, NOW);
        ImmigrationService.unblacklist(data, frAdmin, b.id(), NOW + 1);
        var entries = data.territory().audit().all();
        assertEquals(2, entries.size());
        assertTrue(entries.stream().allMatch(e -> e.countries().contains(FR)));
        assertTrue(entries.stream().anyMatch(e -> e.summary().contains("blacklisted passport")));
        assertTrue(entries.stream().anyMatch(e -> e.summary().contains("removed passport")));
    }
}
