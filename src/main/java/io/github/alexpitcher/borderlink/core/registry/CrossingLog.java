package io.github.alexpitcher.borderlink.core.registry;

import io.github.alexpitcher.borderlink.core.model.CrossingRecord;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Minimal, bounded history of completed crossings. Idempotent per transaction id, so a crossing can never be
 * recorded twice however many times a gate retries after a restart.
 */
public final class CrossingLog {

    private final LinkedList<CrossingRecord> records = new LinkedList<>();
    private final Set<UUID> txIds = new HashSet<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable listener) {
        this.onChange = listener == null ? () -> {} : listener;
    }

    public static CrossingLog of(Collection<CrossingRecord> initial) {
        CrossingLog log = new CrossingLog();
        for (CrossingRecord r : initial) {
            if (log.txIds.add(r.txId())) log.records.add(r);
        }
        return log;
    }

    /** @return false if this transaction was already recorded. */
    public boolean add(CrossingRecord record, Retention retention) {
        if (!txIds.add(record.txId())) return false;
        records.add(record);
        prune(record.gameTick(), retention);
        onChange.run();
        return true;
    }

    public boolean contains(UUID txId) {
        return txIds.contains(txId);
    }

    public int size() {
        return records.size();
    }

    public List<CrossingRecord> all() {
        return Collections.unmodifiableList(new ArrayList<>(records));
    }

    /** Most recent first. */
    public List<CrossingRecord> recent(int max) {
        List<CrossingRecord> out = new ArrayList<>();
        Iterator<CrossingRecord> it = records.descendingIterator();
        while (it.hasNext() && out.size() < max) out.add(it.next());
        return out;
    }

    public List<CrossingRecord> forHolder(UUID holderId, int max) {
        List<CrossingRecord> out = new ArrayList<>();
        Iterator<CrossingRecord> it = records.descendingIterator();
        while (it.hasNext() && out.size() < max) {
            CrossingRecord r = it.next();
            if (r.holderId().equals(holderId)) out.add(r);
        }
        return out;
    }

    /** Remove records beyond retention. @return how many were removed. */
    public int prune(long nowTick, Retention retention) {
        int removed = 0;
        if (retention.maxAgeTicks() > 0) {
            Iterator<CrossingRecord> it = records.iterator();
            while (it.hasNext()) {
                CrossingRecord r = it.next();
                if (nowTick - r.gameTick() > retention.maxAgeTicks()) {
                    it.remove();
                    txIds.remove(r.txId());
                    removed++;
                }
            }
        }
        if (retention.maxRecords() > 0) {
            while (records.size() > retention.maxRecords()) {
                txIds.remove(records.removeFirst().txId());
                removed++;
            }
        }
        if (removed > 0) onChange.run();
        return removed;
    }

    /** Privacy tool: erase everything recorded about one holder. */
    public int removeHolder(UUID holderId) {
        int removed = 0;
        Iterator<CrossingRecord> it = records.iterator();
        while (it.hasNext()) {
            CrossingRecord r = it.next();
            if (r.holderId().equals(holderId)) {
                it.remove();
                txIds.remove(r.txId());
                removed++;
            }
        }
        if (removed > 0) onChange.run();
        return removed;
    }
}
