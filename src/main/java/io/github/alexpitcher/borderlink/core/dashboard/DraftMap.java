package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.Rejection;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The editor's working copy of the territory map: the regions as the server last reported them, plus the admin's unsaved
 * changes. Nothing here reaches the server until Save; Cancel simply drops it (so the original state is preserved).
 *
 * <p>Validation uses the server's own rules ({@link TerritoryRegistry#checkGeometry}, {@link TerritoryRegistry#findConflict})
 * so what the preview shows as invalid is what the server would refuse. The server still re-checks everything and is the
 * only authority; this class exists so the admin sees a problem while dragging rather than after pressing Save.
 */
public final class DraftMap {

    /** One region as the admin currently sees it. {@code original} is null for a region that is not saved yet. */
    public record Item(String id, String countryId, String dimension, Rect rect, Rect original) {
        public boolean isNew() { return original == null; }
        public boolean changed() { return original == null || !original.equals(rect); }
    }

    /** Why a change is not acceptable, in the server's own terms. */
    public record Problem(Rejection rejection, String detail) {}

    /** The edits to send on Save, in an order the server will accept, or the reason there is none. */
    public record Plan(List<Edit> edits, Problem problem) {
        public boolean ok() { return problem == null; }
    }

    /** What a conflict is about; the editor words each one for the admin. */
    public enum ConflictKind {
        /** I reshaped a region that someone else also changed. */
        BOTH_CHANGED,
        /** I reshaped a region that someone else removed. */
        THEY_REMOVED,
        /** I removed a region that someone else changed. */
        I_REMOVED,
        /** My change (a reshape, or a new region) would now overlap another country's land. */
        BLOCKED
    }

    /**
     * A change of mine that could not be carried over untouched after the server's map moved on. It stays on the list until
     * the admin chooses: {@link #keepMine} tries to apply it on top of the new map, {@link #useTheirs} drops it.
     *
     * @param mine   my rectangle, or null when my change was a removal
     * @param theirs the server's rectangle for that region now, or null when it is gone (or never existed: a new region)
     */
    public record Conflict(String id, ConflictKind kind, String regionId, String countryId, String dimension, Rect mine, Rect theirs, boolean isNew) {}

    private final List<Conflict> conflicts = new ArrayList<>();
    private int conflictSeq;
    private long revision;
    private final Map<String, Region> base = new LinkedHashMap<>();   // as the server has it
    private final Map<String, Item> items = new LinkedHashMap<>();    // as the admin sees it (includes new ones)
    private int nextTemp = 1;

    public DraftMap(long revision, List<Region> regions) {
        reset(revision, regions);
    }

    public long baseRevision() { return revision; }

    public List<Item> items() { return List.copyOf(items.values()); }

    public Optional<Item> item(String id) { return Optional.ofNullable(items.get(id)); }

    /** Drop every unsaved change and start from the server's state (Cancel, or after a successful Save). */
    public void reset(long revision, List<Region> regions) {
        this.revision = revision;
        conflicts.clear();
        base.clear();
        items.clear();
        for (Region r : regions) {
            base.put(r.id(), r);
            items.put(r.id(), new Item(r.id(), r.countryId(), r.dimension(), r.rect(), r.rect()));
        }
    }

    public void discard() { reset(revision, List.copyOf(base.values())); }

    /** Number of regions that would change on Save (added + moved/resized + removed). */
    public int pendingCount() {
        int n = 0;
        for (Item i : items.values()) if (i.changed()) n++;
        for (String id : base.keySet()) if (!items.containsKey(id)) n++;
        return n;
    }

    public boolean dirty() { return pendingCount() > 0; }

    /**
     * Can {@code rect} be this region's (or, with a null id, a new region's) territory right now? Empty = yes.
     */
    public Optional<Problem> check(String id, String countryId, String dimension, Rect rect) {
        Rejection bad = TerritoryRegistry.checkGeometry(dimension, rect);
        if (bad != null) return Optional.of(new Problem(bad, describe(rect)));
        Region candidate = new Region(id == null ? "candidate" : id, countryId, dimension, rect);
        List<Region> others = new ArrayList<>();
        for (Item i : items.values()) others.add(new Region(i.id(), i.countryId(), i.dimension(), i.rect()));
        Region clash = TerritoryRegistry.findConflict(others, candidate);
        if (clash != null) return Optional.of(new Problem(Rejection.OVERLAPS_OTHER_COUNTRY, clash.id() + " (" + clash.countryId() + ")"));
        return Optional.empty();
    }

