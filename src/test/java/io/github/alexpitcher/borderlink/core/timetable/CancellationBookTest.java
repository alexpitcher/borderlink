package io.github.alexpitcher.borderlink.core.timetable;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CancellationBookTest {

    private static final long MIN = 60_000, HOLD = 15 * MIN, P = 1, R = 7;
    private static final long NOW = 1_000_000_000L;
    private final CancellationBook book = new CancellationBook();
    private final UUID op = UUID.randomUUID();

    private static ServiceKey key(long plat, long sched) { return new ServiceKey(plat, R, sched); }

    private CancellationBook.Result cancel(ServiceKey k, long now) { return book.cancel(k, "Lyon", op, "Ada", now); }

    @Test void cancelRecordsAndIsIdempotent() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        assertEquals(CancellationBook.Result.CANCELLED, cancel(k, NOW));
        assertEquals(CancellationBook.Result.ALREADY_CANCELLED, cancel(k, NOW));
        assertEquals(1, book.size());
        assertTrue(book.isDisplayedCancelled(k, NOW));
    }

    @Test void identityToleratesSmallJitterOnlyOnTheSameRouteAndPlatform() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        cancel(k, NOW);
        assertTrue(book.isDisplayedCancelled(key(P, k.scheduledMs() + 4_000), NOW));
        assertFalse(book.isDisplayedCancelled(key(P, k.scheduledMs() + 25_000), NOW), "a neighbouring service is not the same one");
        assertFalse(book.isDisplayedCancelled(key(P + 1, k.scheduledMs()), NOW));
        assertFalse(book.isDisplayedCancelled(new ServiceKey(P, R + 1, k.scheduledMs()), NOW));
    }

    @Test void reinstateRemovesAndUnknownIsReported() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        cancel(k, NOW);
        assertEquals(CancellationBook.Result.REINSTATED, book.reinstate(k));
        assertFalse(book.isDisplayedCancelled(k, NOW));
        assertEquals(CancellationBook.Result.NOT_CANCELLED, book.reinstate(k));
    }

    @Test void cancelledRowStaysDuringTheHoldEvenAfterMtrDropsIt() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        cancel(k, NOW);
        long afterDeparture = k.scheduledMs() + 5 * MIN;   // MTR dropped the row at the expected departure
        assertTrue(book.isDisplayedCancelled(k, afterDeparture));
        assertEquals(1, book.displayed(afterDeparture).size());
        assertFalse(book.expire(afterDeparture), "the hold has not ended: nothing is deleted");
        assertEquals(1, book.size());
    }

    @Test void holdEndsAndRecordExpires() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        cancel(k, NOW);
        long end = k.scheduledMs() + HOLD;
        assertTrue(book.isDisplayedCancelled(k, end - 1));
        assertFalse(book.isDisplayedCancelled(k, end));
        assertTrue(book.expire(end));
        assertEquals(0, book.size());
    }

    @Test void holdIsConfigurable() {
        book.setHoldMs(2 * MIN);
        ServiceKey k = key(P, NOW + MIN);
        cancel(k, NOW);
        assertTrue(book.isDisplayedCancelled(k, k.scheduledMs() + MIN));
        assertFalse(book.isDisplayedCancelled(k, k.scheduledMs() + 2 * MIN));
    }

    @Test void cannotCancelAServiceWhoseHoldHasAlreadyEnded() {
        assertEquals(CancellationBook.Result.TOO_LATE, cancel(key(P, NOW - HOLD), NOW));
        assertEquals(0, book.size());
    }

    @Test void cancelling_isBounded() {
        for (int i = 0; i < CancellationBook.MAX_RECORDS; i++) assertEquals(CancellationBook.Result.CANCELLED, cancel(key(P, NOW + (i + 1) * MIN), NOW));
        assertEquals(CancellationBook.Result.FULL, cancel(key(P, NOW + 9999 * MIN), NOW));
    }

    // ---- regeneration

    /** A response that does show the route (another service of it) but not the cancelled one; each pass is {@code step} later. */
    private void miss(ServiceKey k, int times, long now, long coveredUntil) {
        ServiceKey sibling = new ServiceKey(k.platformId(), k.routeId(), k.scheduledMs() + 20 * MIN);
        for (int i = 0; i < times; i++) book.reconcile(k.platformId(), List.of(sibling), coveredUntil, now + i * CancellationBook.MIN_MISS_SPAN_MS / 2);
    }

    @Test void afterAConfirmedRegenerationAMissingServiceIsRemovedAtOnceButAKeptOneStays() {
        ServiceKey gone = key(P, NOW + 30 * MIN), kept = key(P, NOW + 50 * MIN);
        cancel(gone, NOW); cancel(kept, NOW);
        ServiceKey sibling = new ServiceKey(P, gone.routeId(), NOW + 70 * MIN);
        assertFalse(book.reconcile(P, List.of(sibling, kept), Long.MAX_VALUE, NOW, false) && book.size() < 2, "an unconfirmed single pass never drops a record");
        assertTrue(book.reconcile(P, List.of(sibling, new ServiceKey(P, kept.routeId(), kept.scheduledMs() + 4_000)), Long.MAX_VALUE, NOW, true));
        assertEquals(1, book.size(), "the obsolete record is removed outright");
        assertNotNull(book.get(kept), "the cancellation of the service that still exists stays (and follows its new time)");
    }

    @Test void aConfirmedPassNeverJudgesAnAnswerThatDoesNotShowTheRoute() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        assertFalse(book.reconcile(P, List.of(), Long.MAX_VALUE, NOW, true));
        assertFalse(book.reconcile(P, List.of(new ServiceKey(P, k.routeId() + 1, k.scheduledMs())), Long.MAX_VALUE, NOW, true));
        assertEquals(1, book.size());
    }

    @Test void aServiceThatIsStillListedIsKept() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        for (int i = 0; i < 10; i++) book.reconcile(P, List.of(key(P, k.scheduledMs() + 1_000)), Long.MAX_VALUE, NOW);
        assertTrue(book.isDisplayedCancelled(k, NOW));
        assertFalse(book.get(k).orphaned());
    }

    @Test void theRecordFollowsAServiceWhoseScheduledTimeMoves() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        long moved = k.scheduledMs();
        for (int i = 0; i < 6; i++) {   // schedule-only to live data moved a real service by about 5 s; several such steps must not lose it
            moved += 5_000;
            book.reconcile(P, List.of(key(P, moved)), Long.MAX_VALUE, NOW);
            assertTrue(book.isDisplayedCancelled(key(P, moved), NOW), "still cancelled after moving to " + moved);
        }
        assertEquals(1, book.size());
        assertEquals(moved, book.all().get(0).key().scheduledMs(), "the record re-anchored to where the service now is");
    }

    @Test void theNearestRowOfTheRouteOwnsTheCancellation() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        assertTrue(book.isDisplayedCancelled(key(P, k.scheduledMs() + 12_000), NOW));
        assertFalse(book.isDisplayedCancelled(key(P, k.scheduledMs() + 21_000), NOW), "beyond tolerance it is another service");
    }

    @Test void aMissingServiceIsOrphanedOnlyAfterRepeatedPasses() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        miss(k, CancellationBook.MISSES_TO_ORPHAN - 1, NOW, Long.MAX_VALUE);
        assertTrue(book.isDisplayedCancelled(k, NOW), "one or two odd responses must not drop it");
        miss(k, CancellationBook.MISSES_TO_ORPHAN, NOW, Long.MAX_VALUE);
        assertFalse(book.isDisplayedCancelled(k, NOW), "gone: no longer shown on displays");
        assertTrue(book.get(k).orphaned());
        assertEquals(1, book.size(), "kept (greyed) for the dashboard");
    }

    @Test void anInterveningSightingResetsTheMissCount() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        miss(k, 2, NOW, Long.MAX_VALUE);
        book.reconcile(P, List.of(k), Long.MAX_VALUE, NOW);
        miss(k, 2, NOW, Long.MAX_VALUE);
        assertTrue(book.isDisplayedCancelled(k, NOW));
    }

    @Test void orphanedRecordIsDeletedAfterTheGraceAndRevivesIfTheServiceReturns() {
        ServiceKey k = key(P, NOW + 60 * MIN);
        cancel(k, NOW);
        miss(k, CancellationBook.MISSES_TO_ORPHAN, NOW, Long.MAX_VALUE);
        assertTrue(book.get(k).orphaned());
        assertTrue(book.reconcile(P, List.of(k), Long.MAX_VALUE, NOW + MIN), "the service is back");
        assertTrue(book.isDisplayedCancelled(k, NOW + MIN));
        miss(k, CancellationBook.MISSES_TO_ORPHAN, NOW + 2 * MIN, Long.MAX_VALUE);
        long orphanedAt = book.get(k).orphanedAt();
        assertTrue(orphanedAt > 0);
        assertTrue(book.expire(orphanedAt + CancellationBook.ORPHAN_GRACE_MS));
        assertEquals(0, book.size());
    }

    @Test void servicesBeyondTheCoveredWindowOrTooCloseToNowAreNeverJudged() {
        ServiceKey far = key(P, NOW + 200 * MIN), near = key(P, NOW + MIN);
        cancel(far, NOW);
        cancel(near, NOW);
        miss(far, 10, NOW, NOW + 60 * MIN);   // response only covers the next hour
        assertTrue(book.isDisplayedCancelled(far, NOW), "MTR's window did not reach it, so it cannot disprove it");
        assertTrue(book.isDisplayedCancelled(near, NOW), "it may already have left MTR's window");
    }

    @Test void reconcileOnlyTouchesTheGivenPlatform() {
        ServiceKey other = key(P + 5, NOW + 30 * MIN);
        cancel(other, NOW);
        miss(key(P, NOW + 30 * MIN), 10, NOW, Long.MAX_VALUE);
        assertTrue(book.isDisplayedCancelled(other, NOW));
    }

    @Test void restoreDoesNotNotifyAndDropsDuplicates() {
        int[] changes = {0};
        book.setChangeListener(() -> changes[0]++);
        ServiceKey k = key(P, NOW + 10 * MIN);
        book.restore(List.of(new Cancellation(k, "Lyon", op, "Ada", NOW, 0), new Cancellation(key(P, k.scheduledMs() + 1000), "Dup", op, "Ada", NOW, 0)));
        assertEquals(0, changes[0]);
        assertEquals(1, book.size());
        cancel(key(P, NOW + 20 * MIN), NOW);
        assertEquals(1, changes[0]);
    }

    @Test void anEmptyOrRouteLessResponseNeverOrphansAnything() {
        ServiceKey k = key(P, NOW + 60 * MIN);
        cancel(k, NOW);
        for (int i = 0; i < 50; i++) book.reconcile(P, List.of(), Long.MAX_VALUE, NOW + i * MIN);                                  // depot regenerating: no rows at all
        for (int i = 0; i < 50; i++) book.reconcile(P, List.of(new ServiceKey(P, R + 9, k.scheduledMs())), Long.MAX_VALUE, NOW + i * MIN);   // other route only
        assertTrue(book.isDisplayedCancelled(k, NOW));
        assertFalse(book.get(k).orphaned());
    }

    @Test void manyQuickMissesWithinTheMinimumSpanDoNotOrphan() {
        ServiceKey k = key(P, NOW + 60 * MIN);
        cancel(k, NOW);
        ServiceKey sibling = new ServiceKey(P, R, k.scheduledMs() + 20 * MIN);
        for (int i = 0; i < 100; i++) book.reconcile(P, List.of(sibling), Long.MAX_VALUE, NOW + i * 1_000L);   // 100 passes in under two minutes
        assertFalse(book.get(k).orphaned());
        book.reconcile(P, List.of(sibling), Long.MAX_VALUE, NOW + CancellationBook.MIN_MISS_SPAN_MS + 1);
        assertTrue(book.get(k).orphaned());
    }

    @Test void reasonIsKeptTrimmedAndBounded() {
        ServiceKey k = key(P, NOW + 10 * MIN);
        book.cancel(k, "Lyon", op, "Ada", NOW, "  signal failure  ");
        assertEquals("signal failure", book.get(k).reason());
        ServiceKey k2 = key(P, NOW + 20 * MIN);
        book.cancel(k2, "Nice", op, "Ada", NOW, "x".repeat(500));
        assertEquals(Cancellation.MAX_REASON, book.get(k2).reason().length());
    }

    @Test void thisIsInformationOnlyAndSaysSo() {
        // The record carries no train identity at all: nothing in it can refer to a physical vehicle or change MTR.
        var comps = Cancellation.class.getRecordComponents();
        for (var c : comps) assertFalse(c.getName().toLowerCase().contains("vehicle") || c.getName().toLowerCase().contains("siding"), c.getName());
    }

    // ---- a regeneration that moves every service of a platform by the same few seconds (seen in a real client run: +24.3 s on both routes after a restart)
    private static List<ServiceKey> grid(long route, long first, long stepMs, int n) { List<ServiceKey> l = new java.util.ArrayList<>(); for (int i = 0; i < n; i++) l.add(new ServiceKey(P, route, first + i * stepMs)); return l; }

    @Test void aUniformShiftAfterARegenerationKeepsTheRecords() {
        long step = 200_000, first = NOW + 5 * MIN;
        cancel(new ServiceKey(P, R, first + 3 * step), NOW); cancel(new ServiceKey(P, R, first + 5 * step), NOW);
        List<ServiceKey> shifted = grid(R, first + 24_326, step, 16);
        assertTrue(book.reconcile(P, shifted, Long.MAX_VALUE, NOW, true));
        assertEquals(2, book.size(), "the same services, all 24.3 s later: still cancelled");
        assertTrue(book.isDisplayedCancelled(shifted.get(3), NOW));
        assertTrue(book.isDisplayedCancelled(shifted.get(5), NOW));
        assertFalse(book.isDisplayedCancelled(shifted.get(4), NOW));
    }

    @Test void aShiftIsNotFollowedUnlessConfirmedOrWhenItIsNotUniform() {
        long step = 200_000, first = NOW + 5 * MIN;
        cancel(new ServiceKey(P, R, first + 3 * step), NOW); cancel(new ServiceKey(P, R, first + 5 * step), NOW);
        book.reconcile(P, grid(R, first + 24_326, step, 16), Long.MAX_VALUE, NOW, false);
        assertEquals(2, book.size(), "an unconfirmed pass never removes");
        // different offsets for the two services: not a uniform move, so the records are judged one by one and the missing ones removed
        List<ServiceKey> mixed = new java.util.ArrayList<>(grid(R, first, step, 16));
        mixed.set(3, new ServiceKey(P, R, first + 3 * step + 30_000)); mixed.set(5, new ServiceKey(P, R, first + 5 * step - 30_000));
        assertTrue(book.reconcile(P, mixed, Long.MAX_VALUE, NOW, true));
        assertEquals(0, book.size());
    }

    @Test void aChangedTimetableStillRemovesWhatIsGone() {
        long first = NOW + 5 * MIN;   // 6 minute grid becomes a 12 minute grid: every second service disappears
        cancel(new ServiceKey(P, R, first + 2 * 6 * MIN), NOW);   // survives (slot 4 of 12-min grid)
        cancel(new ServiceKey(P, R, first + 3 * 6 * MIN), NOW);   // gone
        assertTrue(book.reconcile(P, grid(R, first, 12 * MIN, 8), Long.MAX_VALUE, NOW, true));
        assertEquals(1, book.size());
        assertTrue(book.isDisplayedCancelled(new ServiceKey(P, R, first + 2 * 6 * MIN), NOW));
    }

    @Test void aLargerUniformShiftIsFollowedByTwoRecordsButNotByOneAlone() {   // a real run moved every service by 77 s on a 200 s grid
        long step = 200_000, first = NOW + 5 * MIN;
        cancel(new ServiceKey(P, R, first + 3 * step), NOW); cancel(new ServiceKey(P, R, first + 5 * step), NOW);
        assertTrue(book.reconcile(P, grid(R, first - 77_312, step, 16), Long.MAX_VALUE, NOW, true));
        assertEquals(2, book.size());
        CancellationBook lone = new CancellationBook();
        lone.cancel(new ServiceKey(P, R, first + 3 * step), "Lyon", op, "Ada", NOW);
        assertTrue(lone.reconcile(P, grid(R, first - 77_312, step, 16), Long.MAX_VALUE, NOW, true));
        assertEquals(0, lone.size(), "one record alone does not prove a shift that large");
    }
}
