package io.github.alexpitcher.borderlink.core.timetable;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServiceKeyToleranceTest {

    private static final long S = 5_000_000_000L;

    @Test void aLoneServiceGetsTheFullTolerance() {
        ServiceKey a = new ServiceKey(1, 7, S);
        assertEquals(ServiceKey.TOLERANCE_MS, ServiceKey.toleranceFor(a, List.of(a)));
        assertEquals(ServiceKey.TOLERANCE_MS, ServiceKey.toleranceFor(a, List.of(a, new ServiceKey(1, 7, S + 10 * 60_000))), "a far neighbour changes nothing");
        assertEquals(ServiceKey.TOLERANCE_MS, ServiceKey.toleranceFor(a, List.of(a, new ServiceKey(2, 7, S + 5_000), new ServiceKey(1, 8, S + 5_000))), "other platforms and routes are not neighbours");
    }

    @Test void closeNeighboursShrinkItToHalfTheirGap() {
        ServiceKey a = new ServiceKey(1, 7, S), b = new ServiceKey(1, 7, S + 12_000);
        assertEquals(6_000, ServiceKey.toleranceFor(a, List.of(a, b)));
        assertEquals(6_000, ServiceKey.toleranceFor(b, List.of(a, b)));
        assertEquals(1_000, ServiceKey.toleranceFor(a, List.of(a, new ServiceKey(1, 7, S + 500))), "never below one second");
    }

    @Test void aRecordStaysWithItsOwnServiceWhenTwoListedServicesAreClose() {
        CancellationBook book = new CancellationBook();
        ServiceKey mine = new ServiceKey(1, 7, S), other = new ServiceKey(1, 7, S + 12_000);
        book.cancel(mine, "Lyon", UUID.randomUUID(), "Ada", S - 600_000, "", Cancellation.Info.NONE);
        book.reconcile(1, List.of(mine, other), Long.MAX_VALUE, S - 600_000);
        assertEquals(mine, book.all().get(0).key(), "not re-anchored to the neighbour 12 s away");
        // MTR moves its service by 4 s while the other stays: the record follows its own (within half the 12 s gap), never the neighbour
        ServiceKey moved = new ServiceKey(1, 7, S + 4_000);
        book.reconcile(1, List.of(moved, other), Long.MAX_VALUE, S - 600_000);
        assertEquals(moved, book.all().get(0).key());
    }

    @Test void aMissingCancelledServiceDoesNotAdoptItsKnownNeighbour() {
        CancellationBook book = new CancellationBook();
        ServiceKey a = new ServiceKey(1, 7, S), b = new ServiceKey(1, 7, S + 12_000);
        book.cancel(a, "Lyon", UUID.randomUUID(), "Ada", S - 60_000, "", Cancellation.Info.NONE, List.of(a, b));
        assertEquals(6_000, book.all().get(0).matchToleranceMs());
        CancellationBook restored = new CancellationBook();
        restored.restore(book.all());
        assertNull(restored.ownerOf(b, List.of(b)));
        assertFalse(restored.reconcile(1, List.of(b), Long.MAX_VALUE, S + 1_000));
        assertEquals(a, restored.all().get(0).key());
        assertEquals(CancellationBook.Result.CANCELLED, restored.cancel(b, "Lyon", UUID.randomUUID(), "Ada", S + 1_000, "", Cancellation.Info.NONE, List.of(b)));
    }

    // Inherent limit when there was no known neighbouring service, documented: a cancelled service that is MISSING from the list cannot be told from one that drifted when another service
    // of the route is listed within the tolerance of its record; that case is what reconcile's repeated-miss rule and the 20 s bound are for.

    @Test void aServiceThatMovedSeveralSecondsIsStillTheSameRow() {
        ServiceKey was = new ServiceKey(1, 7, S), now = new ServiceKey(1, 7, S + 5_000), next = new ServiceKey(1, 7, S + 4 * 60_000);
        assertTrue(was.sameService(now, ServiceKey.toleranceFor(now, List.of(now, next))));
    }
}
