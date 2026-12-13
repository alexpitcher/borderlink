package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.registry.Retention;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The single-entry guarantee at the write boundary: consumed exactly when, and only when, a completed entry is committed. */
class AuthorizationConsumptionTest {
    static final long T0 = 1_800_000_000_000L, DAY = 86_400_000L;

    final BorderLinkData data = new BorderLinkData();
    final UUID player = UUID.randomUUID(), passport = UUID.randomUUID();
    Authorization visa;
    BorderRecorder.Meta meta;

    AuthorizationConsumptionTest() {
        data.setDefinitions(BorderRecorderCommitTest.defs());
        visa = new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, "x:fr", player, "Alice", "x:de", T0, T0, T0 + 30 * DAY, 14, 1, 0, List.of(), 0, "", "", 1);
        data.immigration().authorizations().add(visa);
        meta = BorderRecorder.metaFor(data, UUID.randomUUID(), "x:cp", passport, "Alice").orElseThrow();
    }

    int used() { return data.immigration().authorizations().get(visa.id()).orElseThrow().used(); }

    boolean commit(UUID tx, Outcome o) {
        var e = BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), o, "", T0 + 5).withDecision(1, "authorization:tourist_visa", visa.id(), T0 + 14 * DAY);
        return BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 9L), Retention.UNLIMITED, e);
    }

    @Test void aCompletedEntryConsumesExactlyOnceEvenIfCommittedAgain() {
        UUID tx = UUID.randomUUID();
        assertEquals(0, used());
        assertTrue(commit(tx, Outcome.CLEARED));
        assertEquals(1, used());
        assertFalse(commit(tx, Outcome.CLEARED), "a replay of the same transaction");
        assertEquals(1, used());
        assertFalse(data.immigration().authorizations().get(visa.id()).orElseThrow().usableAt(T0 + 6), "single entry: now exhausted");
    }

    @Test void theSaveTakenRightAfterTheCommitHoldsBothTheEntryAndItsConsumption() {
        UUID tx = UUID.randomUUID();
        commit(tx, Outcome.CLEARED);
        var back = DataNbt.read(DataNbt.write(data.passports(), data.crossings(), data.definitions(), data.territory(), data.ledger(), data.bms(), data.immigration()));
        assertEquals(1, back.ledger().size());
        assertEquals(visa.id(), back.ledger().all().get(0).authorizationId());
        assertEquals(1, back.immigration().authorizations().get(visa.id()).orElseThrow().used());
    }

    @Test void aRefusalNeverConsumes() {
        // the gate records refusals/interruptions/abandonments through record(), not commitCleared; none of them carry a consumption
        var e = BorderRecorder.build(meta, UUID.randomUUID(), player, passport, meta.equipmentId(), Outcome.REFUSED, "authorization_expired", T0)
                .withDecision(1, "", visa.id(), 0);
        assertTrue(data.ledger().add(e, BorderRecorder.retention(), T0));
        assertEquals(0, used());
        // and even if one were passed to commitCleared by mistake, a non-CLEARED event cannot consume
        commit(UUID.randomUUID(), Outcome.INTERRUPTED);
        assertEquals(0, used());
    }

    @Test void aTransactionThatWasInterruptedBeforeIsNotConsumedByALaterReplay() {
        UUID tx = UUID.randomUUID();
        var interrupted = BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.INTERRUPTED, "server_restart", T0);
        data.ledger().add(interrupted, BorderRecorder.retention(), T0);
        assertFalse(commit(tx, Outcome.CLEARED), "one terminal event per transaction");
        assertEquals(0, used());
    }

    @Test void multiEntryCountsEachCompletedEntry() {
        var multi = new Authorization(UUID.randomUUID(), AuthKind.ETA, "x:fr", player, "Alice", "x:de", T0, T0, T0 + 30 * DAY, 14, 2, 0, List.of(), 0, "", "", 1);
        data.immigration().authorizations().add(multi);
        for (int i = 0; i < 2; i++) {
            UUID tx = UUID.randomUUID();
            BorderRecorder.commitCleared(data, null, Retention.UNLIMITED, BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", T0 + i)
                    .withDecision(1, "authorization:eta", multi.id(), 0));
        }
        var a = data.immigration().authorizations().get(multi.id()).orElseThrow();
        assertEquals(2, a.used());
        assertFalse(a.usableAt(T0 + 10));
    }

    @Test void anUnlimitedAuthorizationIsNotRecountedByReloadingMoreThanKeepTxEntries() {
        Authorization unlimited = new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, "x:fr", player, "Alice", "x:de", T0, T0, T0 + 30 * DAY, 14, 0, 0, List.of(), 0, "", "", 1);
        data.immigration().authorizations().add(unlimited);
        int n = Authorization.KEEP_TX + 40;
        for (int i = 0; i < n; i++) {
            UUID tx = UUID.randomUUID();
            var e = BorderRecorder.build(meta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", T0 + 5 + i).withDecision(1, "authorization:tourist_visa", unlimited.id(), T0 + 14 * DAY);
            assertTrue(BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 9L + i), Retention.UNLIMITED, e));
        }
        assertEquals(n, data.ledger().size(), "every entry is still in the ledger");
        var live = data.immigration().authorizations().get(unlimited.id()).orElseThrow();
        assertEquals(n, live.used());
        assertEquals(Authorization.KEEP_TX, live.consumedTx().size());

        // save, load, save, load again and again: nothing may change
        var reload = DataNbt.read(DataNbt.write(data.passports(), data.crossings(), data.definitions(), data.territory(), data.ledger(), data.bms(), data.immigration()));
        for (int round = 0; round < 3; round++) {
            var back = reload.immigration().authorizations().get(unlimited.id()).orElseThrow();
            assertEquals(n, back.used(), "reload " + round + " must not count the entries whose transaction ids were evicted again");
            assertEquals(live.consumedTx(), back.consumedTx(), "and must not rotate the consumption history");
            assertEquals(n, reload.ledger().size());
            reload = DataNbt.read(DataNbt.write(reload.passports(), reload.crossings(), reload.definitions(), reload.territory(), reload.ledger(), reload.bms(), reload.immigration()));
        }
    }

    @Test void onlyAnEntryClearanceConsumesAnAuthorization() {
        // a CLEARED DEPARTURE that happens to carry an authorization id (it should not) must not use it up
        var exitMeta = new BorderRecorder.Meta(meta.checkpointId(), meta.checkpointName(), meta.fromCountryId(), meta.toCountryId(), meta.authorityCountryId(),
                io.github.alexpitcher.borderlink.core.model.Clearance.DEPARTURE, meta.playerName(), meta.passportSerial(), meta.passportCountryId(), meta.passportId(), meta.equipmentId());
        UUID tx = UUID.randomUUID();
        var e = BorderRecorder.build(exitMeta, tx, player, passport, meta.equipmentId(), Outcome.CLEARED, "", T0 + 5).withDecision(1, "authorization:tourist_visa", visa.id(), T0 + 14 * DAY);
        BorderRecorder.commitCleared(data, new CrossingRecord(tx, passport, player, "x:cp", "x:de", "x:fr", 9L), Retention.UNLIMITED, e);
        assertEquals(0, used());
    }
}
