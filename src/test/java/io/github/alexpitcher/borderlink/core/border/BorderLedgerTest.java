package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BorderLedgerTest {

    static final long DAY = 86_400_000L;
    static final long NOW = 1_800_000_000_000L - Math.floorMod(1_800_000_000_000L, DAY) + 12 * 3_600_000L;   // noon UTC
    static final BorderLedger.Retention KEEP = BorderLedger.Retention.UNLIMITED;

    static BorderEvent ev(String player, Outcome o, String authority, long time) { return ev(player, o, authority, time, Clearance.ENTRY, "cp1"); }

    static BorderEvent ev(String player, Outcome o, String authority, long time, Clearance c, String cp) {
        UUID pid = UUID.nameUUIDFromBytes(player.getBytes());
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", c, o, o == Outcome.CLEARED ? "" : "document_expired", pid, player, UUID.randomUUID(),
                "SER-" + player, authority, authority, cp, "Checkpoint " + cp, null, "from", "to", time, false);
    }

    @Test void anEventIsAcceptedOnceAndATransactionYieldsOneEvent() {
        var l = new BorderLedger();
        var e = ev("alice", Outcome.CLEARED, "fr", NOW);
        assertTrue(l.add(e, KEEP, NOW));
        assertFalse(l.add(e, KEEP, NOW), "same event id");
        var sameTx = new BorderEvent(UUID.randomUUID(), e.txId(), "", e.clearance(), Outcome.REFUSED, "x", e.playerId(), "alice", null, "", "", "fr", "cp1", "", null, "", "", NOW, false);
        assertFalse(l.add(sameTx, KEEP, NOW), "same transaction, different event id");
        assertEquals(1, l.size());
    }

    @Test void countryScopeHidesOtherCountriesRecordsAndTheirCounts() {
        var l = new BorderLedger();
        l.add(ev("a", Outcome.CLEARED, "fr", NOW), KEEP, NOW);
        l.add(ev("b", Outcome.REFUSED, "de", NOW), KEEP, NOW);
        l.add(ev("c", Outcome.REFUSED, "de", NOW), KEEP, NOW);
        var fr = Scope.of(false, Set.of("fr"));
        assertEquals(1, l.query(fr, EventQuery.all(0, 50)).total());
        assertEquals(3, l.query(Scope.ALL, EventQuery.all(0, 50)).total());
        assertEquals(0, l.query(Scope.NONE, EventQuery.all(0, 50)).total());
        assertEquals(1, l.stats(fr, NOW, 7).total());
        assertEquals(1, l.visitors(fr, EventQuery.all(0, 50)).total());
        assertTrue(l.get(fr, l.all().get(1).id()).isEmpty(), "a foreign record cannot be fetched by id either");
    }

    @Test void filtersCombineAndTimeBoundsNeverMatchUndatedRecords() {
        var l = new BorderLedger();
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - 3 * DAY), KEEP, NOW);
        l.add(ev("alice", Outcome.REFUSED, "fr", NOW - DAY), KEEP, NOW);
        l.add(ev("bob", Outcome.REFUSED, "fr", NOW - DAY, Clearance.DEPARTURE, "cp2"), KEEP, NOW);
        var undated = new BorderEvent(UUID.randomUUID(), null, "", Clearance.ENTRY, Outcome.CLEARED, "", UUID.randomUUID(), "old", null, "", "", "fr", "cp1", "", null, "", "", BorderEvent.UNKNOWN_TIME, true);
        l.add(undated, KEEP, NOW);
        var all = EventQuery.all(0, 50);
        assertEquals(4, l.query(Scope.ALL, all).total());
        assertEquals(2, l.query(Scope.ALL, all.withOutcomes(Set.of(Outcome.REFUSED))).total());
        assertEquals(1, l.query(Scope.ALL, all.withOutcomes(Set.of(Outcome.REFUSED)).withPlayer("ALI")).total());
        assertEquals(1, l.query(Scope.ALL, all.withClearance(Clearance.DEPARTURE)).total());
        assertEquals(1, l.query(Scope.ALL, all.withCheckpoint("cp2")).total());
        assertEquals(1, l.query(Scope.ALL, all.withPassport("ser-bob")).total());
        assertEquals(2, l.query(Scope.ALL, all.withTime(NOW - 2 * DAY, NOW)).total(), "undated record is not guessed into the range");
    }

    @Test void pagingIsNewestFirstAndClamped() {
        var l = new BorderLedger();
        for (int i = 0; i < 120; i++) l.add(ev("p" + i, Outcome.CLEARED, "fr", NOW - (120 - i) * 1000L), KEEP, NOW);
        var p = l.query(Scope.ALL, EventQuery.all(0, 100000));
        assertEquals(EventQuery.MAX_LIMIT, p.rows().size());
        assertEquals(120, p.total());
        assertEquals("p119", p.rows().get(0).playerName());
        assertEquals("p70", l.query(Scope.ALL, EventQuery.all(0, 50)).rows().get(49).playerName());
        assertEquals("p19", l.query(Scope.ALL, EventQuery.all(100, 50)).rows().get(0).playerName());
        assertEquals(20, l.query(Scope.ALL, EventQuery.all(100, 50)).rows().size());
    }

    @Test void visitorStatusIsTheLastSuccessfulClearanceNotTheLastAttempt() {
        var l = new BorderLedger();
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - 2 * DAY), KEEP, NOW);
        l.add(ev("alice", Outcome.REFUSED, "fr", NOW - DAY), KEEP, NOW);       // a later refusal does not undo the recorded entry
        l.add(ev("bob", Outcome.INTERRUPTED, "fr", NOW - DAY), KEEP, NOW);     // never successfully cleared: not a visitor
        var v = l.visitors(Scope.ALL, EventQuery.all(0, 50));
        assertEquals(1, v.total());
        assertEquals("alice", v.rows().get(0).playerName());
        assertEquals(Outcome.CLEARED, v.rows().get(0).outcome());
        assertEquals(Clearance.ENTRY, v.rows().get(0).clearance());
    }

    @Test void aDepartureReplacesTheEarlierEntryPerAuthority() {
        var l = new BorderLedger();
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - 3 * DAY, Clearance.ENTRY, "in"), KEEP, NOW);
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - DAY, Clearance.DEPARTURE, "out"), KEEP, NOW);
        var v = l.visitors(Scope.ALL, EventQuery.all(0, 50));
        assertEquals(1, v.total());
        assertEquals(Clearance.DEPARTURE, v.rows().get(0).clearance());
    }

    @Test void eachJurisdictionKeepsItsOwnVisitorStatusAndScopeLimitsWhatIsSeen() {
        var l = new BorderLedger();
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - 3 * DAY, Clearance.ENTRY, "in"), KEEP, NOW);
        l.add(ev("alice", Outcome.CLEARED, "de", NOW - DAY, Clearance.ENTRY, "de-in"), KEEP, NOW);
        assertEquals(2, l.visitors(Scope.ALL, EventQuery.all(0, 50)).total(), "one status per (authority, person)");
        var fr = l.visitors(Scope.of(false, java.util.Set.of("fr")), EventQuery.all(0, 50));
        assertEquals(1, fr.total());
        assertEquals("fr", fr.rows().get(0).authorityCountryId());
        var both = l.visitors(Scope.of(false, java.util.Set.of("fr", "de")), EventQuery.all(0, 50));
        assertEquals(2, both.total(), "an administrator of two countries sees both, not a collapsed one");
    }

    @Test void filtersApplyAfterTheStatusIsDerivedSoAnOlderEventNeverLooksCurrent() {
        var l = new BorderLedger();
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - 20 * DAY, Clearance.ENTRY, "in"), KEEP, NOW);
        l.add(ev("alice", Outcome.CLEARED, "fr", NOW - DAY, Clearance.DEPARTURE, "out"), KEEP, NOW);
        // a window that only contains the old entry must not resurrect it as alice's current status
        var old = l.visitors(Scope.ALL, EventQuery.all(0, 50).withTime(NOW - 30 * DAY, NOW - 10 * DAY));
        assertEquals(0, old.total());
        var recent = l.visitors(Scope.ALL, EventQuery.all(0, 50).withTime(NOW - 2 * DAY, NOW));
        assertEquals(1, recent.total());
        assertEquals(Clearance.DEPARTURE, recent.rows().get(0).clearance());
    }

    @Test void eventsWithUnknownProvenanceAreGlobalOnlyAndNeverCountedAsEntryOrDeparture() {
        var l = new BorderLedger();
        UUID pid = UUID.randomUUID();
        l.add(new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.ENTRY, Outcome.CLEARED, "", pid, "old", null, "", "", "", "cp", "", null, "a", "b", BorderEvent.UNKNOWN_TIME, true), KEEP, NOW);
        assertFalse(l.query(Scope.of(false, java.util.Set.of("fr")), EventQuery.all(0, 50)).rows().iterator().hasNext(), "no country administrator sees it");
        assertEquals(1, l.query(Scope.ALL, EventQuery.all(0, 50)).total());
        assertEquals(0, l.query(Scope.ALL, EventQuery.all(0, 50).withClearance(Clearance.ENTRY)).total(), "no direction is claimed");
        assertEquals(0, l.visitors(Scope.ALL, EventQuery.all(0, 50)).total());
        assertEquals(0, l.stats(Scope.ALL, NOW, 14).periods().get(2).entries());
        assertFalse(io.github.alexpitcher.borderlink.core.border.Csv.row(l.all().get(0)).contains(",ENTRY,"), "the export does not invent a direction");
    }

    @Test void statisticsCountRollingPeriodsAndDaysAndKeepUndatedApart() {
        var l = new BorderLedger();
        l.add(ev("a", Outcome.CLEARED, "fr", NOW - 3_600_000L), KEEP, NOW);                       // 1h ago
        l.add(ev("a", Outcome.REFUSED, "fr", NOW - 3 * DAY), KEEP, NOW);
        l.add(ev("b", Outcome.INTERRUPTED, "fr", NOW - 10 * DAY), KEEP, NOW);
        l.add(ev("c", Outcome.ABANDONED, "fr", NOW - 40 * DAY), KEEP, NOW);
        l.add(ev("d", Outcome.CLEARED, "fr", NOW - 2 * 3_600_000L, Clearance.DEPARTURE, "cp2"), KEEP, NOW);
        l.add(new BorderEvent(UUID.randomUUID(), null, "", Clearance.ENTRY, Outcome.CLEARED, "", UUID.randomUUID(), "", null, "", "", "fr", "x", "", null, "", "", BorderEvent.UNKNOWN_TIME, true), KEEP, NOW);
        var s = l.stats(Scope.ALL, NOW, 14);
        assertEquals(1, s.undated());
        assertEquals(6, s.total());
        var day = s.periods().get(0);
        assertEquals(2, day.cleared());
        assertEquals(1, day.entries());
        assertEquals(1, day.departures());
        assertEquals(2, day.travellers());
        var week = s.periods().get(1);
        assertEquals(1, week.refused());
        assertEquals(3, week.attempts(), "1h, 2h and 3 days ago");
        var month = s.periods().get(2);
        assertEquals(1, month.interrupted());
        assertEquals(0, month.abandoned(), "40 days ago is outside the 30 day window");
        assertEquals(14, s.daily().size());
        assertEquals(2, s.daily().get(13).cleared(), "today is the last bucket");
        assertEquals(1, s.daily().get(10).refused());
    }

    @Test void retentionByCountAndAgeButUndatedRecordsDoNotAgeOut() {
        var l = new BorderLedger();
        var undated = new BorderEvent(UUID.randomUUID(), null, "", Clearance.ENTRY, Outcome.CLEARED, "", UUID.randomUUID(), "", null, "", "", "fr", "x", "", null, "", "", BorderEvent.UNKNOWN_TIME, true);
        l.add(undated, KEEP, NOW);
        l.add(ev("old", Outcome.CLEARED, "fr", NOW - 100 * DAY), KEEP, NOW);
        l.add(ev("new", Outcome.CLEARED, "fr", NOW), new BorderLedger.Retention(0, 30 * DAY), NOW);
        assertEquals(List.of("", "new"), l.all().stream().map(BorderEvent::playerName).toList());
        var small = new BorderLedger.Retention(2, 0);
        l.add(ev("n2", Outcome.CLEARED, "fr", NOW), small, NOW);
        assertEquals(2, l.size());
        assertEquals("n2", l.all().get(1).playerName());
    }

    @Test void csvQuotesAndNeutralisesFormulas() {
        var e = new BorderEvent(UUID.randomUUID(), null, "", Clearance.ENTRY, Outcome.REFUSED, "=cmd|' /C calc'!A0", UUID.randomUUID(), "a,\"b\"", null, "", "", "fr", "cp", "Gare", null, "", "", NOW, false);
        String row = Csv.row(e);
        assertTrue(row.contains("\"'=cmd|' /C calc'!A0\"") || row.contains("'=cmd|' /C calc'!A0"), row);
        assertTrue(row.contains("\"a,\"\"b\"\"\""), row);
        assertEquals(23, Csv.HEADER.split(",").length);
        var decided = e.withDecision(4, "visa_free:group:union", UUID.fromString("00000000-0000-0000-0000-000000000009"), 1_800_000_000_000L);
        String drow = Csv.row(decided);
        assertTrue(drow.endsWith(",false,4,visa_free:group:union,00000000-0000-0000-0000-000000000009,2027-01-15T08:00:00Z"), drow);
        assertTrue(row.endsWith(",false,,,,"), "an event without a decision leaves the new cells empty: " + row);
        assertTrue(Csv.document(List.of(e)).startsWith(Csv.HEADER + "\r\n"));
    }

    @Test void removingAPlayerForgetsTheirEventsAndTransactions() {
        var l = new BorderLedger();
        var e = ev("alice", Outcome.CLEARED, "fr", NOW);
        l.add(e, KEEP, NOW);
        assertEquals(1, l.removePlayer(e.playerId()));
        assertFalse(l.hasTransaction(e.txId()));
        assertTrue(l.add(e, KEEP, NOW));
    }
}
