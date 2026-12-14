package io.github.alexpitcher.borderlink.core.immigration;

import static io.github.alexpitcher.borderlink.core.immigration.ImmFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.Stage;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The four presets, driven through the one real evaluator ({@code PolicyEngine}). */
class ImmigrationPolicyTest {

    private final ImmFixtures w = new ImmFixtures();
    private final UUID visitor = UUID.randomUUID();

    @Test void aNewCountryOnItsDefaultIsPassportControlWithNoAdvancedConfiguration() {
        // nothing saved: the default country (legacy "open" entry rules) behaves, and is labelled, as Passport Control
        assertFalse(w.imm.hasSavedPolicy(FR));
        assertEquals(Preset.PASSPORT_CONTROL, w.policyOf(FR).preset());
        var d = w.entry(w.passport(visitor, UK), visitor, UK, FR);
        assertTrue(d.approved());
        assertEquals(0, w.imm.revision(FR));
        assertNull(w.entry(null, visitor, UK, FR).passportId());
        assertEquals(DenialReason.NO_DOCUMENT, w.entry(null, visitor, UK, FR).reason());
    }

    @Test void openBordersAdmitsEveryoneWithOrWithoutADocumentAndOnlyLogsAValidOne() {
        w.preset(FR, Preset.OPEN_BORDERS);
        // no document at all: through the reader and the chamber, anonymously
        var reader = w.decide(Stage.READER, null, visitor, ImmFixtures.entryId(UK, FR));
        assertTrue(reader.approved());
        assertTrue(reader.anonymous());
        var chamber = w.decide(Stage.CHAMBER, null, visitor, ImmFixtures.entryId(UK, FR));
        assertTrue(chamber.approved() && chamber.anonymous());
        assertEquals("open_borders", chamber.info().basis());
        // a valid document is recognised (the log keeps who passed) ...
        var doc = w.passport(visitor, UK);
        var named = w.entry(doc, visitor, UK, FR);
        assertTrue(named.approved());
        assertEquals(doc.id(), named.passportId());
        // ... an unusable one (here: expired) simply does not stop anyone ...
        UUID late = UUID.randomUUID();
        var expired = w.passports.issue(UUID.randomUUID(), late, "e", w.country(UK), -10_000_000L).orElseThrow();
        assertTrue(w.entry(expired, late, UK, FR).approved());
        // ... but a revoked one that is deliberately presented is a security matter and is refused even here (#65)
        w.passports.revoke(doc.id(), 5, "x");
        assertEquals(DenialReason.DOCUMENT_REVOKED, w.entry(doc, visitor, UK, FR).reason());
        // leaving an open-borders country needs nothing either
        assertTrue(w.decide(Stage.CHAMBER, null, visitor, ImmFixtures.exitId(FR, UK)).anonymous());
    }

