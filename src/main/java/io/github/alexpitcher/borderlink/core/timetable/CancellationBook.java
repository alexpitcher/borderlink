package io.github.alexpitcher.borderlink.core.timetable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The server's record of cancelled passenger-information entries (Level 2). Pure rules, no game types.
 *
 * <p>It stores exceptions only, never the timetable: MTR remains the source of every service. A record is found again by
 * {@link ServiceKey#sameService}, expires by itself {@code hold} after its scheduled time (so a cancelled row stays on the boards
 * for that long even though MTR drops the row at the expected departure), and is dropped when a regenerated depot no longer
 * contains the service ({@link #reconcile}). Cancelling an entry that is no longer listed at all is refused.
 */
public final class CancellationBook {

    public static final int MAX_RECORDS = 512;
    public static final long DEFAULT_HOLD_MS = 15 * 60_000L;
    /** An orphaned record stays in the dashboard this long, greyed, then goes. */
    public static final long ORPHAN_GRACE_MS = 10 * 60_000L;
    /** Services this close to now may already have left MTR's window; they are never judged missing. */
    public static final long RECONCILE_LEAD_MS = 120_000;
    /** A service must be absent from this many consecutive passes before it counts as gone (one odd response must not drop a record). */
    public static final int MISSES_TO_ORPHAN = 3;
    /** ...and over at least this long, so a regeneration that is still in progress, a busy server or a slow response can never add up to "gone". */
    public static final long MIN_MISS_SPAN_MS = 5 * 60_000L;

    public enum Result { CANCELLED, ALREADY_CANCELLED, REINSTATED, NOT_CANCELLED, FULL, TOO_LATE }

    private final List<Cancellation> records = new ArrayList<>();
    private record Miss(int count, long first) {}
    private final Map<ServiceKey, Miss> misses = new HashMap<>();   // not persisted: a restart starts counting again
    private long holdMs = DEFAULT_HOLD_MS;
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public void setHoldMs(long ms) { holdMs = Math.max(0, ms); }

    public long holdMs() { return holdMs; }

    /** Loads saved state without notifying (a load is not a change). */
    public void restore(Collection<Cancellation> saved) {
        records.clear();
        misses.clear();
        for (Cancellation c : saved) if (records.size() < MAX_RECORDS && find(c.key()) < 0) records.add(c);
    }

    public List<Cancellation> all() { return List.copyOf(records); }

    /** The record for this service: the nearest in time among those of the same platform and route within tolerance. */
    private int find(ServiceKey k) {
        int best = -1;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < records.size(); i++) {
            ServiceKey r = records.get(i).key();
            if (!r.sameService(k)) continue;
            long d = Math.abs(r.scheduledMs() - k.scheduledMs());
            if (d < bestD) { best = i; bestD = d; }
        }
        return best;
    }

    /** Marks a listed service as cancelled. {@code now} must be before the end of its display hold, or it would vanish at once. */
    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now) { return cancel(key, destination, by, byName, now, ""); }

    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now, String reason) {
        return cancel(key, destination, by, byName, now, reason, Cancellation.Info.NONE);
    }

    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now, String reason, Cancellation.Info info) {
        if (find(key) >= 0) return Result.ALREADY_CANCELLED;
        if (now >= key.scheduledMs() + holdMs) return Result.TOO_LATE;
        if (records.size() >= MAX_RECORDS) return Result.FULL;
        records.add(new Cancellation(key, destination, by, byName, now, 0, reason, info));
        onChange.run();
        return Result.CANCELLED;
    }

    public Result reinstate(ServiceKey key) {
        int i = find(key);
        if (i < 0) return Result.NOT_CANCELLED;
        misses.remove(records.get(i).key());
        records.remove(i);
        onChange.run();
        return Result.REINSTATED;
    }

    public Cancellation get(ServiceKey key) {
        int i = find(key);
        return i < 0 ? null : records.get(i);
    }

    /**
     * What passenger displays show as cancelled at {@code now}: not orphaned, and still inside the hold. This deliberately ignores
     * whether MTR still lists the row; after its expected departure MTR no longer does, and the board draws the row from the record.
     */
    public List<Cancellation> displayed(long now) {
        List<Cancellation> out = new ArrayList<>();
        for (Cancellation c : records) if (!c.orphaned() && now < c.key().scheduledMs() + holdMs) out.add(c);
        return out;
    }

    /** Drops records whose hold has ended, and orphaned ones whose grace has ended. Returns whether anything changed. */
    public boolean expire(long now) {
        boolean changed = records.removeIf(c -> {
            boolean gone = now >= c.key().scheduledMs() + holdMs || (c.orphaned() && now >= c.orphanedAt() + ORPHAN_GRACE_MS);
            if (gone) misses.remove(c.key());
            return gone;
        });
        if (changed) onChange.run();
        return changed;
    }

    /**
     * Compares the records for one platform with a fresh timetable from MTR.
     *
     * @param listed       the services MTR returned for this platform
     * @param coveredUntil how far ahead the response reliably covers: {@code Long.MAX_VALUE} when MTR returned fewer rows than it was
     *                     asked for (nothing was cut off), otherwise the scheduled time of the last row returned
     * @return whether anything changed
     */
    public boolean reconcile(long platformId, Collection<ServiceKey> listed, long coveredUntil, long now) {
        boolean changed = false;
        for (int i = 0; i < records.size(); i++) {
            Cancellation c = records.get(i);
            ServiceKey k = c.key();
            if (k.platformId() != platformId) continue;
            ServiceKey near = null;
            for (ServiceKey l : listed) if (l.sameService(k, ServiceKey.toleranceFor(l, listed)) && (near == null || Math.abs(l.scheduledMs() - k.scheduledMs()) < Math.abs(near.scheduledMs() - k.scheduledMs()))) near = l;
            if (near != null) {
                misses.remove(k);
                Cancellation updated = c;
                if (c.orphaned()) updated = updated.withOrphanedAt(0);                    // the service is back: the cancellation applies again
                if (near.scheduledMs() != k.scheduledMs()) updated = updated.withKey(near);   // follow the service when its scheduled time moves (schedule-only to live data)
                if (updated != c) { records.set(i, updated); changed = true; }
                continue;
            }
            boolean judgeable = k.scheduledMs() > now + RECONCILE_LEAD_MS && k.scheduledMs() <= coveredUntil;
            // Only a response that shows the timetable for this very platform and route can say a service is missing from it. An empty or
            // partial answer (depot being regenerated, data not loaded, a failed request that came back empty) proves nothing.
            boolean routeShown = false;
            for (ServiceKey l : listed) if (l.platformId() == k.platformId() && l.routeId() == k.routeId()) { routeShown = true; break; }
            if (!judgeable || !routeShown || c.orphaned()) continue;
            Miss m = misses.merge(k, new Miss(1, now), (old, ignored) -> new Miss(old.count() + 1, old.first()));
            if (m.count() >= MISSES_TO_ORPHAN && now - m.first() >= MIN_MISS_SPAN_MS) { records.set(i, c.withOrphanedAt(now)); misses.remove(k); changed = true; }
        }
        if (changed) onChange.run();
        return changed;
    }

    /** True when this exact service is currently shown as cancelled. */
    public boolean isDisplayedCancelled(ServiceKey key, long now) {
        int i = find(key);
        if (i < 0) return false;
        Cancellation c = records.get(i);
        return !c.orphaned() && now < c.key().scheduledMs() + holdMs;
    }

    public int size() { return records.size(); }

    static UUID nobody() { return new UUID(0, 0); }
}
