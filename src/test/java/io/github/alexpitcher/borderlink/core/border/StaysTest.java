package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.border.Stays.Basis;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StaysTest {

    private static final UUID ALICE = UUID.nameUUIDFromBytes("alice".getBytes());
    private static final UUID BOB = UUID.nameUUIDFromBytes("bob".getBytes());

    private static BorderEvent entry(UUID who, String into, String journey, long t) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), journey, Clearance.ENTRY, Outcome.CLEARED, "", who, "p", UUID.randomUUID(), "S",
                "x", into, "cp-in-" + into, "Entry " + into, null, "elsewhere", into, t, false);
    }

    private static BorderEvent exit(UUID who, String from, String journey, long t) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), journey, Clearance.DEPARTURE, Outcome.CLEARED, "", who, "p", UUID.randomUUID(), "S",
                "x", from, "cp-out-" + from, "Exit " + from, null, from, "elsewhere", t, false);
    }

    @Test
    void anEntryAndTheNextExitFromTheSameCountryFormALabelledStay() {
        var in = entry(ALICE, "fr", "", 1);
        var out = exit(ALICE, "fr", "", 2);
        var r = Stays.pair(List.of(in, out));
        assertEquals(1, r.size());
        assertSame(in, r.get(0).entry());
        assertSame(out, r.get(0).exit());
        assertEquals(Basis.STAY, r.get(0).basis());
    }

    @Test
    void aJourneyIdPairsEvenWhenOtherStaysSitBetweenAndTakesPrecedence() {
        var in = entry(ALICE, "fr", "j1", 1);
        var otherIn = entry(ALICE, "de", "", 2);
        var out = exit(ALICE, "fr", "j1", 3);
        var otherOut = exit(ALICE, "de", "", 4);
        var r = Stays.pair(List.of(in, otherIn, out, otherOut));
        assertEquals(2, r.size());
        var journey = r.stream().filter(s -> s.basis() == Basis.JOURNEY).findFirst().orElseThrow();
        assertSame(in, journey.entry());
        assertSame(out, journey.exit());
        var stay = r.stream().filter(s -> s.basis() == Basis.STAY).findFirst().orElseThrow();
        assertSame(otherIn, stay.entry());
        assertSame(otherOut, stay.exit());
    }

    @Test
    void anEntryWithNoExitAndAnExitWithNoEntryAreShownAloneNeverInvented() {
        var r = Stays.pair(List.of(entry(ALICE, "fr", "", 1), exit(ALICE, "uk", "", 2)));
        assertEquals(2, r.size());
        assertTrue(r.stream().allMatch(s -> s.basis() == Basis.NONE));
        assertTrue(r.stream().anyMatch(s -> s.entry() != null && s.exit() == null));
        assertTrue(r.stream().anyMatch(s -> s.entry() == null && s.exit() != null));
    }

    @Test
    void enteringAgainMeansTheEarlierStayHasNoRecordedExit() {
        var first = entry(ALICE, "fr", "", 1);
        var second = entry(ALICE, "fr", "", 2);
        var out = exit(ALICE, "fr", "", 3);
        var r = Stays.pair(List.of(first, second, out));
        assertEquals(2, r.size());
        assertSame(second, r.get(0).entry(), "newest first");
        assertSame(out, r.get(0).exit());
        assertSame(first, r.get(1).entry());
        assertNull(r.get(1).exit());
    }

    @Test
    void twoDifferentJourneyIdsAreNeverPairedAsAStay() {
        var r = Stays.pair(List.of(entry(ALICE, "fr", "j1", 1), exit(ALICE, "fr", "j2", 2)));
        assertEquals(2, r.size());
        assertTrue(r.stream().allMatch(s -> s.basis() == Basis.NONE));
    }

    @Test
    void everyEventAppearsInExactlyOneRowAndTheRowsAreNewestFirst() {
        List<BorderEvent> all = new ArrayList<>();
        for (int i = 0; i < 6; i++) { all.add(entry(ALICE, i % 2 == 0 ? "fr" : "de", "", 10 * i)); all.add(exit(ALICE, i % 2 == 0 ? "fr" : "de", "", 10 * i + 1)); }
        all.add(entry(ALICE, "uk", "", 100));
        var r = Stays.pair(all);
        int count = 0;
        for (var s : r) { if (s.entry() != null) count++; if (s.exit() != null) count++; }
        assertEquals(all.size(), count);
        for (int i = 1; i < r.size(); i++) assertTrue(r.get(i - 1).position() > r.get(i).position());
    }

    @Test
    void theLedgerOnlyEverReadsTheHoldersOwnClearancesAndRefusalsNeverAppear() {
        var l = new BorderLedger();
        var keep = BorderLedger.Retention.UNLIMITED;
        l.add(entry(ALICE, "fr", "", 1), keep, 1);
        l.add(exit(ALICE, "fr", "", 2), keep, 2);
        l.add(entry(BOB, "fr", "", 3), keep, 3);
        var refused = new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.ENTRY, Outcome.REFUSED, "document_expired", ALICE, "p", null, "", "", "fr", "cp", "x", null, "", "fr", 4, false);
        l.add(refused, keep, 4);
        var mine = l.staysOf(ALICE, 0, 10);
        assertEquals(1, mine.total());
        assertEquals(ALICE, mine.rows().get(0).entry().playerId());
        assertEquals(1, l.staysOf(BOB, 0, 10).total());
        assertEquals(BOB, l.staysOf(BOB, 0, 10).rows().get(0).entry().playerId());
        assertEquals(0, l.staysOf(UUID.randomUUID(), 0, 10).total(), "a stranger has none");
    }
}