    @Test void passportControlNeedsAValidPassportAndNothingElse() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        assertEquals(DenialReason.NO_DOCUMENT, w.decide(Stage.READER, null, visitor, ImmFixtures.entryId(UK, FR)).reason());
        var doc = w.passport(visitor, UK);
        var d = w.entry(doc, visitor, UK, FR);
        assertTrue(d.approved());
        assertEquals(1, d.info().policyRevision());
        assertEquals("visa_free:fallback", d.info().basis());
        assertEquals(0, d.info().stayUntilMillis(), "passport control has no stay limit: nothing for an overstay alert to compare against");
        assertEquals(DenialReason.WRONG_HOLDER, w.entry(doc, UUID.randomUUID(), UK, FR).reason());
    }

    @Test void regionalUnionGivesFreeMovementToTheGroupAndAppliesExternalRulesToEveryoneElse() {
        w.preset(FR, Preset.REGIONAL_UNION);
        ImmigrationPolicy p = w.policyOf(FR);
        w.setPolicy(FR, p.withGroups(List.of(p.groups().get(0).withMembers(Set.of(FR, DE, ES)))));
        UUID german = UUID.randomUUID();
        var d = w.entry(w.passport(german, DE), german, DE, FR);
        assertTrue(d.approved());
        assertTrue(d.info().basis().startsWith("free_movement:group:union"), d.info().basis());
        // external rules are separate and configurable: tighten to ETA for the UK, prohibit the US
        w.setPolicy(FR, w.policyOf(FR).withRows(List.of(new Row(Subject.group("union"), Rule.of(Access.FREE_MOVEMENT)),
                new Row(Subject.country(UK), Rule.of(Access.ETA_REQUIRED)), new Row(Subject.country(US), Rule.of(Access.PROHIBITED)))));
        assertEquals(DenialReason.ETA_REQUIRED, w.entry(w.passport(visitor, UK), visitor, UK, FR).reason());
        UUID american = UUID.randomUUID();
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED, w.entry(w.passport(american, US), american, US, FR).reason());
        // the document check for outsiders is separately configurable
        assertTrue(w.policyOf(FR).documentRequired());
    }

    @Test void controlledImmigrationRequiresAVisaByDefaultButNationalsAndExemptionsStillWork() {
        w.preset(FR, Preset.CONTROLLED_IMMIGRATION);
        var doc = w.passport(visitor, UK);
        assertEquals(DenialReason.VISA_REQUIRED, w.entry(doc, visitor, UK, FR).reason());
        UUID national = UUID.randomUUID();
        assertTrue(w.entry(w.passport(national, FR), national, DE, FR).approved(), "own nationals never need a visa");
        w.setPolicy(FR, w.policyOf(FR).withRows(List.of(new Row(Subject.country(DE), Rule.of(Access.VISA_FREE, 30)))));
        UUID german = UUID.randomUUID();
        assertTrue(w.entry(w.passport(german, DE), german, DE, FR).approved(), "an explicit exemption");
    }

    @Test void legacyEntryRulesKeepDoingExactlyWhatTheyDid() {
        w.countries.put(DE, new io.github.alexpitcher.borderlink.core.model.Country(DE, "Deland", "Dish", "DEX", 100, true,
                new EntryPolicy(EntryPolicy.Mode.AGREEMENTS, Set.of(FR), true, 0)));
        UUID f = UUID.randomUUID(), u = UUID.randomUUID();
        assertTrue(w.entry(w.passport(f, FR), f, FR, DE).approved());
        var refused = w.entry(w.passport(u, UK), u, UK, DE);
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED, refused.reason());
        assertEquals(List.of("Deland", "UKish"), refused.args());
        assertEquals(Preset.CUSTOM, w.policyOf(DE).preset());
    }

    @Test void savingAnUnchangedPolicyDoesNotInflateTheVersionHistory() {
        w.preset(FR, Preset.CONTROLLED_IMMIGRATION);
        long r = w.imm.revision(FR);
        w.preset(FR, Preset.CONTROLLED_IMMIGRATION);
        assertEquals(r, w.imm.revision(FR));
        w.setPolicy(FR, w.policyOf(FR).withFallback(Rule.of(Access.ETA_REQUIRED)).customised());
        assertEquals(r + 1, w.imm.revision(FR));
        assertEquals(2, w.imm.history(FR).size());
        assertEquals(Access.VISA_REQUIRED, w.imm.version(FR, r).orElseThrow().policy().fallback().access(), "an old decision's revision can still be explained");
    }

    @Test void policyChangesApplyToTheNextDecisionAndTheRevisionIsRecorded() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        var doc = w.passport(visitor, UK);
        assertEquals(1, w.entry(doc, visitor, UK, FR).info().policyRevision());
        w.preset(FR, Preset.CONTROLLED_IMMIGRATION);
        var refused = w.entry(doc, visitor, UK, FR);
        assertEquals(2, refused.info().policyRevision(), "refusals carry the revision too");
        assertEquals(DenialReason.VISA_REQUIRED, refused.reason());
    }
}
