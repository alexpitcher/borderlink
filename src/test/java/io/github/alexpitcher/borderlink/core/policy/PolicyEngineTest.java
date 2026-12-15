package io.github.alexpitcher.borderlink.core.policy;

import static io.github.alexpitcher.borderlink.core.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationRegistry;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PolicyEngineTest {
    private final PolicyEngine engine = new PolicyEngine();
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private PassportRegistry reg;
    private PassportRecord borPass;
    private static final long NOW = 1_000;

    @BeforeEach
    void setUp() {
        reg = new PassportRegistry();
        borPass = reg.issue(UUID.randomUUID(), alice, "Alice", BOREALIS, 0).orElseThrow();
    }

    private Decision eval(Stage s, UUID who, UUID passport, String cp, long now) {
        return engine.evaluate(s, new Presentation(who, passport, cp), defs(), reg, now);
    }

    @Test
    void validHolderWithAgreementIsApprovedAtBothStages() {
        assertTrue(eval(Stage.READER, alice, borPass.id(), CP_BOR_TO_AUR, NOW).approved());
        Decision d = eval(Stage.CHAMBER, alice, borPass.id(), CP_BOR_TO_AUR, NOW);
        assertTrue(d.approved());
        assertEquals(borPass.id(), d.passportId());
        assertEquals(BOR, d.nationalityId());
    }

    @Test
    void missingDocumentIsRefused() {
        assertEquals(DenialReason.NO_DOCUMENT, eval(Stage.READER, alice, null, CP_BOR_TO_AUR, NOW).reason());
    }

    @Test
    void forgedOrUnknownIdIsRefused() {
        // A client can put any UUID on an item; only registry records count.
        assertEquals(DenialReason.UNKNOWN_DOCUMENT, eval(Stage.READER, alice, UUID.randomUUID(), CP_BOR_TO_AUR, NOW).reason());
    }

    @Test
    void someoneElsesPassportIsRefused() {
        assertEquals(DenialReason.WRONG_HOLDER, eval(Stage.READER, bob, borPass.id(), CP_BOR_TO_AUR, NOW).reason());
    }

    @Test
    void revokedAndReplacedAreNeverValid() {
        UUID replacement = UUID.randomUUID();
        reg.replace(replacement, alice, "Alice", BOREALIS, 10);
        assertEquals(DenialReason.DOCUMENT_REPLACED, eval(Stage.READER, alice, borPass.id(), CP_BOR_TO_AUR, NOW).reason());
        assertTrue(eval(Stage.CHAMBER, alice, replacement, CP_BOR_TO_AUR, NOW).approved());
        reg.revoke(replacement, 20, "test");
        assertEquals(DenialReason.DOCUMENT_REVOKED, eval(Stage.READER, alice, replacement, CP_BOR_TO_AUR, NOW).reason());
    }

    @Test
    void expiryIsExactToTheTick() {
        long expires = borPass.expiresAtTick();
        assertTrue(eval(Stage.READER, alice, borPass.id(), CP_BOR_TO_AUR, expires - 1).approved());
        assertEquals(DenialReason.DOCUMENT_EXPIRED, eval(Stage.READER, alice, borPass.id(), CP_BOR_TO_AUR, expires).reason());
    }

    @Test
    void destinationPolicyRefusesAtChamberStageOnly() {
        // Aurelian traveller heading into Borealis, which only admits its own nationals.
        PassportRecord aurPass = reg.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        assertTrue(eval(Stage.READER, alice, aurPass.id(), CP_AUR_TO_BOR, NOW).approved(), "document itself is fine at the reader");
        Decision d = eval(Stage.CHAMBER, alice, aurPass.id(), CP_AUR_TO_BOR, NOW);
        assertFalse(d.approved());
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED, d.reason());
        assertEquals("Borealis", d.args().get(0));
    }

    @Test
    void ownNationalsAreAdmittedUnlessDisabled() {
        PassportRecord aurPass = reg.issue(UUID.randomUUID(), alice, "Alice", AURELIA, 0).orElseThrow();
        // Aurelian re-entering Aurelia from Borealis.
        assertTrue(eval(Stage.CHAMBER, alice, aurPass.id(), CP_BOR_TO_AUR, NOW).approved());

        Country strict = new Country(AUR, "Republic of Aurelia", "Aurelian", "AUR", 30, true,
                new EntryPolicy(EntryPolicy.Mode.OPEN, Set.of(), false, 0));
        Definitions strictDefs = new Definitions(Map.of(AUR, strict, BOR, BOREALIS), defs().checkpoints());
        Decision d = engine.evaluate(Stage.CHAMBER, new Presentation(alice, aurPass.id(), CP_BOR_TO_AUR), strictDefs, reg, NOW);
        assertEquals(DenialReason.ENTRY_NOT_PERMITTED, d.reason());
    }

    @Test
    void minimumRemainingValidityIsEnforced() {
        Country picky = new Country(AUR, "Republic of Aurelia", "Aurelian", "AUR", 30, true,
                new EntryPolicy(EntryPolicy.Mode.OPEN, Set.of(), true, 5));
        Definitions d = new Definitions(Map.of(AUR, picky, BOR, BOREALIS), defs().checkpoints());
        long nearlyExpired = borPass.expiresAtTick() - TimeUnits.daysToTicks(4);
        Decision no = engine.evaluate(Stage.CHAMBER, new Presentation(alice, borPass.id(), CP_BOR_TO_AUR), d, reg, nearlyExpired);
        assertEquals(DenialReason.DOCUMENT_EXPIRES_TOO_SOON, no.reason());
        long fine = borPass.expiresAtTick() - TimeUnits.daysToTicks(6);
        assertTrue(engine.evaluate(Stage.CHAMBER, new Presentation(alice, borPass.id(), CP_BOR_TO_AUR), d, reg, fine).approved());
    }

    @Test
    void unknownCheckpointOrMissingCountryFailsClosed() {
        assertEquals(DenialReason.CHECKPOINT_UNAVAILABLE, eval(Stage.READER, alice, borPass.id(), "test:nope", NOW).reason());
        Definitions orphan = new Definitions(Map.of(BOR, BOREALIS),
                Map.of(CP_BOR_TO_AUR, new Checkpoint(CP_BOR_TO_AUR, "x", BOR, AUR)));
        assertEquals(DenialReason.CHECKPOINT_UNAVAILABLE,
                engine.evaluate(Stage.READER, new Presentation(alice, borPass.id(), CP_BOR_TO_AUR), orphan, reg, NOW).reason());
    }

    @Test
    void removedIssuerCountryFailsClosed() {
        Definitions noBor = new Definitions(Map.of(AUR, AURELIA, "test:x", BOREALIS),
                Map.of(CP_BOR_TO_AUR, new Checkpoint(CP_BOR_TO_AUR, "x", "test:x", AUR)));
        assertEquals(DenialReason.ISSUER_UNKNOWN,
                engine.evaluate(Stage.READER, new Presentation(alice, borPass.id(), CP_BOR_TO_AUR), noBor, reg, NOW).reason());
    }

    @Test
    void aPassportOfAnotherDimensionsNetworkIsRefusedUnlessTheServerAcceptsThem() {
        var pres = new Presentation(alice, borPass.id(), CP_BOR_TO_AUR);
        var refusing = new PolicyEngine.Context(defs(), reg, new ImmigrationRegistry(), NOW, 0, id -> !id.equals(BOR));
        var d = engine.evaluate(Stage.READER, pres, refusing);
        assertEquals(DenialReason.OTHER_NETWORK, d.reason());
        assertEquals(java.util.List.of(BOREALIS.displayName()), d.args(), "the denial names the issuing country");
        var accepting = new PolicyEngine.Context(defs(), reg, new ImmigrationRegistry(), NOW, 0);
        assertNotEquals(DenialReason.OTHER_NETWORK, engine.evaluate(Stage.READER, pres, accepting).reason());
        var preview = engine.preview(reg.get(borPass.id()).orElseThrow(), AUR, refusing);
        assertFalse(preview.admitted());
        assertEquals(DenialReason.OTHER_NETWORK, preview.denial());
    }

    @Test
    void everyDenialReasonHasAStableLangKey() {
        for (DenialReason r : DenialReason.values()) {
            assertEquals("borderlink.denial." + r.name().toLowerCase(), r.translationKey());
        }
    }
}
