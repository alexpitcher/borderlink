package io.github.alexpitcher.borderlink.core.territory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The authoritative set of country regions for a world, with a revision counter for optimistic concurrency.
 *
 * <p>Edits arrive as batches carrying the revision they were made against. A batch is applied atomically: if any edit
 * is invalid, stale or conflicting nothing changes. The registry has no Minecraft dependency; authorisation is the
 * caller's job and happens before any batch reaches it.
 *
 * <p>Two countries may never claim the same block in the same dimension. Several regions of one country may touch or
 * overlap freely.
 */
public final class TerritoryRegistry {

    public static final int MIN_SPAN = 2;
    public static final int MAX_SPAN = 200_000;
    public static final int MAX_BATCH = 64;
    public static final int MAX_REGIONS = 4096;

    /** Result of {@link #applyBatch}: either the new revision and the regions that changed, or one rejection. */
    public record Outcome(Rejection rejection, int editIndex, String detail, long revision, List<Region> added,
                          List<Region> changed, List<Region> removed) {
        public boolean ok() { return rejection == null; }

        static Outcome reject(Rejection r, int index, String detail, long revision) {
            return new Outcome(r, index, detail, revision, List.of(), List.of(), List.of());
        }
    }

    private final Map<String, Region> regions = new LinkedHashMap<>();
    private long revision;
    private int nextSeq = 1;

    public TerritoryRegistry() {}

    /** Reconstitute from storage. */
    public TerritoryRegistry(long revision, int nextSeq, List<Region> stored) {
        this.revision = revision;
        this.nextSeq = Math.max(nextSeq, 1);
        for (Region r : stored) {
            regions.put(r.id(), r);
            this.nextSeq = Math.max(this.nextSeq, seqOf(r.id()) + 1);
        }
    }

    public long revision() { return revision; }

    public int nextSeq() { return nextSeq; }

    public List<Region> regions() { return List.copyOf(regions.values()); }

    public Optional<Region> region(String id) { return Optional.ofNullable(regions.get(id)); }

    public List<Region> regionsOf(String countryId) {
        return regions.values().stream().filter(r -> r.countryId().equals(countryId)).toList();
    }

    /** The country that owns the block column, if any. Unique because different countries cannot overlap. */
    public Optional<String> countryAt(String dimension, int x, int z) {
        for (Region r : regions.values()) {
            if (r.contains(dimension, x, z)) return Optional.of(r.countryId());
        }
        return Optional.empty();
    }

