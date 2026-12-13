package io.github.alexpitcher.borderlink.core.immigration;

import static io.github.alexpitcher.borderlink.core.immigration.ImmFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Visas, ETAs and residence permits as the gate's one evaluator sees them. */
class AuthorizationTest {

    private final ImmFixtures w = new ImmFixtures();
    private final UUID visitor = UUID.randomUUID();

    private void controlled() { w.preset(FR, Preset.CONTROLLED_IMMIGRATION); }

    @Test void aUsableVisaAdmitsAndThePermittedStayIsRealTime() {
        controlled();
        var doc = w.passport(visitor, UK);
        Authorization visa = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 90, 30, 1);
        var d = w.entry(doc, visitor, UK, FR);
        assertTrue(d.approved());
        assertEquals(visa.id(), d.info().authorizationId());
        assertEquals(w.nowMillis + 30 * DAY, d.info().stayUntilMillis());
        assertTrue(d.info().basis().startsWith("authorization:tourist_visa"));
    }

    @Test void evaluatingADecisionNeverConsumesAnything() {
        controlled();
        var doc = w.passport(visitor, UK);
        Authorization visa = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 90, 30, 1);
        for (int i = 0; i < 5; i++) assertTrue(w.entry(doc, visitor, UK, FR).approved());   // reader, chamber, a refused-then-retried attempt ...
        assertEquals(0, w.imm.authorizations().get(visa.id()).orElseThrow().used());
    }

    @Test void expiredRevokedExhaustedAndFutureAuthorizationsEachGiveTheirOwnReason() {
        controlled();
        var doc = w.passport(visitor, UK);
        Authorization visa = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 10, 30, 1);
        w.nowMillis += 11 * DAY;
        var expired = w.entry(doc, visitor, UK, FR);
        assertEquals(DenialReason.AUTHORIZATION_EXPIRED, expired.reason());
        assertEquals(List.of("tourist_visa", "FRland"), expired.args(), "the private message names what expired and where");
        w.nowMillis = T0;
        w.imm.authorizations().revoke(visa.id(), w.nowMillis, "officer", "fraud");
        assertEquals(DenialReason.AUTHORIZATION_REVOKED, w.entry(doc, visitor, UK, FR).reason());

        UUID other = UUID.randomUUID();
        var d2 = w.passport(other, UK);
        Authorization single = w.grant(other, UK, FR, AuthKind.TOURIST_VISA, 90, 30, 1);
        assertTrue(w.entry(d2, other, UK, FR).approved());
        w.imm.authorizations().consume(single.id(), UUID.randomUUID());
        assertEquals(DenialReason.AUTHORIZATION_EXHAUSTED, w.entry(d2, other, UK, FR).reason());
    }

    @Test void aSingleEntryAuthorizationIsConsumedExactlyOncePerTransactionNoMatterHowOftenItIsReplayed() {
        controlled();
        Authorization visa = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 90, 30, 1);
        UUID tx = UUID.randomUUID();
        assertTrue(w.imm.authorizations().consume(visa.id(), tx));
        assertFalse(w.imm.authorizations().consume(visa.id(), tx), "a replayed effect or reconciliation changes nothing");
        assertFalse(w.imm.authorizations().consume(visa.id(), tx));
        var after = w.imm.authorizations().get(visa.id()).orElseThrow();
        assertEquals(1, after.used());
        assertEquals(0, after.remaining());
        assertEquals(Authorization.Status.EXHAUSTED, after.statusAt(w.nowMillis));
    }

    @Test void multipleEntryCountsDownAndUnlimitedNeverRunsOut() {
        Authorization three = w.grant(visitor, UK, FR, AuthKind.ETA, 365, 90, 3);
        for (int i = 0; i < 3; i++) w.imm.authorizations().consume(three.id(), UUID.randomUUID());
        assertEquals(Authorization.Status.EXHAUSTED, w.imm.authorizations().get(three.id()).orElseThrow().statusAt(w.nowMillis));
        assertEquals(3, w.imm.authorizations().get(three.id()).orElseThrow().used(), "never counts past its limit");
        Authorization unlimited = w.grant(visitor, UK, FR, AuthKind.ETA, 365, 90, 0);
        for (int i = 0; i < 150; i++) w.imm.authorizations().consume(unlimited.id(), UUID.randomUUID());
        var u = w.imm.authorizations().get(unlimited.id()).orElseThrow();
        assertEquals(Authorization.Status.ACTIVE, u.statusAt(w.nowMillis));
        assertEquals(-1, u.remaining());
        assertTrue(u.consumedTx().size() <= Authorization.KEEP_TX, "bounded memory");
    }

    @Test void anAuthorizationBelongsToItsHolderAndItsNationality() {
        controlled();
        var doc = w.passport(visitor, UK);
        w.grant(UUID.randomUUID(), UK, FR, AuthKind.TOURIST_VISA, 90, 30, 1);                       // someone else's
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
        w.grant(visitor, DE, FR, AuthKind.TOURIST_VISA, 90, 30, 1);                                 // the same person's, but for a German passport
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
        var german = w.passport(visitor, DE);                                                       // dual national: presenting the German one works
        assertTrue(w.entry(german, visitor, DE, FR).approved());
    }

    @Test void anEtaIsEnoughWhereAnEtaIsRequiredButNotWhereAVisaIs() {
        w.setPolicy(FR, ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR).withRows(List.of(new Row(Subject.country(UK), Rule.of(Access.ETA_REQUIRED)))));
        var doc = w.passport(visitor, UK);
        assertEquals(DenialReason.ETA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
        w.grant(visitor, UK, FR, AuthKind.ETA, 365, 90, 0);
        assertTrue(w.entry(doc, visitor, UK, FR).approved());
        controlled();
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason(), "an ETA is not a visa");
    }

    @Test void theSoonestToExpireUsableAuthorizationIsUsedFirst() {
        controlled();
        var doc = w.passport(visitor, UK);
        Authorization later = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 80, 30, 1);
        Authorization sooner = w.grant(visitor, UK, FR, AuthKind.TOURIST_VISA, 20, 30, 1);
        assertEquals(sooner.id(), w.entry(doc, visitor, UK, FR).info().authorizationId());
        w.imm.authorizations().consume(sooner.id(), UUID.randomUUID());
        assertEquals(later.id(), w.entry(doc, visitor, UK, FR).info().authorizationId());
    }

    @Test void aResidencePermitAdmitsWithoutAnyOtherRequirementAndCanBeSwitchedOff() {
        controlled();
        var doc = w.passport(visitor, UK);
        w.grant(visitor, UK, FR, AuthKind.RESIDENCE, 1000, 0, 0);
        var d = w.entry(doc, visitor, UK, FR);
        assertTrue(d.approved());
        assertEquals("resident", d.info().basis());
        assertEquals(0, d.info().stayUntilMillis());
        w.setPolicy(FR, w.policyOf(FR).withFlags(true, true, 0, false));
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
    }

    @Test void aTransitAllowanceLetsAnUnauthorizedTravellerPassThroughForHoursOnly() {
        controlled();
        w.setPolicy(FR, w.policyOf(FR).withFallback(new Rule(Access.VISA_REQUIRED, 0, 12)));
        var doc = w.passport(visitor, UK);
        var d = w.entry(doc, visitor, UK, FR);
        assertTrue(d.approved());
        assertTrue(d.info().basis().startsWith("transit:"));
        assertEquals(w.nowMillis + 12 * AccessResolver.HOUR_MS, d.info().stayUntilMillis());
    }

    @Test void ownNationalsAlwaysComeHomeEvenWhenForeignersAreProhibitedAndNeverNeedAuthorizations() {
        w.setPolicy(FR, ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR).withFallback(Rule.of(Access.PROHIBITED)));
        UUID citizen = UUID.randomUUID();
        var d = w.entry(w.passport(citizen, FR), citizen, UK, FR);
        assertTrue(d.approved());
        assertEquals("own_national", d.info().basis());
    }

    @Test void anIndividualRestrictionRefusesForeignersButNeverOwnNationals() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        var doc = w.passport(visitor, UK);
        w.imm.restrictions().add(new Restriction(UUID.randomUUID(), FR, visitor, "v", "unpaid fine", w.nowMillis, w.nowMillis + DAY, "officer", 0, ""));
        var d = w.entry(doc, visitor, UK, FR);
        assertEquals(DenialReason.ENTRY_RESTRICTED, d.reason());
        assertEquals(List.of("FRland", "unpaid fine"), d.args());
        w.nowMillis += 2 * DAY;
        assertTrue(w.entry(doc, visitor, UK, FR).approved(), "time-limited");
        UUID citizen = UUID.randomUUID();
        w.imm.restrictions().add(new Restriction(UUID.randomUUID(), FR, citizen, "c", "x", w.nowMillis, 0, "officer", 0, ""));
        assertTrue(w.entry(w.passport(citizen, FR), citizen, UK, FR).approved(), "a country's own citizens are never locked out");
    }

    @Test void liftingARestrictionIsImmediateAndRepeatable() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        var doc = w.passport(visitor, UK);
        Restriction r = new Restriction(UUID.randomUUID(), FR, visitor, "v", "reason", w.nowMillis, 0, "officer", 0, "");
        w.imm.restrictions().add(r);
        assertFalse(w.entry(doc, visitor, UK, FR).approved());
        assertTrue(w.imm.restrictions().lift(r.id(), w.nowMillis, "officer"));
        assertFalse(w.imm.restrictions().lift(r.id(), w.nowMillis, "officer"));
        assertTrue(w.entry(doc, visitor, UK, FR).approved());
    }
}
