package io.github.alexpitcher.borderlink.core.board;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * Departures an operator's own tool has confirmed as held or cancelled, kept only so that passengers can still read about them after the timetable has dropped
 * them. A presentation cache, not a record: it is fed by confirmed events only, bounded, forgets by itself and is never saved. Pure rules, no game types.
 */
public final class ConfirmedServices {

    public static final int MAX = 256;
    /** A hold nobody ends or withdraws is forgotten after this long. */
    public static final long HELD_MS = 60 * 60_000L;
    /** A released train stays listed until the timetable has it again, at most this long, so that it does not vanish between two answers. */
    public static final long RETURN_MS = 6_000;

    public enum Change { HELD, CANCELLED, RUNNING }

    /** One departure, exactly as the operator's tool and the railway name it. */
    public record Key(String dimension, long sidingId, int departureIndex) {}

    /** What is known about one departure; its platform calls arrive a moment later. */
    public static final class Entry {
        private final boolean held;
        private final String depot;
        private final long since;
        private boolean ended;
        private long endedAt;
        private List<BoardRules.Train> calls;

        private Entry(boolean held, String depot, long since, List<BoardRules.Train> calls) { this.held = held; this.depot = depot; this.since = since; this.calls = calls; }

        public boolean needsCalls() { return calls.isEmpty(); }
    }

    private final Map<Key, Entry> entries = new LinkedHashMap<>();

    /** A confirmed change. Returns the entry whose calls are to be looked up, or null. */
    public Entry confirm(Key key, Change change, String depot, long now) {
        Entry old = entries.remove(key);
        if (change == Change.RUNNING) {
            if (old == null) return null;
            entries.put(key, old);                                      // a cancelled departure is over; only a later occurrence can run again
            if (old.held && !old.ended) { old.ended = true; old.endedAt = now; }
            return null;
        }
        boolean held = change == Change.HELD;
        Entry e = new Entry(held, depot, now, old != null && old.held ? old.calls : List.of());      // held, then cancelled: the same run
        entries.put(key, e);
        if (entries.size() > MAX) entries.remove(entries.keySet().iterator().next());
        return e.needsCalls() ? e : null;
    }

    /** The answer to a lookup; ignored when something newer has replaced the entry meanwhile. */
    public void calls(Key key, Entry e, List<BoardRules.Train> calls) { if (entries.get(key) == e) e.calls = List.copyOf(calls); }

    /** The depot was cleared, regenerated or redeployed: the vehicles it was holding, and its departure numbers, are gone. */
    public void depotChanged(String depot) { entries.values().removeIf(e -> e.held && e.depot.equals(depot)); }

    public void clear() { entries.clear(); }

    public int size() { return entries.size(); }

    /** @param afterMs how long a cancelled train stays listed after its time */
    public List<BoardRules.Confirmed> at(LongPredicate platform, long now, long afterMs) {
        entries.values().removeIf(e -> e.ended && now - e.endedAt > RETURN_MS || now - e.since > (e.held ? HELD_MS : e.calls.isEmpty() ? 60_000 : last(e) - e.since + Math.max(afterMs, 60_000)));
        List<BoardRules.Confirmed> out = new ArrayList<>();
        for (Entry e : entries.values()) for (BoardRules.Train t : e.calls)
            if (platform.test(t.platformId()) && (e.held || now <= Math.max(t.departure(), e.since) + Math.max(afterMs, 60_000))) out.add(new BoardRules.Confirmed(t, e.held, e.ended));
        return out;
    }

    private static long last(Entry e) { long m = e.since; for (BoardRules.Train t : e.calls) m = Math.max(m, t.departure()); return m; }
}
