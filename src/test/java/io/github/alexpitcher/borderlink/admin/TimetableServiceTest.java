package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.compat.TimetableSource.Fetched;
import io.github.alexpitcher.borderlink.compat.TimetableSource.Raw;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What one timetable answer may and may not do to the cancellations (the answer is the only thing that can remove one besides an administrator and the hold). */
class TimetableServiceTest {

    private static final long MIN = 60_000, NOW = 5_000_000_000L, P = 3, R = 9;
    private final CancellationBook book = new CancellationBook();

    private static Raw raw(long plat, long route, long sched) {
        return new Raw(plat, route, sched, sched + 20_000, 0, true, false, "Lyon", "R", "1", 0xFF0000);
    }

    private static Fetched answer(long now, int per, Raw... rows) { return new Fetched(List.of(), List.of(rows), now, per); }

    private ServiceKey cancelled(long plat, long sched) {
        ServiceKey k = new ServiceKey(plat, R, sched);
        book.cancel(k, "Lyon", UUID.randomUUID(), "Ada", NOW);
        return k;
    }

    /** Plays the same answer enough times, spread over time, for a genuinely missing service to be judged. */
    private void repeat(Fetched f, int times, long stepMs) {
        for (int i = 0; i < times; i++) {
            long now = NOW + i * stepMs;
            TimetableService.reconcile(book, new Fetched(f.platforms(), f.rows(), now, f.perPlatform()));
        }
    }

    @Test void anEmptyAnswerNeverTouchesTheBook() {
        ServiceKey k = cancelled(P, NOW + 30 * MIN);
        repeat(answer(NOW, 40), 10, 3 * MIN);
        assertTrue(book.get(k) != null && !book.get(k).orphaned());
    }

    @Test void anAnswerForAnotherPlatformIsIgnored() {
        ServiceKey k = cancelled(P, NOW + 30 * MIN);
        repeat(answer(NOW, 40, raw(P + 1, R, NOW + 10 * MIN)), 10, 3 * MIN);
        assertFalse(book.get(k).orphaned());
    }

    @Test void aFullPageThatStopsBeforeTheServiceProvesNothing() {
        ServiceKey k = cancelled(P, NOW + 60 * MIN);
        List<Raw> page = new ArrayList<>();
        for (int i = 1; i <= 3; i++) page.add(raw(P, R, NOW + i * 5 * MIN));   // asked for 3, got 3: the list may be cut off
        repeat(new Fetched(List.of(), page, NOW, 3), 10, 3 * MIN);
        assertFalse(book.get(k).orphaned());
    }

    @Test void aCompleteAnswerThatLacksTheServiceOrphansItOnlyAfterRepeatedMisses() {
        ServiceKey k = cancelled(P, NOW + 60 * MIN);
        Fetched f = answer(NOW, 40, raw(P, R, NOW + 20 * MIN), raw(P, R, NOW + 80 * MIN));
        TimetableService.reconcile(book, f);
        assertFalse(book.get(k).orphaned(), "one answer is never enough");
        repeat(f, 6, 3 * MIN);
        assertTrue(book.get(k).orphaned());
    }

    @Test void aReturningServiceKeepsItsCancellation() {
        ServiceKey k = cancelled(P, NOW + 60 * MIN);
        Fetched without = answer(NOW, 40, raw(P, R, NOW + 20 * MIN), raw(P, R, NOW + 80 * MIN));
        repeat(without, 6, 3 * MIN);
        assertTrue(book.get(k).orphaned());
        long later = NOW + 20 * MIN;
        TimetableService.reconcile(book, answer(later, 40, raw(P, R, NOW + 60 * MIN)));
        assertFalse(book.get(k).orphaned(), "the timetable came back with it");
    }
}