    /** Start a region. Returns its temporary id, or empty with the reason in {@code problem}. */
    public Optional<String> add(String countryId, String dimension, Rect rect) {
        if (check(null, countryId, dimension, rect).isPresent()) return Optional.empty();
        String id = "new" + nextTemp++;
        items.put(id, new Item(id, countryId, dimension, rect, null));
        return Optional.of(id);
    }

    public boolean reshape(String id, Rect rect) {
        Item i = items.get(id);
        if (i == null || check(id, i.countryId(), i.dimension(), rect).isPresent()) return false;
        items.put(id, new Item(id, i.countryId(), i.dimension(), rect, i.original()));
        return true;
    }

    public boolean remove(String id) {
        return items.remove(id) != null;
    }

    /**
     * The batch to send on Save. Removals first, then moves/resizes, then additions. A move that is blocked only by another
     * move that has not happened yet is retried after it, so a valid final map is never rejected for its intermediate states.
     */
    public Plan plan(Predicate<String> countryExists) {
        List<Edit> pending = new ArrayList<>();
        for (String id : base.keySet()) if (!items.containsKey(id)) pending.add(new Edit.Remove(id));
        List<Edit> moves = new ArrayList<>();
        for (Item i : items.values()) if (!i.isNew() && i.changed()) moves.add(new Edit.Reshape(i.id(), i.rect()));
        List<Edit> adds = new ArrayList<>();
        for (Item i : items.values()) if (i.isNew()) adds.add(new Edit.Add(i.countryId(), i.dimension(), i.rect()));
        if (pending.size() + moves.size() + adds.size() == 0) return new Plan(List.of(), new Problem(Rejection.EMPTY_BATCH, "nothing to save"));
        if (pending.size() + moves.size() + adds.size() > TerritoryRegistry.MAX_BATCH) {
            return new Plan(List.of(), new Problem(Rejection.TOO_MANY_EDITS, String.valueOf(pending.size() + moves.size() + adds.size())));
        }

        TerritoryRegistry sim = new TerritoryRegistry(revision, 1, List.copyOf(base.values()));
        List<Edit> ordered = new ArrayList<>();
        for (Edit e : pending) {
            var o = sim.applyBatch(List.of(e), sim.revision(), countryExists);
            if (!o.ok()) return new Plan(List.of(), new Problem(o.rejection(), o.detail()));
            ordered.add(e);
        }
        Problem lastBlocked = null;
        while (!moves.isEmpty()) {
            boolean progressed = false;
            for (int k = 0; k < moves.size(); ) {
                var o = sim.applyBatch(List.of(moves.get(k)), sim.revision(), countryExists);
                if (o.ok()) {
                    ordered.add(moves.remove(k));
                    progressed = true;
                } else {
                    lastBlocked = new Problem(o.rejection(), o.detail());
                    k++;
                }
            }
            if (!progressed) return new Plan(List.of(), lastBlocked);
        }
        for (Edit e : adds) {
            var o = sim.applyBatch(List.of(e), sim.revision(), countryExists);
            if (!o.ok()) return new Plan(List.of(), new Problem(o.rejection(), o.detail()));
            ordered.add(e);
        }
        return new Plan(List.copyOf(ordered), null);
    }

    /** Changes of mine that need a decision after the last {@link #rebase}, oldest first. */
    public List<Conflict> conflicts() { return List.copyOf(conflicts); }

