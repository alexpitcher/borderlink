package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.border.*;
import io.github.alexpitcher.borderlink.core.immigration.*;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DataNbtImmigrationTest {
    static final long T0 = 1_800_000_000_000L, DAY = AccessResolver.DAY_MS;

    static Definitions defs() { return DataNbtBorderEventsTest.defs(); }

    static CompoundTag write(ImmigrationRegistry imm, BorderLedger ledger) {
        return DataNbt.write(new PassportRegistry(), new CrossingLog(), defs(), new TerritoryState(), ledger, new BmsState(), imm);
    }

    static ImmigrationRegistry populated(UUID holder, UUID[] authId) {
        var imm = new ImmigrationRegistry();
        Country fr = defs().country("x:fr").orElseThrow(), de = defs().country("x:de").orElseThrow();
        ImmigrationPolicy p = ImmigrationPolicy.preset(Preset.REGIONAL_UNION, "x:fr")
                .withRows(List.of(new Row(Subject.country("x:de"), new Rule(Access.ETA_REQUIRED, 30, 0))));
        imm.save(fr, p, T0, "Alice");
        imm.save(fr, p.withFallback(Rule.of(Access.VISA_REQUIRED)), T0 + 1, "Alice");
        Terms terms = new Terms("Pact", Set.of("x:fr", "x:de"), Terms.reciprocal(ProvisionType.VISA_FREE, Set.of("x:fr", "x:de"), 60, 0, Set.of()), T0, T0 + 100 * DAY);
        imm.agreements().propose(UUID.randomUUID(), terms, "x:fr", "Alice", T0);
        var a = new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, "x:fr", holder, "Bob", "x:de", T0, T0, T0 + 30 * DAY, 14, 1, 0, List.of(), 0, "", "", 2);
        imm.authorizations().add(a);
        authId[0] = a.id();
        imm.restrictions().add(new Restriction(UUID.randomUUID(), "x:fr", holder, "Bob", "reason", T0, 0, "Alice", 0, ""));
        return imm;
    }

    @Test void everythingSurvivesARoundTrip() {
        UUID holder = UUID.randomUUID();
        UUID[] id = new UUID[1];
        var imm = populated(holder, id);
        var back = DataNbt.read(write(imm, new BorderLedger()));
        assertTrue(back.problems().isEmpty(), back.problems().toString());
        var r = back.immigration();
        assertEquals(2, r.revision("x:fr"));
        assertEquals(imm.history("x:fr"), r.history("x:fr"));
        assertEquals(imm.agreements().all(), r.agreements().all());
        assertEquals(imm.authorizations().all(), r.authorizations().all());
        assertEquals(imm.restrictions().all(), r.restrictions().all());
    }

    @Test void eventDecisionDetailsRoundTrip() {
        UUID auth = UUID.randomUUID();
        var e = new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "j", Clearance.ENTRY, Outcome.CLEARED, "", UUID.randomUUID(), "A", UUID.randomUUID(),
                "S", "x:de", "x:fr", "x:cp", "Gare", null, "x:de", "x:fr", T0, false, 7, "authorization:eta", auth, T0 + 5 * DAY);
        var ledger = new BorderLedger();
        ledger.add(e, BorderLedger.Retention.UNLIMITED, 0);
        var back = DataNbt.read(write(new ImmigrationRegistry(), ledger));
        assertEquals(List.of(e), back.ledger().all());
        assertEquals(7, back.ledger().all().get(0).policyRevision());
    }

    @Test void schemaThreeSavesLoadWithEmptyImmigration() {
        CompoundTag t = write(new ImmigrationRegistry(), new BorderLedger());
        t.putInt("schema", 3);
        t.remove("immigration");
        var l = DataNbt.read(t);
        assertTrue(l.problems().isEmpty());
        assertEquals(0, l.immigration().authorizations().size());
        assertEquals(0, l.immigration().revision("x:fr"));
    }

    @Test void aDamagedRecordIsSkippedNotFatal() {
        UUID[] id = new UUID[1];
        var t = write(populated(UUID.randomUUID(), id), new BorderLedger());
        ListTag au = t.getCompound("immigration").getList("authorizations", Tag.TAG_COMPOUND);
        au.getCompound(0).putString("kind", "NOT_A_KIND");
        var l = DataNbt.read(t);
        assertEquals(1, l.problems().size());
        assertEquals(0, l.immigration().authorizations().size());
        assertEquals(1, l.immigration().agreements().size(), "the rest still loads");
    }

    @Test void anEntryAndItsConsumptionSavedTogetherReloadUnchangedAndLoadingNeverConsumes() {
        UUID holder = UUID.randomUUID(), tx = UUID.randomUUID();
        UUID[] id = new UUID[1];
        var imm = populated(holder, id);
        var ledger = new BorderLedger();
        ledger.add(new BorderEvent(tx, tx, "j", Clearance.ENTRY, Outcome.CLEARED, "", holder, "Bob", UUID.randomUUID(), "S", "x:de", "x:fr", "x:cp", "Gare",
                null, "x:de", "x:fr", T0, false, 2, "authorization:tourist_visa", id[0], T0 + 14 * DAY), BorderLedger.Retention.UNLIMITED, 0);
        imm.authorizations().consume(id[0], tx);          // what BorderRecorder.commitCleared does in the same step as the ledger add
        int used = imm.authorizations().get(id[0]).orElseThrow().used();
        var l = DataNbt.read(write(imm, ledger));
        for (int i = 0; i < 3; i++) {
            assertEquals(used, l.immigration().authorizations().get(id[0]).orElseThrow().used(), "reload " + i);
            l = DataNbt.read(write(l.immigration(), l.ledger()));
        }
        // loading does not reconcile: a ledger entry whose authorization was saved unconsumed stays as saved (the two are written
        // together and cannot differ; replaying evicted transaction ids is what double-counted unlimited authorizations)
        var inconsistent = DataNbt.read(write(populated(holder, new UUID[1]), ledger));
        assertEquals(0, inconsistent.immigration().authorizations().all().stream().mapToInt(x -> x.used()).max().orElse(0));
    }
}
