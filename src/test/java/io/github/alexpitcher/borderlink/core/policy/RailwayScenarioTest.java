package io.github.alexpitcher.borderlink.core.policy;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.immigration.*;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The cross-border railway scenario, expressed as configuration only (nothing about it is hard-coded): the origin country checks the
 * traveller on the way out <em>before boarding</em>, the destination checks them on the way in <em>after alighting</em>, and the
 * reverse journey mirrors it. Four ordinary checkpoints, two countries, one policy each.
 *
 * <p>The engine decides each checkpoint on its own: an exit check never decides entry and never consumes an authorization, and the
 * entry check never needs the exit check to have happened (BorderLink does not infer boarding from a departure clearance).
 */
class RailwayScenarioTest {

    static final String FR = "x:france", EN = "x:england";
    static final long NOW = 1_800_000_000_000L;
    static final long TICK = 1_000;

    final PolicyEngine engine = new PolicyEngine();
    final ImmigrationRegistry imm = new ImmigrationRegistry();
    final PassportRegistry passports = new PassportRegistry();
    Definitions defs;
    Country france, england;
    UUID anna = UUID.randomUUID(), bill = UUID.randomUUID();
    UUID annaFr, billEn;

    @BeforeEach void setUp() {
        france = new Country(FR, "France", "French", "FRA", 30, true, EntryPolicy.open());
        england = new Country(EN, "England", "English", "ENG", 30, true, EntryPolicy.open());
        defs = Definitions.EMPTY.withCountry(france).withCountry(england)
                .withCheckpoint(new Checkpoint("rail:fr-exit", "Paris — exit control", FR, EN, FR, Set.of(), false))
                .withCheckpoint(new Checkpoint("rail:en-entry", "London — entry control", FR, EN, EN, Set.of(), false))
                .withCheckpoint(new Checkpoint("rail:en-exit", "London — exit control", EN, FR, EN, Set.of(), false))
                .withCheckpoint(new Checkpoint("rail:fr-entry", "Paris — entry control", EN, FR, FR, Set.of(), false));
        annaFr = passports.issue(UUID.randomUUID(), anna, "Anna", france, 0).orElseThrow().id();
        billEn = passports.issue(UUID.randomUUID(), bill, "Bill", england, 0).orElseThrow().id();
        // England: a French traveller needs an ETA. France: English travellers are visa-free for 90 days.
        imm.save(england, ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, EN)
                .withRows(List.of(new Row(Subject.country(FR), Rule.of(Access.ETA_REQUIRED)))), NOW, "t");
        imm.save(france, ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR)
                .withRows(List.of(new Row(Subject.country(EN), Rule.of(Access.VISA_FREE, 90)))), NOW, "t");
    }

    Decision at(String checkpoint, UUID who, UUID passport) {
        return engine.evaluate(Stage.CHAMBER, new Presentation(who, passport, checkpoint),
                new PolicyEngine.Context(defs, passports, imm, TICK, NOW));
    }

    Authorization eta(UUID holder) {
        return new Authorization(UUID.randomUUID(), AuthKind.ETA, EN, holder, "Anna", FR, NOW - 1000, NOW - 1000, NOW + 86_400_000L, 30, 1, 0, List.of(), 0, "", "", 1);
    }

    @Test void theOriginExitCheckOnlyChecksTheDocumentAndNeverDecidesEntryOrConsumesAnything() {
        Decision d = at("rail:fr-exit", anna, annaFr);
        assertTrue(d.approved(), "France lets its own traveller leave");
        assertEquals("exit", d.info().basis());
        assertNull(d.info().authorizationId());
        // the destination's rule (ETA) is not applied at the origin: leaving France with no ETA is not France's concern
        assertTrue(d.approved());
    }

    @Test void theDestinationEntryCheckAppliesTheDestinationsPolicyAfterAlighting() {
        Decision refused = at("rail:en-entry", anna, annaFr);
        assertFalse(refused.approved());
        assertEquals(DenialReason.ETA_REQUIRED, refused.reason());
        var auth = eta(anna);
        imm.authorizations().add(auth);
        Decision admitted = at("rail:en-entry", anna, annaFr);
        assertTrue(admitted.approved());
        assertEquals(auth.id(), admitted.info().authorizationId());
        assertTrue(admitted.info().basis().startsWith("authorization:eta"), admitted.info().basis());
        assertTrue(admitted.info().stayUntilMillis() > NOW);
    }

    @Test void theEntryCheckDoesNotDependOnTheExitCheckHavingHappened() {
        imm.authorizations().add(eta(anna));
        // no exit decision was ever taken; the entry decision is the same: departure clearance is never read as proof of boarding
        assertTrue(at("rail:en-entry", anna, annaFr).approved());
    }

    @Test void theReverseJourneyMirrorsIt() {
        assertTrue(at("rail:en-exit", bill, billEn).approved(), "England lets its own traveller leave");
        Decision in = at("rail:fr-entry", bill, billEn);
        assertTrue(in.approved(), "France admits an English traveller visa-free");
        assertTrue(in.info().basis().startsWith("visa_free"), in.info().basis());
        assertTrue(in.info().stayUntilMillis() > NOW + 80L * 86_400_000L, "a 90 day stay");
        assertEquals(1, in.info().policyRevision(), "the decision records the policy revision of the authority that took it");
    }

    @Test void aSecondPolicyRevisionIsRecordedOnTheNextDecision() {
        imm.save(france, imm.effective(france).withFallback(Rule.of(Access.PROHIBITED)), NOW, "t");
        imm.save(france, imm.effective(france).withRows(List.of()), NOW, "t");
        Decision in = at("rail:fr-entry", bill, billEn);
        assertEquals(imm.revision(FR), in.info().policyRevision());
        assertTrue(in.info().policyRevision() >= 2);
    }

    @Test void aSingleEntryAuthorizationIsExhaustedOnlyOnceTheEntryIsCompleted() {
        var auth = eta(anna);
        imm.authorizations().add(auth);
        assertTrue(at("rail:en-entry", anna, annaFr).approved());
        assertTrue(at("rail:en-entry", anna, annaFr).approved(), "deciding is not consuming: a refused or abandoned attempt leaves it intact");
        imm.authorizations().consume(auth.id(), UUID.randomUUID());
        assertEquals(DenialReason.AUTHORIZATION_EXHAUSTED, at("rail:en-entry", anna, annaFr).reason());
    }
}