    /**
     * The server's map moved on (someone else saved, or a Save was refused as stale). Adopt the new state and keep this
     * admin's unsaved changes where they still make sense. A change that cannot be carried over untouched (its region was
     * changed or removed by someone else, or it would now overlap another country) becomes a {@link Conflict} for the admin
     * to resolve; nothing the admin drew is silently lost. Returns how many changes became conflicts.
     */
    public int rebase(long newRevision, List<Region> regions) {
        Map<String, Item> mine = new LinkedHashMap<>(items);
        Map<String, Region> oldBase = new LinkedHashMap<>(base);
        List<Conflict> carried = new ArrayList<>(conflicts);
        reset(newRevision, regions);
        int made = 0;
        for (Conflict c : carried) {
            // an earlier unresolved conflict stays unresolved, judged against the newest map
            Region now = c.regionId().isEmpty() ? null : base.get(c.regionId());
            Rect theirs = now == null ? null : now.rect();
            if (!c.isNew() && c.mine() != null && now != null && now.rect().equals(c.mine())) continue;     // they ended up where I wanted
            conflicts.add(new Conflict(c.id(), c.kind(), c.regionId(), c.countryId(), c.dimension(), c.mine(), theirs, c.isNew()));
        }
        for (Item i : mine.values()) {
            if (!i.changed()) continue;
            if (i.isNew()) {
                if (add(i.countryId(), i.dimension(), i.rect()).isEmpty()) { conflict(ConflictKind.BLOCKED, "", i, i.rect(), null, true); made++; }
                continue;
            }
            Region now = base.get(i.id());
            Region before = oldBase.get(i.id());
            if (now == null) { conflict(ConflictKind.THEY_REMOVED, i.id(), i, i.rect(), null, false); made++; }
            else if (before == null || !now.equals(before)) {
                if (now.rect().equals(i.rect())) continue;               // we agree
                conflict(ConflictKind.BOTH_CHANGED, i.id(), i, i.rect(), now.rect(), false);
                made++;
            } else if (!reshape(i.id(), i.rect())) { conflict(ConflictKind.BLOCKED, i.id(), i, i.rect(), now.rect(), false); made++; }
        }
        for (String id : oldBase.keySet()) {
            if (!mine.containsKey(id) && base.containsKey(id)) {                          // I had removed it
                if (oldBase.get(id).equals(base.get(id))) items.remove(id);
                else {
                    Region now = base.get(id);
                    conflicts.add(new Conflict("c" + (++conflictSeq), ConflictKind.I_REMOVED, id, now.countryId(), now.dimension(), null, now.rect(), false));
                    made++;
                }
            }
        }
        return made;
    }

    private void conflict(ConflictKind kind, String regionId, Item i, Rect mine, Rect theirs, boolean isNew) {
        conflicts.add(new Conflict("c" + (++conflictSeq), kind, regionId, i.countryId(), i.dimension(), mine, theirs, isNew));
    }

    /**
     * Apply my side of a conflict on top of the current map. Returns what is still wrong when it cannot be applied (the
     * conflict then stays on the list), or empty when it was applied and the conflict is closed.
     */
    public Optional<Problem> keepMine(String conflictId) {
        Conflict c = findConflict(conflictId);
        if (c == null) return Optional.empty();
        if (c.kind() == ConflictKind.I_REMOVED) {
            if (!items.containsKey(c.regionId())) { conflicts.remove(c); return Optional.empty(); }
            items.remove(c.regionId());
        } else if (c.isNew() || c.kind() == ConflictKind.THEY_REMOVED) {
            Optional<Problem> bad = check(null, c.countryId(), c.dimension(), c.mine());
            if (bad.isPresent()) return bad;
            add(c.countryId(), c.dimension(), c.mine());
        } else {
            Optional<Problem> bad = check(c.regionId(), c.countryId(), c.dimension(), c.mine());
            if (bad.isPresent()) return bad;
            reshape(c.regionId(), c.mine());
        }
        conflicts.remove(c);
        return Optional.empty();
    }

    /** Close a conflict in favour of what the server has. */
    public void useTheirs(String conflictId) {
        Conflict c = findConflict(conflictId);
        if (c != null) conflicts.remove(c);
    }

    private Conflict findConflict(String id) {
        for (Conflict c : conflicts) if (c.id().equals(id)) return c;
        return null;
    }

    private static String describe(Rect r) {
        return r.width() + "x" + r.depth() + " at " + r.minX() + "," + r.minZ();
    }
}
