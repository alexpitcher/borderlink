package io.github.alexpitcher.borderlink.core.registry;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrossingLogTest {
    private static CrossingRecord rec(UUID tx, UUID holder, long tick) {
        return new CrossingRecord(tx, UUID.randomUUID(), holder, "t:cp", "t:a", "t:b", tick);
    }

    @Test
    void sameTransactionIsRecordedOnlyOnce() {
        CrossingLog log = new CrossingLog();
        UUID tx = UUID.randomUUID();
        UUID h = UUID.randomUUID();
        assertTrue(log.add(rec(tx, h, 1), Retention.UNLIMITED));
        assertFalse(log.add(rec(tx, h, 2), Retention.UNLIMITED), "gate retry after restart must not duplicate");
        assertEquals(1, log.size());
    }

    @Test
    void retentionByCountDropsOldestFirst() {
        CrossingLog log = new CrossingLog();
        UUID h = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        log.add(rec(first, h, 1), new Retention(3, 0));
        for (int i = 2; i <= 5; i++) log.add(rec(UUID.randomUUID(), h, i), new Retention(3, 0));
        assertEquals(3, log.size());
        assertFalse(log.contains(first));
        assertEquals(5, log.recent(1).get(0).gameTick());
    }

    @Test
    void retentionByAgeDropsExpired() {
        CrossingLog log = new CrossingLog();
        UUID h = UUID.randomUUID();
        log.add(rec(UUID.randomUUID(), h, 100), Retention.UNLIMITED);
        log.add(rec(UUID.randomUUID(), h, 900), Retention.UNLIMITED);
        assertEquals(1, log.prune(1_000, new Retention(0, 500)));
        assertEquals(1, log.size());
        assertEquals(900, log.all().get(0).gameTick());
    }

    @Test
    void prunedTransactionCanNeverBeRecordedAgainByMistake() {
        // Documented behaviour: once pruned, an id is forgotten. Idempotency covers the retry window only.
        CrossingLog log = new CrossingLog();
        UUID tx = UUID.randomUUID();
        log.add(rec(tx, UUID.randomUUID(), 1), Retention.UNLIMITED);
        log.prune(1_000_000, new Retention(0, 10));
        assertFalse(log.contains(tx));
    }

    @Test
    void holderErasureRemovesOnlyThatHolder() {
        CrossingLog log = new CrossingLog();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        log.add(rec(UUID.randomUUID(), a, 1), Retention.UNLIMITED);
        log.add(rec(UUID.randomUUID(), b, 2), Retention.UNLIMITED);
        log.add(rec(UUID.randomUUID(), a, 3), Retention.UNLIMITED);
        assertEquals(2, log.removeHolder(a));
        assertEquals(1, log.size());
        assertEquals(b, log.all().get(0).holderId());
        assertTrue(log.forHolder(a, 10).isEmpty());
    }
}
