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
        assertFalse(book.isDisplayedCancelled(key(P, k.scheduledMs() + 6_000), NOW), "a neighbouring service is not the same one");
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

    private void miss(ServiceKey k, int times, long now, long coveredUntil) {
        for (int i = 0; i < times; i++) book.reconcile(P, List.of(), coveredUntil, now);
    }

    @Test void aServiceThatIsStillListedIsKept() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        for (int i = 0; i < 10; i++) assertFalse(book.reconcile(P, List.of(key(P, k.scheduledMs() + 1_000)), Long.MAX_VALUE, NOW));
        assertTrue(book.isDisplayedCancelled(k, NOW));
    }

    @Test void aMissingServiceIsOrphanedOnlyAfterRepeatedPasses() {
        ServiceKey k = key(P, NOW + 30 * MIN);
        cancel(k, NOW);
        miss(k, CancellationBook.MISSES_TO_ORPHAN - 1, NOW, Long.MAX_VALUE);
        assertTrue(book.isDisplayedCancelled(k, NOW), "one or two odd responses must not drop it");
        book.reconcile(P, List.of(), Long.MAX_VALUE, NOW);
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
        assertTrue(book.expire(NOW + 2 * MIN + CancellationBook.ORPHAN_GRACE_MS));
        assertEquals(0, book.size());
    }

    @Test void servicesBeyondTheCoveredWindowOrTooCloseToNowAreNeverJudged() {
        ServiceKey far = key(P, NOW + 200 * MIN), near = key(P, NOW + MIN);
        cancel(far, NOW);
        cancel(near, NOW);
        for (int i = 0; i < 10; i++) book.reconcile(P, List.of(), NOW + 60 * MIN, NOW);   // response only covers the next hour
        assertTrue(book.isDisplayedCancelled(far, NOW), "MTR's window did not reach it, so it cannot disprove it");
        assertTrue(book.isDisplayedCancelled(near, NOW), "it may already have left MTR's window");
    }

    @Test void reconcileOnlyTouchesTheGivenPlatform() {
        ServiceKey other = key(P + 5, NOW + 30 * MIN);
        cancel(other, NOW);
        for (int i = 0; i < 10; i++) book.reconcile(P, List.of(), Long.MAX_VALUE, NOW);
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

    @Test void thisIsInformationOnlyAndSaysSo() {
        // The record carries no train identity at all: nothing in it can refer to a physical vehicle or change MTR.
        var comps = Cancellation.class.getRecordComponents();
        for (var c : comps) assertFalse(c.getName().toLowerCase().contains("vehicle") || c.getName().toLowerCase().contains("siding"), c.getName());
    }
}
