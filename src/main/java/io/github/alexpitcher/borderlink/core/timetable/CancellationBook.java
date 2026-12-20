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
        for (Cancellation c : saved) if (records.size() < MAX_RECORDS && !duplicate(c.key())) records.add(c);   // only records within a second of each other are one service: two services 12 s apart are two records
    }

    public List<Cancellation> all() { return List.copyOf(records); }

    private boolean duplicate(ServiceKey k) {
        for (Cancellation r : records) if (r.key().sameService(k, 1_000)) return true;
        return false;
    }

    private int indexOfExact(ServiceKey k) {
        for (int i = 0; i < records.size(); i++) if (records.get(i).key().equals(k)) return i;
        return -1;
    }

    private List<ServiceKey> recordKeys() {
        List<ServiceKey> ks = new ArrayList<>(records.size());
        for (Cancellation c : records) ks.add(c.key());
        return ks;
    }

    /** Pair cancellation records using their persisted caps as well as both current sets. */
    public static int[] assign(List<Cancellation> records, List<ServiceKey> listed) {
        List<ServiceKey> keys = new ArrayList<>(records.size());
        long[] caps = new long[records.size()];
        for (int i = 0; i < records.size(); i++) { keys.add(records.get(i).key()); caps[i] = records.get(i).matchToleranceMs(); }
        return ServiceKey.assign(keys, listed, caps);
    }

    /**
     * The record for this service: the exact key if there is one, else the nearest record of the same platform and route within that record's
     * own tolerance (never more than half the distance to its neighbouring record, so a service 12 s from a cancelled one is not that one).
     */
    private int find(ServiceKey k) {
        int exact = indexOfExact(k);
        if (exact >= 0) return exact;
        List<ServiceKey> keys = recordKeys();
        int best = -1;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < records.size(); i++) {
            ServiceKey r = records.get(i).key();
            if (!r.sameService(k, Math.min(records.get(i).matchToleranceMs(), ServiceKey.toleranceFor(r, keys)))) continue;
            long d = Math.abs(r.scheduledMs() - k.scheduledMs());
            if (d < bestD) { best = i; bestD = d; }
        }
        return best;
    }

    /**
     * The record that belongs to {@code key}, one of the services MTR {@code listed}, under the same one-to-one rule everything else uses
     * ({@link ServiceKey#assign}), or null. With a listing the neighbouring services are known, so two services 12 s apart are told apart.
     */
    public Cancellation ownerOf(ServiceKey key, List<ServiceKey> listed) {
        int at = listed.indexOf(key);
        if (at < 0) { int i = find(key); return i < 0 ? null : records.get(i); }
        int[] own = assign(records, listed);
        for (int i = 0; i < own.length; i++) if (own[i] == at) return records.get(i);
        return null;
    }

    /** Marks a listed service as cancelled. {@code now} must be before the end of its display hold, or it would vanish at once. */
    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now) { return cancel(key, destination, by, byName, now, ""); }

    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now, String reason) {
        return cancel(key, destination, by, byName, now, reason, Cancellation.Info.NONE);
    }

    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now, String reason, Cancellation.Info info) {
        return cancel(key, destination, by, byName, now, reason, info, List.of());
    }

    /** As above, with the services MTR listed so that a neighbouring cancelled service is not mistaken for this one. */
    public Result cancel(ServiceKey key, String destination, UUID by, String byName, long now, String reason, Cancellation.Info info, List<ServiceKey> listed) {
        if (indexOfExact(key) >= 0 || ownerOf(key, listed.contains(key) ? listed : List.of()) != null) return Result.ALREADY_CANCELLED;
        if (now >= key.scheduledMs() + holdMs) return Result.TOO_LATE;
        if (records.size() >= MAX_RECORDS) return Result.FULL;
        records.add(new Cancellation(key, destination, by, byName, now, 0, reason, info, ServiceKey.toleranceFor(key, listed)));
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
    public boolean reconcile(long platformId, Collection<ServiceKey> listed, long coveredUntil, long now) { return reconcile(platformId, listed, coveredUntil, now, false); }

    /**
     * @param confirmed true (a regenerated timetable that has settled): the record is removed outright. Used right after MTR reported that a depot finished regenerating and the answer was taken after it settled: a service
     *                  missing from an answer that shows its route is gone at once, without the usual repeated absences (every other guard stays)
     */
    /** After a regeneration MTR may move every service of a platform by the same few seconds (another siding or path length): the largest shift followed, ms. */
    static final long REANCHOR_MAX_MS = 60_000, REANCHOR_MAX_UNIFORM_MS = 300_000, REANCHOR_SPREAD_MS = 5_000;

    /**
     * A regenerated timetable can be the same services, all moved by one small offset (real-time departures are anchored at the siding, so a different path moves every
     * arrival at a platform together). When every record of one platform and route that no longer matches has its nearest listed service at the same offset, the records
     * follow that offset instead of being taken for removed services. Several offsets, an offset of half the spacing or more, or a listed service already followed by
     * another record keep the records unmatched, so a genuinely changed timetable still removes what is gone.
     */
    private boolean reanchor(long platformId, List<ServiceKey> listedList) {
        int[] own = assign(records, listedList);
        Map<Long, List<Integer>> byRoute = new HashMap<>();
        for (int i = 0; i < records.size(); i++) if (records.get(i).key().platformId() == platformId && own[i] < 0) byRoute.computeIfAbsent(records.get(i).key().routeId(), r -> new ArrayList<>()).add(i);
        boolean changed = false;
        for (var e : byRoute.entrySet()) {
            List<ServiceKey> route = new ArrayList<>();
            for (ServiceKey l : listedList) if (l.platformId() == platformId && l.routeId() == e.getKey()) route.add(l);
            if (route.isEmpty()) continue;
            route.sort(java.util.Comparator.comparingLong(ServiceKey::scheduledMs));
            long gap = Long.MAX_VALUE;
            for (int i = 1; i < route.size(); i++) gap = Math.min(gap, route.get(i).scheduledMs() - route.get(i - 1).scheduledMs());
            List<Integer> idx = e.getValue();
            // several records moved by the same amount prove a shift of the whole timetable (up to just under half the spacing); one record alone only a small one
            long cap = idx.size() >= 2 ? REANCHOR_MAX_UNIFORM_MS : REANCHOR_MAX_MS;
            long limit = Math.min(cap, gap == Long.MAX_VALUE ? cap : gap / 2 - 1); ServiceKey[] to = new ServiceKey[idx.size()]; long lo = Long.MAX_VALUE, hi = Long.MIN_VALUE; boolean ok = true;
            java.util.Set<ServiceKey> used = new java.util.HashSet<>();
            for (int n = 0; n < idx.size() && ok; n++) {
                ServiceKey k = records.get(idx.get(n)).key(), best = null;
                for (ServiceKey l : route) if (best == null || Math.abs(l.scheduledMs() - k.scheduledMs()) < Math.abs(best.scheduledMs() - k.scheduledMs())) best = l;
                long d = best.scheduledMs() - k.scheduledMs();
                if (Math.abs(d) > limit || !used.add(best)) { ok = false; break; }
                to[n] = best; lo = Math.min(lo, d); hi = Math.max(hi, d);
            }
            if (!ok || hi - lo > REANCHOR_SPREAD_MS) continue;
            for (int n = 0; n < idx.size(); n++) { records.set(idx.get(n), records.get(idx.get(n)).withKey(to[n])); misses.remove(records.get(idx.get(n)).key()); changed = true; }
        }
        return changed;
    }

    public boolean reconcile(long platformId, Collection<ServiceKey> listed, long coveredUntil, long now, boolean confirmed) {
        boolean changed = false;
        List<ServiceKey> listedList = new ArrayList<>(listed);
        List<Cancellation> gone = new ArrayList<>();
        if (confirmed && reanchor(platformId, listedList)) changed = true;
        int[] own = assign(records, listedList);   // one-to-one: a listed service is followed by at most one record
        for (int i = 0; i < records.size(); i++) {
            Cancellation c = records.get(i);
            ServiceKey k = c.key();
            if (k.platformId() != platformId) continue;
            ServiceKey near = own[i] >= 0 ? listedList.get(own[i]) : null;
            if (near != null) {
                misses.remove(k);
                Cancellation updated = c.withMatchTolerance(ServiceKey.toleranceFor(near, listedList));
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
            if (confirmed) { gone.add(c); misses.remove(k); changed = true; continue; }
            Miss m = misses.merge(k, new Miss(1, now), (old, ignored) -> new Miss(old.count() + 1, old.first()));
            if (m.count() >= MISSES_TO_ORPHAN && now - m.first() >= MIN_MISS_SPAN_MS) { records.set(i, c.withOrphanedAt(now)); misses.remove(k); changed = true; }
        }
        records.removeAll(gone);   // confirmed obsolete: removed outright, not greyed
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
