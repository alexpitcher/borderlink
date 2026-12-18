package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import io.github.alexpitcher.borderlink.core.timetable.ServiceRow;
import io.github.alexpitcher.borderlink.core.timetable.TimetableFilter;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class TimetableApiTest {

    private static final long MIN = 60_000, NOW = 1_800_000_000_000L;
    private final BorderLinkData data = new BorderLinkData();

    private static ServiceRow row(long platform, long sched, String country, String station, String route, String dest, boolean live, long dev) {
        return new ServiceRow(new ServiceKey(platform, 7, sched), sched + dev, sched + dev + 30_000, dev, live, false, dest, route, "", 0x2288ff, "P" + platform, station, country);
    }

    private static TerritoryService.Actor admin(String... countries) { return new TerritoryService.Actor(UUID.randomUUID(), "Ada", false, Set.of(countries)); }
    private static TerritoryService.Actor operator() { return new TerritoryService.Actor(UUID.randomUUID(), "Op", true, Set.of()); }

    private static CompoundTag args(ServiceRow r, String reason) {
        CompoundTag t = new CompoundTag();
        t.putLong("pl", r.key().platformId()); t.putLong("rt", r.key().routeId()); t.putLong("sched", r.scheduledMs()); t.putString("reason", reason);
        return t;
    }

    private TimetableApi.Ctx ctx(TerritoryService.Actor a, long now, ServiceRow... rows) { return new TimetableApi.Ctx(data, a, now, List.of(rows), true); }

    /** A read that covers exactly these platforms (what the source named), whether or not they have services listed. */
    private TimetableApi.Ctx ctxIn(TerritoryService.Actor a, long now, Set<Long> platforms, ServiceRow... rows) { return new TimetableApi.Ctx(data, a, now, List.of(rows), true, platforms); }

    @Test void countryAdminCancelsAtAPlatformInTheirCountryAndItIsAuditedAndReasoned() {
        ServiceRow r = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        var ack = TimetableApi.cancel(ctx(admin("fr"), NOW, r), args(r, "signal failure"));
        assertTrue(ack.getBoolean("ok"), ack.toString());
        assertTrue(data.cancellations().isDisplayedCancelled(r.key(), NOW));
        assertEquals("signal failure", data.cancellations().get(r.key()).reason());
        var audit = TimetableApi.view(ctx(admin("fr"), NOW, r), TimetableFilter.ANY).getList("audit", 10);
        assertEquals(1, audit.size());
        assertTrue(audit.getCompound(0).getString("what").contains("cancelled the passenger information"));
    }

    @Test void adminOfAnotherCountryCannotCancelAndNothingChanges() {
        ServiceRow r = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        var ack = TimetableApi.cancel(ctx(admin("de"), NOW, r), args(r, ""));
        assertFalse(ack.getBoolean("ok"));
        assertEquals("borderlink.timetable.err.unauthorized", ack.getString("key"));
        assertEquals(0, data.cancellations().size());
    }

    @Test void operatorsManageEverythingEvenOutsideAnyCountry() {
        ServiceRow r = row(2, NOW + 20 * MIN, "", "Nowhere", "X", "Y", false, 0);
        assertTrue(TimetableApi.cancel(ctx(operator(), NOW, r), args(r, "")).getBoolean("ok"));
        ServiceRow r2 = row(3, NOW + 30 * MIN, "", "Nowhere", "X", "Y", false, 0);
        assertFalse(TimetableApi.cancel(ctx(admin("fr"), NOW, r2), args(r2, "")).getBoolean("ok"), "a country admin cannot manage unowned platforms");
    }

    @Test void aServiceMtrDoesNotList_orAForgedKey_isRefused() {
        ServiceRow real = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        ServiceRow forged = row(1, NOW + 25 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        var ack = TimetableApi.cancel(ctx(operator(), NOW, real), args(forged, ""));
        assertEquals("borderlink.timetable.err.not_listed", ack.getString("key"));
        assertEquals(0, data.cancellations().size());
    }

    @Test void cancelThenReinstateRoundTripAndTheOtherCountryCannotReinstate() {
        ServiceRow r = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, r), args(r, ""));
        assertFalse(TimetableApi.reinstate(ctx(admin("de"), NOW, r), args(r, "")).getBoolean("ok"));
        assertTrue(data.cancellations().isDisplayedCancelled(r.key(), NOW));
        assertTrue(TimetableApi.reinstate(ctx(admin("fr"), NOW, r), args(r, "")).getBoolean("ok"));
        assertFalse(data.cancellations().isDisplayedCancelled(r.key(), NOW));
        assertFalse(TimetableApi.reinstate(ctx(admin("fr"), NOW, r), args(r, "")).getBoolean("ok"), "nothing left to reinstate");
    }

    @Test void aCancelledServiceStaysInTheListAfterMtrDropsItsRow() {
        ServiceRow r = row(1, NOW + 5 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, r), args(r, ""));
        long later = NOW + 10 * MIN;   // after the departure: MTR no longer lists it
        var services = TimetableApi.view(ctxIn(admin("fr"), later, Set.of(1L)), TimetableFilter.ANY).getList("services", 10);
        assertEquals(1, services.size());
        assertEquals("CANCELLED", services.getCompound(0).getString("status"));
    }

    @Test void aServiceWhoseScheduledTimeMovedAFewSecondsIsStillTheCancelledOneAndLeavesNoGhost() {
        ServiceRow before = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, before), args(before, "strike"));
        ServiceRow live = row(1, NOW + 20 * MIN + 5_000, "fr", "Paris", "RER B", "Lille", true, 0);   // MTR went live: the same service, 5 s later
        ServiceRow next = row(1, NOW + 24 * MIN, "fr", "Paris", "RER B", "Nice", false, 0);
        var s = TimetableApi.view(ctx(admin("fr"), NOW + 60_000, live, next), TimetableFilter.ANY).getList("services", 10);
        assertEquals(2, s.size(), "no extra ghost row");
        assertEquals("CANCELLED", s.getCompound(0).getString("status"));
        assertNotEquals("CANCELLED", s.getCompound(1).getString("status"), "the next service is untouched");
        assertTrue(TimetableApi.reinstate(ctx(admin("fr"), NOW + 60_000, live, next), args(live, "")).getBoolean("ok"), "and it can be reinstated from the moved row");
    }

    @Test void aGhostRowKeepsWhatTheBoardNeedsToNameIt() {
        ServiceRow r = row(1, NOW + 5 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, r), args(r, ""));
        var g = TimetableApi.view(ctxIn(admin("fr"), NOW + 10 * MIN, Set.of(1L)), TimetableFilter.ANY).getList("services", 10).getCompound(0);
        assertEquals("RER B", g.getString("route"));
        assertEquals("P1", g.getString("plat"));
        assertEquals(0x2288ff, g.getInt("col"));
    }

    @Test void viewShowsScheduledAndExpectedSeparatelyAndStatusFollowsMtrData() {
        ServiceRow late = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", true, 4 * MIN);
        ServiceRow sched = row(1, NOW + 40 * MIN, "fr", "Paris", "RER B", "Nice", false, 0);
        var s = TimetableApi.view(ctx(admin("fr"), NOW, sched, late), TimetableFilter.ANY).getList("services", 10);
        assertEquals(NOW + 20 * MIN, s.getCompound(0).getLong("sched"));
        assertEquals(NOW + 24 * MIN, s.getCompound(0).getLong("exp"));
        assertEquals("DELAYED", s.getCompound(0).getString("status"));
        assertEquals("SCHEDULED", s.getCompound(1).getString("status"));
        assertTrue(s.getCompound(0).getBoolean("manage"));
    }

    @Test void filtersBySearchStationRouteAndPlatform() {
        ServiceRow a = row(1, NOW + 20 * MIN, "fr", "Paris Nord", "RER B", "Lille", false, 0);
        ServiceRow b = row(2, NOW + 25 * MIN, "fr", "Lyon", "TGV", "Nice", false, 0);
        var c = ctx(admin("fr"), NOW, a, b);
        assertEquals(1, TimetableApi.view(c, new TimetableFilter("", "paris", "", "")).getList("services", 10).size());
        assertEquals(1, TimetableApi.view(c, new TimetableFilter("", "", "tgv", "")).getList("services", 10).size());
        assertEquals(1, TimetableApi.view(c, new TimetableFilter("", "", "", "p2")).getList("services", 10).size());
        assertEquals(1, TimetableApi.view(c, new TimetableFilter("nice", "", "", "")).getList("services", 10).size());
        assertEquals(2, TimetableApi.view(c, TimetableFilter.ANY).getList("services", 10).size());
    }

    @Test void auditOnlyShowsTimetableChangesVisibleToTheViewer() {
        ServiceRow r = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, r), args(r, ""));
        assertEquals(0, TimetableApi.view(ctx(admin("de"), NOW, r), TimetableFilter.ANY).getList("audit", 10).size());
        assertEquals(1, TimetableApi.view(ctx(operator(), NOW, r), TimetableFilter.ANY).getList("audit", 10).size());
    }

    @Test void viewIsBoundedAndSaysSo() {
        ServiceRow[] rows = new ServiceRow[TimetableApi.MAX_ROWS + 20];
        for (int i = 0; i < rows.length; i++) rows[i] = row(1, NOW + (i + 1) * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        var body = TimetableApi.view(ctx(operator(), NOW, rows), TimetableFilter.ANY);
        assertEquals(TimetableApi.MAX_ROWS, body.getList("services", 10).size());
        assertTrue(body.getBoolean("truncated"));
    }

    @Test void aCancellationOnAPlatformOutsideThisReadIsNotShownAsAGhost() {   // e.g. another dimension's platform: the read covers only platform 1
        ServiceRow here = row(1, NOW + 5 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        ServiceRow elsewhere = row(99, NOW + 6 * MIN, "fr", "Nether hub", "N1", "Portal", false, 0);
        TimetableApi.cancel(ctxIn(operator(), NOW, Set.of(1L), here), args(here, ""));
        TimetableApi.cancel(ctxIn(operator(), NOW, Set.of(99L), elsewhere), args(elsewhere, ""));   // cancelled while looking at the other dimension
        long later = NOW + 10 * MIN;   // both rows have departed: only ghosts remain
        var overworld = TimetableApi.view(ctxIn(operator(), later, Set.of(1L)), TimetableFilter.ANY).getList("services", 10);
        assertEquals(1, overworld.size());
        assertEquals(1L, overworld.getCompound(0).getLong("pl"));
        var nether = TimetableApi.view(ctxIn(operator(), later, Set.of(99L)), TimetableFilter.ANY).getList("services", 10);
        assertEquals(1, nether.size());
        assertEquals(99L, nether.getCompound(0).getLong("pl"));
    }

    @Test void aDepartedCancelledServiceOfAnotherDimensionCannotBeReinstatedFromThisOne() {
        ServiceRow elsewhere = row(99, NOW + 6 * MIN, "fr", "Nether hub", "N1", "Portal", false, 0);
        TimetableApi.cancel(ctxIn(operator(), NOW, Set.of(99L), elsewhere), args(elsewhere, ""));
        long later = NOW + 10 * MIN;
        var ack = TimetableApi.reinstate(ctxIn(operator(), later, Set.of(1L)), args(elsewhere, ""));
        assertFalse(ack.getBoolean("ok"));
        assertEquals("borderlink.timetable.err.not_cancelled", ack.getString("key"));
        assertTrue(data.cancellations().isDisplayedCancelled(elsewhere.key(), later), "left untouched");
        assertTrue(TimetableApi.reinstate(ctxIn(operator(), later, Set.of(99L)), args(elsewhere, "")).getBoolean("ok"), "from its own dimension it works");
    }

    @Test void twoServices12SecondsApartAreCancelledPersistedAndReinstatedIndependently() {
        ServiceRow a = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        ServiceRow b = row(1, NOW + 20 * MIN + 12_000, "fr", "Paris", "RER B", "Lille", false, 0);
        var fr = admin("fr");
        assertTrue(TimetableApi.cancel(ctx(fr, NOW, a, b), args(a, "")).getBoolean("ok"));
        assertFalse(statusCancelled(fr, b, a, b), "cancelling A leaves B alone");
        assertTrue(statusCancelled(fr, a, a, b));
        var again = TimetableApi.cancel(ctx(fr, NOW, a, b), args(a, ""));
        assertEquals("borderlink.timetable.err.already", again.getString("key"));
        assertTrue(TimetableApi.cancel(ctx(fr, NOW, a, b), args(b, "")).getBoolean("ok"), "B can be cancelled as its own service");
        assertEquals(2, data.cancellations().size());
        // save and load both
        var reloaded = new io.github.alexpitcher.borderlink.core.timetable.CancellationBook();
        io.github.alexpitcher.borderlink.persist.CancellationNbt.read(io.github.alexpitcher.borderlink.persist.CancellationNbt.write(data.cancellations()), reloaded);
        assertEquals(2, reloaded.size(), "both survive a save and load");
        // reinstate A only
        assertTrue(TimetableApi.reinstate(ctx(fr, NOW, a, b), args(a, "")).getBoolean("ok"));
        assertFalse(statusCancelled(fr, a, a, b));
        assertTrue(statusCancelled(fr, b, a, b), "B stays cancelled");
        assertEquals(1, data.cancellations().size());
    }

    @Test void aCancellationFollowsItsOwnServiceWhenBothDrift() {
        ServiceRow a = row(1, NOW + 20 * MIN, "fr", "Paris", "RER B", "Lille", false, 0);
        ServiceRow b = row(1, NOW + 20 * MIN + 12_000, "fr", "Paris", "RER B", "Lille", false, 0);
        TimetableApi.cancel(ctx(admin("fr"), NOW, a, b), args(b, ""));
        ServiceRow a2 = row(1, NOW + 20 * MIN + 3_000, "fr", "Paris", "RER B", "Lille", false, 0), b2 = row(1, NOW + 20 * MIN + 14_000, "fr", "Paris", "RER B", "Lille", false, 0);
        assertFalse(statusCancelled(admin("fr"), a2, a2, b2));
        assertTrue(statusCancelled(admin("fr"), b2, a2, b2));
    }

    private boolean statusCancelled(TerritoryService.Actor who, ServiceRow target, ServiceRow... rows) {
        var list = TimetableApi.view(ctx(who, NOW, rows), TimetableFilter.ANY).getList("services", 10);
        for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getLong("sched") == target.scheduledMs()) return list.getCompound(i).getBoolean("cancelled");
        fail("row not listed");
        return false;
    }
}
