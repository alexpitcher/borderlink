package io.github.alexpitcher.borderlink.core.immigration;

import static io.github.alexpitcher.borderlink.core.immigration.ImmFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AgreementTest {

    private final ImmFixtures w = new ImmFixtures();
    private final AgreementRegistry reg = w.imm.agreements();
    private final UUID id = UUID.randomUUID();
    private final UUID visitor = UUID.randomUUID();

    private Terms bilateral(ProvisionType type, long from, long to) {
        return new Terms("FR-UK pact", Set.of(FR, UK), Terms.reciprocal(type, Set.of(FR, UK), 90, 0, Set.of()), from, to);
    }

    private void controlledBoth() {
        w.preset(FR, Preset.CONTROLLED_IMMIGRATION);
        w.preset(UK, Preset.CONTROLLED_IMMIGRATION);
    }

    // ---------------------------------------------------------------- lifecycle

    @Test void aProposalIsOnlyPendingUntilTheOtherPartyAcceptsForItself() {
        var r = reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "alice", w.nowMillis);
        assertTrue(r.ok());
        assertEquals(Agreement.Status.PROPOSED, reg.get(id).orElseThrow().statusAt(w.nowMillis));
        assertEquals(Set.of(UK), reg.get(id).orElseThrow().awaiting(), "the proposer accepted for its own country only");
        assertTrue(reg.activeAt(w.nowMillis).isEmpty());
        assertFalse(reg.accept(id, DE, w.nowMillis).ok(), "a non-party cannot accept");
        assertTrue(reg.accept(id, UK, w.nowMillis).nowEffective());
        assertEquals(Agreement.Status.ACTIVE, reg.get(id).orElseThrow().statusAt(w.nowMillis));
        assertEquals(1, reg.get(id).orElseThrow().revision());
    }

    @Test void theProposerMustBeAPartyAndAcceptingIsIdempotent() {
        assertFalse(reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), DE, "x", w.nowMillis).ok());
        reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "alice", w.nowMillis);
        assertTrue(reg.accept(id, FR, w.nowMillis).ok());
        assertEquals(Set.of(UK), reg.get(id).orElseThrow().awaiting());
    }

    @Test void aMultilateralAgreementActivatesOnlyWhenEveryPartyHasAccepted() {
        Terms t = new Terms("Union", Set.of(FR, DE, ES), Terms.reciprocal(ProvisionType.FREE_MOVEMENT, Set.of(FR, DE, ES), 0, 0, Set.of()), 0, 0);
        reg.propose(id, t, FR, "alice", w.nowMillis);
        assertFalse(reg.accept(id, DE, w.nowMillis).nowEffective());
        assertFalse(reg.get(id).orElseThrow().activeAt(w.nowMillis));
        assertTrue(reg.accept(id, ES, w.nowMillis).nowEffective());
        assertTrue(reg.get(id).orElseThrow().activeAt(w.nowMillis));
    }

    @Test void effectiveDateAndExpiryAreRealTimeAndAreEvaluatedAtEachDecision() {
        reg.propose(id, bilateral(ProvisionType.VISA_FREE, w.nowMillis + 5 * DAY, w.nowMillis + 20 * DAY), FR, "alice", w.nowMillis);
        reg.accept(id, UK, w.nowMillis);
        assertEquals(Agreement.Status.SCHEDULED, reg.get(id).orElseThrow().statusAt(w.nowMillis));
        assertEquals(Agreement.Status.ACTIVE, reg.get(id).orElseThrow().statusAt(w.nowMillis + 6 * DAY));
        assertEquals(Agreement.Status.EXPIRED, reg.get(id).orElseThrow().statusAt(w.nowMillis + 21 * DAY));
        controlledBoth();
        var doc = w.passport(visitor, UK);
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason(), "scheduled: not yet in force");
        w.nowMillis += 6 * DAY;
        var d = w.entry(doc, visitor, UK, FR);
        assertTrue(d.approved());
        assertTrue(d.info().basis().startsWith("visa_free:agreement:" + id + "@1"), d.info().basis());
        w.nowMillis += 15 * DAY;
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason(), "expired: back to the country's own rule");
    }

    @Test void decliningWithdrawingAndCancellingEndTheAgreementForFutureDecisionsOnly() {
        reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "alice", w.nowMillis);
        assertFalse(reg.withdraw(id, UK, "bob", w.nowMillis).ok(), "only the proposer may withdraw");
        assertTrue(reg.decline(id, UK, "bob", w.nowMillis).ok());
        assertEquals(Agreement.Status.REJECTED, reg.get(id).orElseThrow().statusAt(w.nowMillis));
        UUID second = UUID.randomUUID();
        reg.propose(second, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "alice", w.nowMillis);
        assertTrue(reg.withdraw(second, FR, "alice", w.nowMillis).ok());
        assertEquals(Agreement.Status.CANCELLED, reg.get(second).orElseThrow().statusAt(w.nowMillis));
        UUID third = UUID.randomUUID();
        reg.propose(third, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "alice", w.nowMillis);
        reg.accept(third, UK, w.nowMillis);
        controlledBoth();
        var doc = w.passport(visitor, UK);
        assertTrue(w.entry(doc, visitor, UK, FR).approved());
        assertTrue(reg.leave(third, UK, "bob", w.nowMillis).ok());
        assertEquals(Agreement.Status.CANCELLED, reg.get(third).orElseThrow().statusAt(w.nowMillis));
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
    }

    @Test void leavingAMultilateralAgreementKeepsTheRestAmongTheOthers() {
        Terms t = new Terms("Union", Set.of(FR, DE, ES), Terms.reciprocal(ProvisionType.FREE_MOVEMENT, Set.of(FR, DE, ES), 0, 0, Set.of()), 0, 0);
        reg.propose(id, t, FR, "a", w.nowMillis);
        reg.accept(id, DE, w.nowMillis);
        reg.accept(id, ES, w.nowMillis);
        assertTrue(reg.leave(id, ES, "e", w.nowMillis).ok());
        Agreement a = reg.get(id).orElseThrow();
        assertEquals(Agreement.Status.ACTIVE, a.statusAt(w.nowMillis));
        assertEquals(Set.of(FR, DE), a.terms().parties());
        assertEquals(2, a.revision());
        assertTrue(a.terms().provisions().stream().noneMatch(p -> p.granter().equals(ES) || p.beneficiary().equals(ES)));
        assertTrue(reg.leave(id, FR, "a", w.nowMillis).ok());
        assertEquals(Agreement.Status.CANCELLED, reg.get(id).orElseThrow().statusAt(w.nowMillis), "fewer than two parties left");
    }

    @Test void anAmendmentChangesNothingUntilEveryPartyAccepts() {
        reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "a", w.nowMillis);
        reg.accept(id, UK, w.nowMillis);
        Terms changed = new Terms("FR-UK pact", Set.of(FR, UK), Terms.reciprocal(ProvisionType.FREE_MOVEMENT, Set.of(FR, UK), 0, 0, Set.of()), 0, 0);
        assertTrue(reg.amend(id, changed, FR, "a", w.nowMillis).ok());
        assertEquals(ProvisionType.VISA_FREE, reg.get(id).orElseThrow().terms().provisions().get(0).type(), "the old terms keep applying");
        assertEquals(Set.of(UK), reg.get(id).orElseThrow().awaiting());
        assertFalse(reg.amend(id, reg.get(id).orElseThrow().terms(), FR, "a", w.nowMillis).ok(), "no-op amendments are refused");
        var accepted = reg.accept(id, UK, w.nowMillis);
        assertTrue(accepted.nowEffective());
        assertEquals(ProvisionType.FREE_MOVEMENT, reg.get(id).orElseThrow().terms().provisions().get(0).type());
        assertEquals(2, reg.get(id).orElseThrow().revision());
        // a declined amendment is dropped and the agreement carries on
        assertTrue(reg.amend(id, bilateral(ProvisionType.VISA_FREE, 0, 0), UK, "b", w.nowMillis).ok());
        assertTrue(reg.decline(id, FR, "a", w.nowMillis).ok());
        assertNull(reg.get(id).orElseThrow().amendment());
        assertEquals(Agreement.Status.ACTIVE, reg.get(id).orElseThrow().statusAt(w.nowMillis));
    }

    @Test void deletingACountryRemovesItFromEveryAgreement() {
        reg.propose(id, bilateral(ProvisionType.VISA_FREE, 0, 0), FR, "a", w.nowMillis);
        reg.accept(id, UK, w.nowMillis);
        UUID pending = UUID.randomUUID();
        reg.propose(pending, new Terms("x", Set.of(UK, DE), Terms.reciprocal(ProvisionType.VISA_FREE, Set.of(UK, DE), 30, 0, Set.of()), 0, 0), DE, "d", w.nowMillis);
        w.imm.removeCountry(UK, w.nowMillis);
        assertEquals(Agreement.Status.CANCELLED, reg.get(id).orElseThrow().statusAt(w.nowMillis));
        assertEquals(Agreement.Status.REJECTED, reg.get(pending).orElseThrow().statusAt(w.nowMillis));
    }

    // ---------------------------------------------------------------- effect on decisions

    private void active(Terms t) {
        reg.propose(id, t, t.parties().iterator().next(), "x", w.nowMillis);
        for (String p : t.parties()) reg.accept(id, p, w.nowMillis);
    }

    @Test void directionalProvisionsGrantOneWayOnly() {
        controlledBoth();
        active(new Terms("one way", Set.of(FR, UK), List.of(Provision.of(ProvisionType.FREE_MOVEMENT, FR, UK)), 0, 0));
        UUID brit = UUID.randomUUID(), frenchman = UUID.randomUUID();
        assertTrue(w.entry(w.passport(brit, UK), brit, UK, FR).approved(), "FR admits UK nationals");
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(w.passport(frenchman, FR), frenchman, FR, UK).reason(), "but UK does not admit FR nationals");
    }

    @Test void theMoreFavourableOfPolicyAndAgreementWinsAndAnEtaAgreementEasesAVisaRequirement() {
        controlledBoth();
        active(new Terms("eta pact", Set.of(FR, UK), Terms.reciprocal(ProvisionType.ETA_REQUIRED, Set.of(FR, UK), 0, 0, Set.of()), 0, 0));
        var doc = w.passport(visitor, UK);
        assertEquals(DenialReason.ETA_REQUIRED, w.entry(doc, visitor, UK, FR).reason(), "visa required -> ETA required");
        w.setPolicy(FR, w.policyOf(FR).withFallback(Rule.of(Access.VISA_FREE, 30)));
        assertTrue(w.entry(doc, visitor, UK, FR).approved(), "the agreement is not allowed to make a freer policy stricter");
    }

    @Test void anExplicitProhibitionOfThatCountryIsNeverOverriddenByAnAgreement() {
        controlledBoth();
        w.setPolicy(FR, w.policyOf(FR).withRows(List.of(new Row(Subject.country(UK), Rule.of(Access.PROHIBITED)))));
        active(bilateral(ProvisionType.FREE_MOVEMENT, 0, 0));
        var doc = w.passport(visitor, UK);
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED, w.entry(doc, visitor, UK, FR).reason());
        // a prohibition that came from a group or the fallback is overridable by an agreement
        w.setPolicy(FR, w.policyOf(FR).withRows(List.of()).withFallback(Rule.of(Access.PROHIBITED)));
        assertTrue(w.entry(doc, visitor, UK, FR).approved());
    }

    @Test void anAgreementNeverGrantsRightsOnBehalfOfACountryThatIsNotItsGranter() {
        controlledBoth();
        w.preset(DE, Preset.CONTROLLED_IMMIGRATION);
        active(new Terms("fr-uk", Set.of(FR, UK), Terms.reciprocal(ProvisionType.FREE_MOVEMENT, Set.of(FR, UK), 0, 0, Set.of()), 0, 0));
        UUID brit = UUID.randomUUID();
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(w.passport(brit, UK), brit, UK, DE).reason(), "Germany is not bound by a pact it is not party to");
    }

    @Test void transitProvisionAndPermitRecognition() {
        controlledBoth();
        active(new Terms("transit and permits", Set.of(FR, UK), List.of(
                new Provision(ProvisionType.TRANSIT, FR, UK, 0, 6, Set.of()),
                new Provision(ProvisionType.RECOGNISE_PERMITS, FR, UK, 0, 0, Set.of(AuthKind.TOURIST_VISA))), 0, 0));
        UUID american = UUID.randomUUID(), brit = UUID.randomUUID();
        var d = w.entry(w.passport(brit, UK), brit, UK, FR);
        assertTrue(d.approved());
        assertTrue(d.info().basis().startsWith("transit:"));
        // an American holding a UK-issued tourist visa is admitted to France, because France recognises UK visas
        var us = w.passport(american, US);
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(us, american, US, FR).reason(), "the transit right is the UK's, not everyone's");
        w.grant(american, US, UK, AuthKind.TOURIST_VISA, 30, 14, 1);
        var recognised = w.entry(us, american, US, FR);
        assertTrue(recognised.approved());
        assertTrue(recognised.info().basis().startsWith("authorization:tourist_visa"), recognised.info().basis());
        w.grant(american, US, UK, AuthKind.ETA, 30, 14, 1);
        UUID spaniard = UUID.randomUUID();
        w.grant(spaniard, ES, UK, AuthKind.ETA, 30, 14, 1);
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(w.passport(spaniard, ES), spaniard, ES, FR).reason(), "only the listed kinds are recognised");
    }

    @Test void conflictingProvisionsFromTwoAgreementsPickTheMostFavourableDeterministically() {
        controlledBoth();
        UUID a = UUID.fromString("00000000-0000-0000-0000-00000000000a"), b = UUID.fromString("00000000-0000-0000-0000-00000000000b");
        for (UUID x : List.of(b, a)) {   // insertion order must not matter
            reg.propose(x, new Terms("p" + x, Set.of(FR, UK), List.of(new Provision(ProvisionType.VISA_FREE, FR, UK, x == a ? 30 : 90, 0, Set.of())), 0, 0), FR, "x", w.nowMillis);
            reg.accept(x, UK, w.nowMillis);
        }
        var d = w.entry(w.passport(visitor, UK), visitor, UK, FR);
        assertTrue(d.approved());
        assertEquals(w.nowMillis + 90 * DAY, d.info().stayUntilMillis());
        assertTrue(d.info().basis().contains(b.toString()));
    }
}
