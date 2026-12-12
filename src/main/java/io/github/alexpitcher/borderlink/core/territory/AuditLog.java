package io.github.alexpitcher.borderlink.core.territory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Who changed the territory map or an equipment assignment, and when (real UTC time, not game ticks). Bounded so it can
 * never grow without limit; the oldest entries are dropped first. Holds only the admin's UUID and name at the time.
 */
public final class AuditLog {

    public static final int MAX_ENTRIES = 500;

    public record Entry(long epochMillisUtc, UUID actor, String actorName, String summary) {}

    private final Deque<Entry> entries = new ArrayDeque<>();
    private Runnable changeListener = () -> {};

    public void setChangeListener(Runnable r) { this.changeListener = r; }

    public void add(long epochMillisUtc, UUID actor, String actorName, String summary) {
        restore(new Entry(epochMillisUtc, actor, actorName, summary));
        changeListener.run();
    }

    /** Load from storage without notifying. */
    public void restore(Entry e) {
        entries.addLast(e);
        while (entries.size() > MAX_ENTRIES) entries.removeFirst();
    }

    /** Oldest first. */
    public List<Entry> all() { return new ArrayList<>(entries); }

    /** Newest first, at most {@code n}. */
    public List<Entry> latest(int n) {
        List<Entry> all = all();
        List<Entry> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < n; i--) out.add(all.get(i));
        return out;
    }
}
