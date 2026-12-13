package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.border.*;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.registry.Retention;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DataNbtBorderEventsTest {

    static Definitions defs() {
        Country fr = new Country("x:fr", "France", "French", "FRA", 30, true, EntryPolicy.open());
        Country de = new Country("x:de", "Germany", "German", "DEU", 30, true, EntryPolicy.open());
        return Definitions.EMPTY.withCountry(fr).withCountry(de).withCheckpoint(new Checkpoint("x:cp", "Gare", "x:de", "x:fr"));
    }

    @Test void eventsAndGateStateSurviveARoundTrip() {
        var ledger = new BorderLedger();
        var e = new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "journey-7", Clearance.DEPARTURE, Outcome.ABANDONED, "did_not_exit", UUID.randomUUID(), "Alice",
                UUID.randomUUID(), "FRA-1", "x:fr", "x:fr", "x:cp", "Gare", UUID.randomUUID(), "x:fr", "x:de", 1_700_000_000_123L, false);
        ledger.add(e, BorderLedger.Retention.UNLIMITED, 0);
        var bms = new BmsState();
        UUID gate = UUID.randomUUID(), admin = UUID.randomUUID();
        bms.setOps(gate, BmsState.Ops.MAINTENANCE, "Bob", 55L);
        bms.setNotifications(admin, List.of(BmsState.NotifyKind.REFUSAL));
        bms.requestReset(gate);
        CompoundTag t = DataNbt.write(new PassportRegistry(), new CrossingLog(), defs(), new TerritoryState(), ledger, bms);
        var l = DataNbt.read(t);
        assertTrue(l.problems().isEmpty(), l.problems().toString());
        assertEquals(List.of(e), l.ledger().all());
        assertEquals(BmsState.Ops.MAINTENANCE, l.bms().opsOf(gate));
        assertEquals("Bob", l.bms().overrideOf(gate).orElseThrow().byName());
        assertEquals(Set.of(BmsState.NotifyKind.REFUSAL), l.bms().notificationsOf(admin));
        assertFalse(l.bms().resetPending(gate), "a reset request is transient");
    }

    @Test void oldCrossingsBecomeLedgerEventsWithoutInventedTimesOrEvents() {
        var passports = new PassportRegistry();
        var country = defs().country("x:fr").orElseThrow();
        UUID holder = UUID.randomUUID();
        var p = passports.issue(UUID.randomUUID(), holder, "Alice", country, 10L).orElseThrow();
        var log = new CrossingLog();
        UUID tx = UUID.randomUUID();
        log.add(new CrossingRecord(tx, p.id(), holder, "x:cp", "x:de", "x:fr", 4242L), Retention.UNLIMITED);
        log.add(new CrossingRecord(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "gone", "x:de", "x:fr", 9L), Retention.UNLIMITED);
        CompoundTag v2 = DataNbt.write(passports, log, defs());
        v2.putInt("schema", 2);
        v2.remove("ledger");
        v2.remove("bms");
        var l = DataNbt.read(v2);
        assertEquals(2, l.fromSchema());
        assertEquals(2, l.ledger().size());
        var first = l.ledger().all().get(0);
        assertEquals(tx, first.txId());
        assertEquals(Outcome.CLEARED, first.outcome());
        assertFalse(first.hasTime(), "a game tick is not a calendar time");
        assertTrue(first.legacy());
        assertEquals("Alice", first.playerName());
        assertEquals(p.serial(), first.passportSerial());
        assertEquals("x:fr", first.authorityCountryId());
        assertEquals(Clearance.ENTRY, first.clearance());
        var orphan = l.ledger().all().get(1);
        assertEquals("", orphan.playerName());
        assertEquals("", orphan.authorityCountryId(), "unknown checkpoint: the authority is not guessed (global administrators only)");
        assertFalse(orphan.directionKnown());
        assertEquals(2, l.crossings().size(), "the old log is untouched");
        // importing again from the same old data gives the same events (idempotent)
        assertEquals(l.ledger().all(), DataNbt.read(v2).ledger().all());
    }

    @Test void aDamagedEventIsSkippedAndReported() {
        var ledger = new BorderLedger();
        ledger.add(new BorderEvent(UUID.randomUUID(), null, "", Clearance.ENTRY, Outcome.CLEARED, "", UUID.randomUUID(), "A", null, "", "", "x:fr", "x:cp", "", null, "", "", 5L, false), BorderLedger.Retention.UNLIMITED, 0);
        CompoundTag t = DataNbt.write(new PassportRegistry(), new CrossingLog(), defs(), new TerritoryState(), ledger, new BmsState());
        ListTag list = t.getList("ledger", 10);
        CompoundTag bad = list.getCompound(0).copy();
        bad.putString("outcome", "NOPE");
        list.add(bad);
        var l = DataNbt.read(t);
        assertEquals(1, l.ledger().size());
        assertEquals(1, l.problems().size());
    }

    @Test void aCheckpointReassignedToAnotherJourneyDoesNotGiveOldCrossingsToANewAuthority() {
        var passports = new PassportRegistry();
        var log = new CrossingLog();
        UUID holder = UUID.randomUUID();
        // the crossing was recorded at x:cp when it ran x:de -> x:fr; today x:cp runs x:fr -> x:de (authority x:de)
        log.add(new CrossingRecord(UUID.randomUUID(), UUID.randomUUID(), holder, "x:cp", "x:de", "x:fr", 7L), Retention.UNLIMITED);
        var changed = defs().withCheckpoint(new Checkpoint("x:cp", "Gare", "x:fr", "x:de"));
        CompoundTag v2 = DataNbt.write(passports, log, changed);
        v2.putInt("schema", 2);
        v2.remove("ledger");
        var e = DataNbt.read(v2).ledger().all().get(0);
        assertEquals("", e.authorityCountryId(), "the new authority must not inherit history it never ran");
        assertFalse(e.directionKnown());
        assertEquals("x:de", e.fromCountryId(), "the journey itself was recorded and is kept");
        assertEquals("x:fr", e.toCountryId());
    }

    @Test void aCrossingMissingFromTheLedgerIsRestoredOnLoadAndTheLedgerIsNeverBehind() {
        var passports = new PassportRegistry();
        var log = new CrossingLog();
        UUID tx = UUID.randomUUID();
        log.add(new CrossingRecord(tx, UUID.randomUUID(), UUID.randomUUID(), "x:cp", "x:de", "x:fr", 7L), Retention.UNLIMITED);
        // schema 3 with a ledger that lacks the crossing (a crash between the two stores, or an older build)
        CompoundTag saved = DataNbt.write(passports, log, defs(), new TerritoryState(), new BorderLedger(), new BmsState());
        var loaded = DataNbt.read(saved);
        assertEquals(1, loaded.ledger().size());
        assertTrue(loaded.ledger().hasTransaction(tx));
        assertEquals(Outcome.CLEARED, loaded.ledger().all().get(0).outcome());
        assertFalse(loaded.problems().isEmpty(), "the repair is reported, not silent");
        // and an interrupted attempt recovery would write for the same transaction is ignored
        var interrupted = new BorderEvent(UUID.randomUUID(), tx, "", Clearance.ENTRY, Outcome.INTERRUPTED, "server_restart", UUID.randomUUID(), "x", null, "", "", "x:fr", "x:cp", "", null, "x:de", "x:fr", 5L, false);
        assertFalse(loaded.ledger().add(interrupted, BorderLedger.Retention.UNLIMITED, 5L));
        // loading again changes nothing
        assertEquals(loaded.ledger().all(), DataNbt.read(DataNbt.write(loaded.passports(), loaded.crossings(), defs(), new TerritoryState(), loaded.ledger(), new BmsState())).ledger().all());
    }
}
