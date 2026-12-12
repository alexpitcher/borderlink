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

    /**
     * @param countries the countries the change concerns. Empty means server-wide (or recorded before scoping existed):
     *                  only a global administrator may read such an entry.
     */
    public record Entry(long epochMillisUtc, UUID actor, String actorName, String summary, java.util.Set<String> countries) {
        public Entry { countries = java.util.Set.copyOf(countries); }

        public Entry(long epochMillisUtc, UUID actor, String actorName, String summary) { this(epochMillisUtc, actor, actorName, summary, java.util.Set.of()); }

        /** Whether someone who administers {@code scope} (or everything, if {@code global}) may read this entry. */
        public boolean visibleTo(boolean global, java.util.Set<String> scope) {
            if (global) return true;
            for (String c : countries) if (scope.contains(c)) return true;
            return false;
        }
    }

    private final Deque<Entry> entries = new ArrayDeque<>();
    private Runnable changeListener = () -> {};

    public void setChangeListener(Runnable r) { this.changeListener = r; }

    public void add(long epochMillisUtc, UUID actor, String actorName, String summary, java.util.Collection<String> countries) {
        restore(new Entry(epochMillisUtc, actor, actorName, summary, new java.util.HashSet<>(countries)));
        changeListener.run();
    }

    /** Load from storage without notifying. */
    public void restore(Entry e) {
        entries.addLast(e);
        while (entries.size() > MAX_ENTRIES) entries.removeFirst();
    }

    /** Oldest first. */
    public List<Entry> all() { return new ArrayList<>(entries); }

    /** Newest first, at most {@code n}, only the entries this reader is allowed to see (the filter runs before the limit). */
    public List<Entry> latestVisibleTo(int n, boolean global, java.util.Set<String> scope) {
        List<Entry> all = all();
        List<Entry> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < n; i--) if (all.get(i).visibleTo(global, scope)) out.add(all.get(i));
        return out;
    }

    /** Newest first, at most {@code n}. */
    public List<Entry> latest(int n) {
        List<Entry> all = all();
        List<Entry> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < n; i--) out.add(all.get(i));
        return out;
    }
}
