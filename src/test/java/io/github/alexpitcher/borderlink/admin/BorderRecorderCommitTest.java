package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.registry.Retention;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The write boundary of a completed crossing: what a save taken right after the commit (a crash window) would contain. */
class BorderRecorderCommitTest {

    static Definitions defs() {
        return Definitions.EMPTY.withCountry(new Country("x:fr", "France", "French", "FRA", 30, true, EntryPolicy.open()))
                .withCountry(new Country("x:de", "Germany", "German", "DEU", 30, true, EntryPolicy.open()))
                .withCheckpoint(new Checkpoint("x:cp", "Gare", "x:de", "x:fr"));
    }

    static CompoundTag save(BorderLinkData d) {
        return DataNbt.write(d.passports(), d.crossings(), d.definitions(), d.territory(), d.ledger(), d.bms());
    }

    @Test void aSaveTakenRightAfterTheCommitHoldsTheCrossingInBothStores() {
        var data = new BorderLinkData();
        data.setDefinitions(defs());
        UUID tx = UUID.randomUUID(), player = UUID.randomUUID(), passport = UUID.randomUUID(), equipment = UUID.randomUUID();
        var meta = BorderRecorder.metaFor(data, equipment, "x:cp", passport, "Alice").orElseThrow();
        var event = BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", 1_700_000_000_000L);
        assertTrue(BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 99L), Retention.UNLIMITED, event));

        var back = DataNbt.read(save(data));    // no other step between the commit and this save
        assertTrue(back.crossings().contains(tx), "compatibility log");
        assertEquals(1, back.ledger().size());
        var e = back.ledger().all().get(0);
        assertEquals(Outcome.CLEARED, e.outcome());
        assertEquals(passport, e.passportId());
        assertEquals(equipment, e.equipmentId());
        assertEquals("x:fr", e.authorityCountryId());
        assertEquals(Clearance.ENTRY, e.clearance());
        assertTrue(back.problems().isEmpty(), back.problems().toString());
    }

    @Test void recoveryOfTheSameTransactionAfterTheCommitCannotAddAnInterruption() {
        var data = new BorderLinkData();
        data.setDefinitions(defs());
        UUID tx = UUID.randomUUID(), player = UUID.randomUUID(), passport = UUID.randomUUID();
        var meta = BorderRecorder.metaFor(data, UUID.randomUUID(), "x:cp", passport, "Alice").orElseThrow();
        BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 99L), Retention.UNLIMITED,
                BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", 5L));
        var late = BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.INTERRUPTED, "server_restart", 6L);
        assertFalse(data.ledger().add(late, BorderRecorder.retention(), 6L), "one terminal event per transaction");
        assertEquals(1, data.ledger().size());
        // committing again (a replay) is a no-op in both stores
        assertFalse(BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 99L), Retention.UNLIMITED,
                BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", 7L)));
        assertEquals(1, data.crossings().size());
    }

    @Test void theMetaCapturedAtAcceptanceCarriesPassportAndGateIdentity() {
        var data = new BorderLinkData();
        data.setDefinitions(defs());
        UUID passport = UUID.randomUUID(), equipment = UUID.randomUUID();
        var meta = BorderRecorder.metaFor(data, equipment, "x:cp", passport, "Alice").orElseThrow();
        assertEquals(passport, meta.passportId());
        assertEquals(equipment, meta.equipmentId());
        assertEquals("x:fr", meta.authorityCountryId());
        // the checkpoint being reconfigured later does not change what the event says
        data.setDefinitions(defs().withCheckpoint(new Checkpoint("x:cp", "Gare", "x:fr", "x:de")));
        var e = BorderRecorder.build(meta, UUID.randomUUID(), UUID.randomUUID(), passport, equipment, Outcome.INTERRUPTED, "closed_by_admin", 1L);
        assertEquals("x:fr", e.authorityCountryId());
        assertEquals(passport, e.passportId());
    }
}
