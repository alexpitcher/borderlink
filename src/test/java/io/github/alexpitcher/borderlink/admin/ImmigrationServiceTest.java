package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.immigration.*;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ImmigrationServiceTest {
    static String dig(BorderLinkData d, UUID id) { return d.immigration().agreements().get(id).map(io.github.alexpitcher.borderlink.core.immigration.Agreement::pendingDigest).orElse(""); }

    static final String FR = "x:fr", UK = "x:uk", DE = "x:de";
    static final long NOW = 1_800_000_000_000L, DAY = AccessResolver.DAY_MS;
    static final long TICK = 5_000;

    final BorderLinkData data = new BorderLinkData();
    final Actor frAdmin = new Actor(UUID.randomUUID(), "Frida", false, Set.of(FR));
    final Actor ukAdmin = new Actor(UUID.randomUUID(), "Ukko", false, Set.of(UK));
    final Actor nobody = new Actor(UUID.randomUUID(), "Nobody", false, Set.of());
    final Actor operator = new Actor(UUID.randomUUID(), "Op", true, Set.of());
    final UUID traveller = UUID.randomUUID();

    ImmigrationServiceTest() {
        Definitions d = Definitions.EMPTY;
        for (String id : new String[]{FR, UK, DE}) d = d.withCountry(new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        data.setDefinitions(d);
    }

    Country c(String id) { return data.definitions().country(id).orElseThrow(); }

    PassportRecord passport(UUID holder, String country) { return data.passports().issue(UUID.randomUUID(), holder, "Tess", c(country), TICK).orElseThrow(); }

    Terms pact() { return new Terms("Channel pact", Set.of(FR, UK), Terms.reciprocal(ProvisionType.VISA_FREE, Set.of(FR, UK), 30, 0, Set.of()), 0, 0); }

    @Test void policyEditsNeedAuthorityOverThatCountryAndFailIdenticallyForUnknownOnes() {
        var p = ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR);
        assertTrue(ImmigrationService.savePolicy(data, frAdmin, FR, p, 0, NOW).ok());
        var other = ImmigrationService.savePolicy(data, frAdmin, UK, p, 0, NOW);
        var missing = ImmigrationService.savePolicy(data, frAdmin, "x:nowhere", p, 0, NOW);
        assertFalse(other.ok());
        assertEquals(other, missing, "a country you cannot administer is indistinguishable from one that does not exist");
        assertEquals(0, data.immigration().revision(UK));
        assertTrue(ImmigrationService.savePolicy(data, operator, UK, p, 0, NOW).ok(), "operators administer every country");
    }

    @Test void aStaleEditorCannotOverwriteANewerSaveAndAnUnchangedSaveCreatesNoRevision() {
        var p = ImmigrationPolicy.preset(Preset.REGIONAL_UNION, FR);
        assertTrue(ImmigrationService.savePolicy(data, frAdmin, FR, p, 0, NOW).ok());
        assertEquals(1, data.immigration().revision(FR));
        assertEquals("borderlink.imm.err.stale_policy", ImmigrationService.savePolicy(data, operator, FR, p.withFallback(Rule.of(Access.PROHIBITED)), 0, NOW).key());
        assertTrue(ImmigrationService.savePolicy(data, frAdmin, FR, p, 1, NOW).ok());
        assertEquals(1, data.immigration().revision(FR), "identical content: still revision 1");
    }

    @Test void aPolicyNamingAnUnknownCountryIsRefused() {
        var p = ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR).withRows(List.of(new Row(Subject.country("x:gone"), Rule.of(Access.PROHIBITED))));
        assertEquals("borderlink.imm.err.unknown_country", ImmigrationService.savePolicy(data, frAdmin, FR, p, 0, NOW).key());
    }

    @Test void everyPolicyChangeIsAuditedWithItsCountry() {
        ImmigrationService.savePolicy(data, frAdmin, FR, ImmigrationPolicy.preset(Preset.OPEN_BORDERS, FR), 0, NOW);
        var entries = data.territory().audit().all();
        assertEquals(1, entries.size());
        assertEquals("Frida", entries.get(0).actorName());
        assertTrue(entries.get(0).countries().contains(FR));
    }

    @Test void previewShowsTheDraftWithoutSavingIt() {
        var draft = ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR);
        var r = ImmigrationService.preview(data, frAdmin, FR, draft, DE, Held.NOTHING, AuthKind.TOURIST_VISA, NOW).orElseThrow();
        assertFalse(r.admitted());
        assertEquals(DenialReason.VISA_REQUIRED, r.denial());
        var with = ImmigrationService.preview(data, frAdmin, FR, draft, DE, Held.VALID, AuthKind.TOURIST_VISA, NOW).orElseThrow();
        assertTrue(with.admitted());
        assertEquals(DenialReason.AUTHORIZATION_EXPIRED, ImmigrationService.preview(data, frAdmin, FR, draft, DE, Held.EXPIRED, AuthKind.TOURIST_VISA, NOW).orElseThrow().denial());
        assertEquals(0, data.immigration().revision(FR));
        assertEquals(0, data.immigration().authorizations().size());
        assertTrue(ImmigrationService.preview(data, ukAdmin, FR, draft, DE, Held.NOTHING, AuthKind.ETA, NOW).isEmpty(), "not your country");
    }

    // ---- agreements

    @Test void acceptingTermsThatChangedSinceTheyWereOpenedIsRefusedAuditedNowhereAndChangesNothing() {
        UUID id = ImmigrationService.propose(data, frAdmin, FR, pact(), NOW).id();
        String seen = dig(data, id);
        var other = new io.github.alexpitcher.borderlink.core.immigration.Terms("Changed pact", pact().parties(), pact().provisions(), 0, 0);
        assertTrue(ImmigrationService.revise(data, frAdmin, id, FR, other, NOW).ok());
        int auditBefore = data.territory().audit().all().size();
        var r = ImmigrationService.accept(data, ukAdmin, id, UK, seen, NOW);
        assertFalse(r.ok());
        assertEquals("borderlink.imm.err.stale_terms", r.key());
        assertEquals(auditBefore, data.territory().audit().all().size(), "a refused accept is not recorded as an acceptance");
        assertEquals(Agreement.Status.PROPOSED, data.immigration().agreements().get(id).orElseThrow().statusAt(NOW));
        assertFalse(ImmigrationService.accept(data, ukAdmin, id, UK, "", NOW).ok(), "a request with no digest is refused");
        assertTrue(ImmigrationService.accept(data, ukAdmin, id, UK, dig(data, id), NOW).ok());
    }

    @Test void anAgreementNeedsEveryPartysOwnAdministratorsAndNoOneAcceptsForAnother() {
        var r = ImmigrationService.propose(data, frAdmin, FR, pact(), NOW);
        assertTrue(r.ok());
        UUID id = r.id();
        assertEquals(Agreement.Status.PROPOSED, data.immigration().agreements().get(id).orElseThrow().statusAt(NOW));
        assertFalse(ImmigrationService.accept(data, frAdmin, id, UK, dig(data, id), NOW).ok(), "the proposer cannot accept for the other country");
        assertFalse(ImmigrationService.accept(data, nobody, id, UK, dig(data, id), NOW).ok());
        assertEquals(Agreement.Status.PROPOSED, data.immigration().agreements().get(id).orElseThrow().statusAt(NOW));
        var done = ImmigrationService.accept(data, ukAdmin, id, UK, dig(data, id), NOW);
        assertTrue(done.ok());
        assertEquals("borderlink.imm.ok.agreement_agreed", done.key());
        assertEquals(Agreement.Status.ACTIVE, data.immigration().agreements().get(id).orElseThrow().statusAt(NOW));
    }

    @Test void aThirdCountrysAdminCannotTouchAnAgreementTheyAreNotPartyToAndLearnsNothing() {
        UUID id = ImmigrationService.propose(data, frAdmin, FR, pact(), NOW).id();
        Actor deAdmin = new Actor(UUID.randomUUID(), "Deidre", false, Set.of(DE));
        var a = ImmigrationService.accept(data, deAdmin, id, DE, dig(data, id), NOW);
        var b = ImmigrationService.accept(data, deAdmin, UUID.randomUUID(), DE, "", NOW);
        assertFalse(a.ok());
        assertEquals(a, b, "an agreement you are not party to looks like one that does not exist");
        assertFalse(ImmigrationService.leave(data, deAdmin, id, DE, NOW).ok());
        assertFalse(ImmigrationService.propose(data, deAdmin, DE, pact(), NOW).ok(), "cannot propose a pact one's own country is not part of");
    }

    @Test void leavingCancelsABilateralAgreementImmediatelyAndIsAudited() {
        UUID id = ImmigrationService.propose(data, frAdmin, FR, pact(), NOW).id();
        ImmigrationService.accept(data, ukAdmin, id, UK, dig(data, id), NOW);
        assertTrue(ImmigrationService.leave(data, ukAdmin, id, UK, NOW + 1).ok());
        assertEquals(Agreement.Status.CANCELLED, data.immigration().agreements().get(id).orElseThrow().statusAt(NOW + 2));
        assertTrue(data.territory().audit().all().stream().anyMatch(e -> e.summary().contains("left agreement")));
    }

    // ---- applying

    void controlled() {
        ImmigrationService.savePolicy(data, frAdmin, FR, ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR), 0, NOW);
    }

    @Test void anEligibleApplicantIsIssuedAVisaImmediatelyAndItAdmitsThem() {
        controlled();
        var pp = passport(traveller, DE);
        var r = ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW);
        assertTrue(r.ok(), r.key());
        Authorization a = data.immigration().authorizations().get(r.id()).orElseThrow();
        assertEquals(DE, a.nationalityId());
        assertEquals(NOW + 90 * DAY, a.validUntil());
        assertEquals(1, a.entries());
        assertEquals(FR, a.issuerCountryId());
        assertEquals(1, a.policyRevision(), "the policy revision it was issued under");
        assertFalse(ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW + 1).ok(), "already holds one");
    }

    @Test void applyingIsRefusedWithAnActionableReasonWhenItCannotHelp() {
        controlled();
        var pp = passport(traveller, DE);
        assertEquals("borderlink.imm.err.not_offered", ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.WORK_VISA, TICK, NOW).key());
        assertEquals("borderlink.imm.err.not_needed", ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.ETA, TICK, NOW).key(), "visa-required nationals cannot use an ETA");
        assertEquals("borderlink.imm.err.no_passport", ImmigrationService.apply(data, UUID.randomUUID(), "Eve", pp.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).key(), "somebody else's passport");
        assertEquals("borderlink.imm.err.passport_expired", ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.TOURIST_VISA, pp.expiresAtTick() + 1, NOW).key());
        var own = passport(UUID.randomUUID(), FR);
        assertEquals("borderlink.imm.err.own_national", ImmigrationService.apply(data, own.holderId(), "Own", own.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).key());
    }

    @Test void aProhibitedNationalityOrARestrictedPersonCannotApply() {
        controlled();
        var p = data.immigration().effective(c(FR)).withRows(List.of(new Row(Subject.country(DE), Rule.of(Access.PROHIBITED))));
        ImmigrationService.savePolicy(data, frAdmin, FR, p, 1, NOW);
        var de = passport(traveller, DE);
        assertEquals("borderlink.imm.err.not_eligible", ImmigrationService.apply(data, traveller, "Tess", de.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).key());
        UUID other = UUID.randomUUID();
        var uk = passport(other, UK);
        assertTrue(ImmigrationService.restrict(data, frAdmin, FR, other, "Olly", "disorderly", 0, NOW).ok());
        assertEquals("borderlink.imm.err.restricted", ImmigrationService.apply(data, other, "Olly", uk.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).key());
    }

    @Test void anExplicitEligibleListLimitsWhoMayApply() {
        controlled();
        var p = data.immigration().effective(c(FR)).withOffer(AuthKind.TOURIST_VISA, new Offer(true, 90, 30, 1, Set.of(UK)));
        ImmigrationService.savePolicy(data, frAdmin, FR, p, 1, NOW);
        var de = passport(traveller, DE);
        assertEquals("borderlink.imm.err.not_eligible", ImmigrationService.apply(data, traveller, "Tess", de.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).key());
        UUID other = UUID.randomUUID();
        assertTrue(ImmigrationService.apply(data, other, "Olly", passport(other, UK).id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).ok());
    }

    // ---- revocation scope

    @Test void onlyTheIssuingCountrysAdministratorsRevokeAndItNeedsAReason() {
        controlled();
        var pp = passport(traveller, DE);
        UUID id = ImmigrationService.apply(data, traveller, "Tess", pp.id(), FR, AuthKind.TOURIST_VISA, TICK, NOW).id();
        assertFalse(ImmigrationService.revoke(data, ukAdmin, id, "no", NOW).ok());
        assertEquals("borderlink.imm.err.reason_needed", ImmigrationService.revoke(data, frAdmin, id, " ", NOW).key());
        assertTrue(ImmigrationService.revoke(data, frAdmin, id, "fraud", NOW + 1).ok());
        assertEquals(Authorization.Status.REVOKED, data.immigration().authorizations().get(id).orElseThrow().statusAt(NOW + 2));
        assertEquals("borderlink.imm.err.already_revoked", ImmigrationService.revoke(data, frAdmin, id, "again", NOW + 3).key());
    }

    // ---- residence + citizenship

    @Test void residentsOnlyCitizenshipNeedsAResidencePermitFromThatCountry() {
        var p = ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR).withCitizenship(new Citizenship(true, Citizenship.Other.ANY, Set.of()));
        ImmigrationService.savePolicy(data, frAdmin, FR, p, 0, NOW);
        passport(traveller, DE);
        assertEquals("borderlink.imm.cit.residents_only", CitizenshipService.check(data, FR, traveller, TICK, NOW).key());
        assertTrue(ImmigrationService.grantResidence(data, frAdmin, FR, traveller, 365, TICK, NOW).ok());
        assertTrue(CitizenshipService.check(data, FR, traveller, TICK, NOW).eligible());
        assertFalse(CitizenshipService.check(data, FR, traveller, TICK, NOW + 400 * DAY).eligible(), "an expired permit no longer qualifies");
    }

    @Test void otherNationalityRulesAreEnforcedFromTheAuthoritativeRegistryOnly() {
        var none = ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR).withCitizenship(new Citizenship(false, Citizenship.Other.NONE, Set.of()));
        ImmigrationService.savePolicy(data, frAdmin, FR, none, 0, NOW);
        passport(traveller, DE);
        var r = CitizenshipService.check(data, FR, traveller, TICK, NOW);
        assertFalse(r.eligible());
        assertEquals("borderlink.imm.cit.other_nationality", r.key());
        var listed = none.withCitizenship(new Citizenship(false, Citizenship.Other.LISTED, Set.of(DE)));
        ImmigrationService.savePolicy(data, frAdmin, FR, listed, 1, NOW);
        assertTrue(CitizenshipService.check(data, FR, traveller, TICK, NOW).eligible(), "German is on the list");
        passport(traveller, UK);
        assertFalse(CitizenshipService.check(data, FR, traveller, TICK, NOW).eligible(), "British is not");
    }

    @Test void replacingYourOwnPassportIsNeverBlockedByNationalityRules() {
        passport(traveller, FR);
        var none = ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR).withCitizenship(new Citizenship(false, Citizenship.Other.NONE, Set.of()));
        ImmigrationService.savePolicy(data, frAdmin, FR, none, 0, NOW);
        passport(traveller, DE);
        var out = CitizenshipService.issue(data, c(FR), traveller, "Tess", TICK + 1, NOW, true, UUID.randomUUID());
        assertNotNull(out.result());
        assertEquals(io.github.alexpitcher.borderlink.core.registry.Issuance.Outcome.REPLACED, out.result().outcome());
    }
}