    public Outcome applyBatch(List<Edit> edits, long expectedRevision, Predicate<String> countryExists) {
        if (expectedRevision != revision) {
            return Outcome.reject(Rejection.STALE_REVISION, -1, "map is at revision " + revision + ", edit was made against " + expectedRevision, revision);
        }
        if (edits.isEmpty()) return Outcome.reject(Rejection.EMPTY_BATCH, -1, "nothing to apply", revision);
        if (edits.size() > MAX_BATCH) return Outcome.reject(Rejection.TOO_MANY_EDITS, -1, edits.size() + " edits, at most " + MAX_BATCH, revision);

        Map<String, Region> work = new LinkedHashMap<>(regions);
        List<Region> added = new ArrayList<>();
        List<Region> changed = new ArrayList<>();
        List<Region> removed = new ArrayList<>();
        int seq = nextSeq;

        for (int i = 0; i < edits.size(); i++) {
            Edit e = edits.get(i);
            if (e instanceof Edit.Add a) {
                if (!countryExists.test(a.countryId())) return Outcome.reject(Rejection.UNKNOWN_COUNTRY, i, a.countryId(), revision);
                Rejection bad = checkGeometry(a.dimension(), a.rect());
                if (bad != null) return Outcome.reject(bad, i, describe(a.rect()), revision);
                if (work.size() >= MAX_REGIONS) return Outcome.reject(Rejection.BAD_SIZE, i, "too many regions", revision);
                Region r = new Region("r" + seq++, a.countryId(), a.dimension(), a.rect());
                Region clash = conflict(work, r);
                if (clash != null) return Outcome.reject(Rejection.OVERLAPS_OTHER_COUNTRY, i, clash.id() + " (" + clash.countryId() + ")", revision);
                work.put(r.id(), r);
                added.add(r);
            } else if (e instanceof Edit.Reshape s) {
                Region old = work.get(s.regionId());
                if (old == null) return Outcome.reject(Rejection.UNKNOWN_REGION, i, s.regionId(), revision);
                Rejection bad = checkGeometry(old.dimension(), s.rect());
                if (bad != null) return Outcome.reject(bad, i, describe(s.rect()), revision);
                Region r = new Region(old.id(), old.countryId(), old.dimension(), s.rect());
                Region clash = conflict(work, r);
                if (clash != null) return Outcome.reject(Rejection.OVERLAPS_OTHER_COUNTRY, i, clash.id() + " (" + clash.countryId() + ")", revision);
                work.put(r.id(), r);
                if (!added.removeIf(x -> x.id().equals(r.id())) ) changed.add(r);
                else added.add(r);
            } else if (e instanceof Edit.Remove rm) {
                Region old = work.remove(rm.regionId());
                if (old == null) return Outcome.reject(Rejection.UNKNOWN_REGION, i, rm.regionId(), revision);
                removed.add(old);
            }
        }

        regions.clear();
        regions.putAll(work);
        nextSeq = seq;
        revision++;
        return new Outcome(null, -1, "", revision, List.copyOf(added), List.copyOf(changed), List.copyOf(removed));
    }

    /**
     * Drop every region of a country (it is being deleted). One revision bump when anything was removed.
     *
     * @return the regions that were removed
     */
    public List<Region> removeCountry(String countryId) {
        List<Region> gone = regionsOf(countryId);
        if (gone.isEmpty()) return List.of();
        gone.forEach(r -> regions.remove(r.id()));
        revision++;
        return gone;
    }

    /**
     * The size/position rules every region must satisfy. Public so the dashboard's draft map validates with exactly the
     * rules the server enforces (one source of truth); the server still re-checks everything.
     *
     * @return null when acceptable
     */
    public static Rejection checkGeometry(String dimension, Rect r) {
        if (dimension == null || dimension.isBlank() || dimension.indexOf(':') < 1) return Rejection.BAD_DIMENSION;
        if (Math.abs((long) r.minX()) > Rect.WORLD_LIMIT || Math.abs((long) r.maxX()) > Rect.WORLD_LIMIT
                || Math.abs((long) r.minZ()) > Rect.WORLD_LIMIT || Math.abs((long) r.maxZ()) > Rect.WORLD_LIMIT) return Rejection.OUT_OF_WORLD;
        if (r.width() < MIN_SPAN || r.depth() < MIN_SPAN || r.width() > MAX_SPAN || r.depth() > MAX_SPAN) return Rejection.BAD_SIZE;
        return null;
    }

    private static Region conflict(Map<String, Region> all, Region candidate) {
        return findConflict(all.values(), candidate);
    }

    /** The region that stops {@code candidate} existing (another country's land it would overlap), or null. */
    public static Region findConflict(java.util.Collection<Region> all, Region candidate) {
        for (Region o : all) {
            if (o.id().equals(candidate.id())) continue;
            if (!o.countryId().equals(candidate.countryId()) && o.dimension().equals(candidate.dimension()) && o.rect().overlaps(candidate.rect())) return o;
        }
        return null;
    }

    private static String describe(Rect r) {
        return r.width() + "x" + r.depth() + " at " + r.minX() + "," + r.minZ();
    }

    private static int seqOf(String id) {
        if (id.length() > 1 && id.charAt(0) == 'r') {
            try { return Integer.parseInt(id.substring(1)); } catch (NumberFormatException ignored) { /* foreign id: fine */ }
        }
        return 0;
    }

    /** Read-only view for rendering/snapshots. */
    public Map<String, Region> asMap() { return Collections.unmodifiableMap(regions); }
}
