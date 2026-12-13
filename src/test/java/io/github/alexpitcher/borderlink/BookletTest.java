package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.core.booklet.Booklet;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.AuthorizationRegistry;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BookletTest {

    private static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static final long NOW_MS = 1_800_000_000_000L;

    private final Country fr = new Country("fr", "France", "French", "FR", 3650, true, io.github.alexpitcher.borderlink.core.model.EntryPolicy.open(), 0x2244AA, List.of("fr", "en"), Flag.solid(0x2244AA));
    private final Definitions defs = new Definitions(Map.of("fr", fr), Map.of());

    private static PassportRecord passport(UUID id, UUID holder, PassportStatus st) {
        return new PassportRecord(id, "FR-000001", holder, "Holder", "fr", 0, 24000L * 3650, st, 0, "");
    }

    private static BorderEvent event(UUID passport, UUID player, Clearance c, Outcome o, long at) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", c, o, o == Outcome.CLEARED ? "" : "document_expired", player, "Holder", passport, "FR-000001", "fr",
                "fr", "cp", "Gare", null, "a", "b", at, false);
    }

    private Booklet.Result open(UUID viewer, UUID id, PassportRegistry reg, BorderLedger ledger, AuthorizationRegistry auths, long tick) {
        return Booklet.build(viewer, id, reg, auths, ledger, defs, tick, NOW_MS);
    }

    @Test
    void onlyTheHolderMayOpenItAndAnUnknownPassportShowsNothing() {
        UUID pid = UUID.randomUUID();
        PassportRegistry reg = PassportRegistry.of(List.of(passport(pid, ME, PassportStatus.ACTIVE)));
        assertTrue(open(ME, pid, reg, new BorderLedger(), new AuthorizationRegistry(), 100).ok());
        var stolen = open(OTHER, pid, reg, new BorderLedger(), new AuthorizationRegistry(), 100);
        assertFalse(stolen.ok()); assertEquals(Booklet.Refusal.NOT_HOLDER, stolen.refusal()); assertNull(stolen.snapshot());
        assertEquals(Booklet.Refusal.NOT_FOUND, open(ME, UUID.randomUUID(), reg, new BorderLedger(), new AuthorizationRegistry(), 100).refusal());
        assertEquals(Booklet.Refusal.NOT_FOUND, open(ME, null, reg, new BorderLedger(), new AuthorizationRegistry(), 100).refusal(), "a stack without an id");
    }

    @Test
    void statusIsDerivedFromTheRegistryNotTheItem() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        PassportRegistry reg = PassportRegistry.of(List.of(passport(a, ME, PassportStatus.ACTIVE), passport(b, ME, PassportStatus.REVOKED), passport(c, ME, PassportStatus.REPLACED)));
        var l = new BorderLedger(); var au = new AuthorizationRegistry();
        assertEquals(Booklet.DocStatus.ACTIVE, open(ME, a, reg, l, au, 1000).snapshot().identity().status());
        assertEquals(Booklet.DocStatus.EXPIRED, open(ME, a, reg, l, au, 24000L * 3650 + 1).snapshot().identity().status());
        assertEquals(Booklet.DocStatus.REVOKED, open(ME, b, reg, l, au, 1000).snapshot().identity().status());
        assertEquals(Booklet.DocStatus.REPLACED, open(ME, c, reg, l, au, 1000).snapshot().identity().status());
    }

    @Test
    void stampsAreCompletedRealEventsOfThisPassportOnly() {
        UUID pid = UUID.randomUUID(), oldPid = UUID.randomUUID();
        PassportRegistry reg = PassportRegistry.of(List.of(passport(pid, ME, PassportStatus.ACTIVE)));
        BorderLedger ledger = new BorderLedger();
        BorderLedger.Retention keep = BorderLedger.Retention.UNLIMITED;
        ledger.add(event(pid, ME, Clearance.ENTRY, Outcome.CLEARED, NOW_MS - 3000), keep, NOW_MS);
        ledger.add(event(pid, ME, Clearance.DEPARTURE, Outcome.CLEARED, NOW_MS - 2000), keep, NOW_MS);
        ledger.add(event(pid, ME, Clearance.ENTRY, Outcome.REFUSED, NOW_MS - 1000), keep, NOW_MS);
        ledger.add(event(pid, ME, Clearance.ENTRY, Outcome.INTERRUPTED, NOW_MS - 900), keep, NOW_MS);
        ledger.add(event(pid, ME, Clearance.ENTRY, Outcome.ABANDONED, NOW_MS - 800), keep, NOW_MS);
        ledger.add(event(oldPid, ME, Clearance.ENTRY, Outcome.CLEARED, NOW_MS - 5000), keep, NOW_MS);   // a replaced passport's stamp
        ledger.add(event(pid, OTHER, Clearance.ENTRY, Outcome.CLEARED, NOW_MS - 100), keep, NOW_MS);     // someone else using a copy
        var s = open(ME, pid, reg, ledger, new AuthorizationRegistry(), 10).snapshot();
        assertEquals(2, s.stamps().size(), "no stamp for refusal, interruption, abandonment, another holder or another passport");
        assertFalse(s.stamps().get(0).entry(), "newest first: the departure"); assertTrue(s.stamps().get(1).entry());
        assertEquals(1, s.stats().entries()); assertEquals(1, s.stats().departures()); assertEquals(1, s.stats().countries());
    }

    @Test
    void unknownDatesStayUnknownAndSortLast() {
        UUID pid = UUID.randomUUID();
        PassportRegistry reg = PassportRegistry.of(List.of(passport(pid, ME, PassportStatus.ACTIVE)));
        BorderLedger ledger = new BorderLedger();
        ledger.add(event(pid, ME, Clearance.ENTRY, Outcome.CLEARED, BorderEvent.UNKNOWN_TIME), BorderLedger.Retention.UNLIMITED, NOW_MS);
        ledger.add(event(pid, ME, Clearance.DEPARTURE, Outcome.CLEARED, NOW_MS - 5), BorderLedger.Retention.UNLIMITED, NOW_MS);
        var st = open(ME, pid, reg, ledger, new AuthorizationRegistry(), 10).snapshot().stamps();
        assertEquals(BorderEvent.UNKNOWN_TIME, st.get(1).epochMillis());
        assertEquals(NOW_MS - 5, st.get(0).epochMillis());
    }

    @Test
    void visasListTheHoldersOwnAuthorizationsWithRemainingEntries() {
        UUID pid = UUID.randomUUID();
        PassportRegistry reg = PassportRegistry.of(List.of(passport(pid, ME, PassportStatus.ACTIVE)));
        AuthorizationRegistry au = new AuthorizationRegistry();
        au.add(new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, "fr", ME, "Holder", "fr", NOW_MS - 10, NOW_MS - 10, NOW_MS + 86_400_000L, 30, 3, 1, List.of(), 0, "", "", 1));
        au.add(new Authorization(UUID.randomUUID(), AuthKind.ETA, "fr", OTHER, "Else", "fr", NOW_MS - 10, NOW_MS - 10, NOW_MS + 86_400_000L, 30, 0, 0, List.of(), 0, "", "", 1));
        var v = open(ME, pid, reg, new BorderLedger(), au, 10).snapshot().visas();
        assertEquals(1, v.size(), "another holder's authorization is never listed");
        assertEquals("tourist_visa", v.get(0).kind()); assertEquals("active", v.get(0).status()); assertEquals(2, v.get(0).remaining());
    }
}
