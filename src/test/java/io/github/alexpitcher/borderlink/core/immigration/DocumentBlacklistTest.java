package io.github.alexpitcher.borderlink.core.immigration;

import static io.github.alexpitcher.borderlink.core.immigration.ImmFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.PolicyEngine;
import io.github.alexpitcher.borderlink.core.policy.Stage;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The authority-scoped passport blacklist (#65), driven through the one real evaluator. */
class DocumentBlacklistTest {

    private final ImmFixtures w = new ImmFixtures();
    private final UUID visitor = UUID.randomUUID();

    private BlacklistedDocument blacklist(String authority, PassportRecord doc, long until) {
        var b = new BlacklistedDocument(UUID.randomUUID(), authority, doc.id(), doc.serial(), doc.holderName(), "test", w.nowMillis, until, "admin", 0, "");
        assertTrue(w.imm.blacklist().add(b, w.nowMillis));
        return b;
    }

    @Test void aBlacklistIsEnforcedOnlyByTheAuthorityThatSetIt() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        w.preset(DE, Preset.PASSPORT_CONTROL);
        PassportRecord uk = w.passport(visitor, UK);
        blacklist(FR, uk, 0);   // France blacklists a UK passport
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, w.decide(Stage.READER, uk.id(), visitor, entryId(UK, FR)).reason(), "France's entry checkpoint");
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, w.decide(Stage.READER, uk.id(), visitor, exitId(FR, UK)).reason(), "France's departure check is France's authority too");
        assertTrue(w.decide(Stage.CHAMBER, uk.id(), visitor, entryId(UK, DE)).approved(), "Germany is unaffected");
        assertTrue(w.decide(Stage.CHAMBER, uk.id(), visitor, exitId(UK, FR)).approved(), "the UK's own departure check is the UK's authority");
        assertEquals(PassportStatus.ACTIVE, w.passports.get(uk.id()).orElseThrow().status(), "the issuer's record is untouched");
    }

    @Test void removingItRestoresPassageButNeverUndoesARevocation() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        PassportRecord uk = w.passport(visitor, UK);
        var b = blacklist(FR, uk, 0);
        assertFalse(w.entry(uk, visitor, UK, FR).approved());
        assertTrue(w.imm.blacklist().lift(b.id(), w.nowMillis + 1, "admin"));
        assertFalse(w.imm.blacklist().lift(b.id(), w.nowMillis + 2, "admin"), "lifting twice is refused");
        assertTrue(w.entry(uk, visitor, UK, FR).approved());
        w.passports.revoke(uk.id(), 5, "issuer revoked");
        assertEquals(DenialReason.DOCUMENT_REVOKED, w.entry(uk, visitor, UK, FR).reason(), "a revocation is the issuer's and stays");
        assertTrue(w.imm.blacklist().all().get(0).liftedAt() > 0, "history is kept");
    }

    @Test void itCanExpire() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        PassportRecord uk = w.passport(visitor, UK);
        blacklist(FR, uk, w.nowMillis + 10 * DAY);
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, w.entry(uk, visitor, UK, FR).reason());
        w.nowMillis += 10 * DAY;
        assertTrue(w.entry(uk, visitor, UK, FR).approved());
    }

    @Test void overlappingProblemsHaveAFixedPriority() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        PassportRecord uk = w.passport(visitor, UK);
        blacklist(FR, uk, 0);
        UUID thief = UUID.randomUUID();
        assertEquals(DenialReason.WRONG_HOLDER, w.decide(Stage.READER, uk.id(), thief, entryId(UK, FR)).reason(), "someone else's passport first");
        w.passports.revoke(uk.id(), 5, "x");
        assertEquals(DenialReason.DOCUMENT_REVOKED, w.entry(uk, visitor, UK, FR).reason(), "the issuer's revocation before the authority's blacklist");
        UUID late = UUID.randomUUID();
        PassportRecord expired = w.passports.issue(UUID.randomUUID(), late, "e", w.country(UK), -10_000_000L).orElseThrow();
        blacklist(FR, expired, 0);
        assertTrue(expired.isExpiredAt(w.nowTick));
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, w.entry(expired, late, UK, FR).reason(), "a blacklisted expired passport is a security incident, not an expiry");
    }

    @Test void openBordersStillRefusesADeliberatelyPresentedSecurityDocumentButNotAnAbsentOrOrdinaryOne() {
        w.preset(FR, Preset.OPEN_BORDERS);
        assertTrue(w.decide(Stage.READER, null, visitor, entryId(UK, FR)).anonymous(), "no document: anonymous passage stays");
        PassportRecord uk = w.passport(visitor, UK);
        assertTrue(w.entry(uk, visitor, UK, FR).approved());
        blacklist(FR, uk, 0);
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, w.entry(uk, visitor, UK, FR).reason());
        assertEquals(DenialReason.WRONG_HOLDER, w.decide(Stage.READER, uk.id(), UUID.randomUUID(), entryId(UK, FR)).reason());
        PassportRecord other = w.passport(UUID.randomUUID(), UK);
        w.passports.revoke(other.id(), 5, "x");
        assertEquals(DenialReason.DOCUMENT_REVOKED, w.entry(other, other.holderId(), UK, FR).reason());
        UUID late = UUID.randomUUID();
        PassportRecord expired = w.passports.issue(UUID.randomUUID(), late, "e", w.country(UK), -10_000_000L).orElseThrow();
        assertTrue(w.entry(expired, late, UK, FR).approved(), "an expired passport is merely unusable: open borders let it pass");
    }

    @Test void thePreviewAgreesWithTheGate() {
        w.preset(FR, Preset.PASSPORT_CONTROL);
        PassportRecord uk = w.passport(visitor, UK);
        var ctx = new PolicyEngine.Context(w.defs(), w.passports, w.imm, w.nowTick, w.nowMillis);
        assertTrue(w.engine.preview(uk, FR, ctx).admitted());
        blacklist(FR, uk, 0);
        var pv = w.engine.preview(uk, FR, ctx);
        assertFalse(pv.admitted());
        assertEquals(DenialReason.DOCUMENT_BLACKLISTED, pv.denial());
        assertTrue(w.engine.preview(uk, DE, ctx).admitted(), "another authority's preview is unaffected");
    }

    @Test void theRegistryRejectsADuplicateInForceButAllowsAFreshOneAfterALift() {
        PassportRecord uk = w.passport(visitor, UK);
        var b = blacklist(FR, uk, 0);
        var dup = new BlacklistedDocument(UUID.randomUUID(), FR, uk.id(), uk.serial(), "x", "again", w.nowMillis, 0, "admin", 0, "");
        assertFalse(w.imm.blacklist().add(dup, w.nowMillis));
        assertTrue(w.imm.blacklist().add(new BlacklistedDocument(UUID.randomUUID(), DE, uk.id(), uk.serial(), "x", "other authority", w.nowMillis, 0, "admin", 0, ""), w.nowMillis),
                "another authority may blacklist the same passport");
        w.imm.blacklist().lift(b.id(), w.nowMillis, "admin");
        assertTrue(w.imm.blacklist().add(dup, w.nowMillis));
        assertThrows(IllegalArgumentException.class, () -> new BlacklistedDocument(UUID.randomUUID(), FR, uk.id(), "", "", " ", 0, 0, "", 0, ""));
        w.imm.blacklist().removeCountry(FR);
        assertTrue(w.imm.blacklist().all().stream().noneMatch(x -> x.authorityCountryId().equals(FR)));
    }

    @Test void itSurvivesAStorageRoundTripAndAnOlderSaveHasNone() {
        PassportRecord uk = w.passport(visitor, UK);
        var b = blacklist(FR, uk, w.nowMillis + DAY);
        w.imm.blacklist().lift(b.id(), w.nowMillis + 5, "admin");
        blacklist(DE, uk, 0);
        var problems = new ArrayList<String>();
        var back = ImmigrationNbt.read(ImmigrationNbt.write(w.imm), problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(w.imm.blacklist().all(), back.blacklist().all());
        assertTrue(back.blacklist().activeFor(DE, uk.id(), w.nowMillis).isPresent());
        assertTrue(back.blacklist().activeFor(FR, uk.id(), w.nowMillis).isEmpty());
        var old = ImmigrationNbt.write(w.imm);
        old.remove("blacklist");
        assertTrue(ImmigrationNbt.read(old, new ArrayList<>()).blacklist().all().isEmpty());
    }
}
