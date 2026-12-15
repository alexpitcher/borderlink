package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The authoritative register of border events. Pure and bounded; the world adapter feeds it, the BMS service reads it.
 *
 * <ul>
 *   <li><b>Idempotent:</b> an event id is accepted once, and a transaction yields at most one event, however often a gate retries
 *       after a restart.</li>
 *   <li><b>Newest last</b> in storage (append order); every read returns newest first.</li>
 *   <li><b>Scoped:</b> every read takes a {@link Scope}; records outside it are invisible, also to counts and statistics, so totals
 *       cannot leak how much exists elsewhere.</li>
 *   <li><b>Bounded retention:</b> by record count and by age; records without a known time never expire by age.</li>
 * </ul>
 */
public final class BorderLedger {

    /** @param maxRecords 0 = unlimited; @param maxAgeMillis 0 = unlimited */
    public record Retention(int maxRecords, long maxAgeMillis) {
        public static final Retention UNLIMITED = new Retention(0, 0);
        public Retention { if (maxRecords < 0 || maxAgeMillis < 0) throw new IllegalArgumentException("retention must be >= 0"); }
    }

    private static final long DAY = 86_400_000L;

    private final LinkedList<BorderEvent> events = new LinkedList<>();
    private final Set<UUID> ids = new HashSet<>();
    private final Set<UUID> acknowledged = new HashSet<>();
    private final Set<UUID> txIds = new HashSet<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    /** Load without notifying (storage). Duplicates are skipped. */
    public static BorderLedger of(Collection<BorderEvent> initial) {
        BorderLedger l = new BorderLedger();
        for (BorderEvent e : initial) l.accept(e);
        return l;
    }

    private boolean accept(BorderEvent e) {
        if (ids.contains(e.id()) || (e.txId() != null && txIds.contains(e.txId()))) return false;
        ids.add(e.id());
        if (e.txId() != null) txIds.add(e.txId());
        events.add(e);
        return true;
    }

    /** @return false when this event (or this transaction) was already recorded. */
    public boolean add(BorderEvent e, Retention retention, long nowMillis) {
        if (!accept(e)) return false;
        prune(retention, nowMillis);
        onChange.run();
        return true;
    }

    public boolean hasTransaction(UUID txId) { return txIds.contains(txId); }

    public int size() { return events.size(); }

    /** Every event, oldest first. For persistence and tests only; the BMS never ships this to a client. */
    public List<BorderEvent> all() { return Collections.unmodifiableList(new ArrayList<>(events)); }

    public int prune(Retention r, long nowMillis) {
        int removed = 0;
        if (r.maxAgeMillis() > 0) {
            for (Iterator<BorderEvent> it = events.iterator(); it.hasNext(); ) {
                BorderEvent e = it.next();
                if (e.hasTime() && nowMillis - e.epochMillisUtc() > r.maxAgeMillis()) { forget(e); it.remove(); removed++; }
            }
        }
        if (r.maxRecords() > 0) while (events.size() > r.maxRecords()) { forget(events.removeFirst()); removed++; }
        if (removed > 0) onChange.run();
        return removed;
    }

    private void forget(BorderEvent e) {
        acknowledged.remove(e.id());
        ids.remove(e.id());
        if (e.txId() != null) txIds.remove(e.txId());
    }

    /** Erase everything recorded about one player (a privacy tool for operators). */
    public int removePlayer(UUID playerId) {
        int removed = 0;
        for (Iterator<BorderEvent> it = events.iterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (e.playerId().equals(playerId)) { forget(e); it.remove(); removed++; }
        }
        if (removed > 0) onChange.run();
        return removed;
    }

    // ------------------------------------------------------------------ reads (all scoped)

    public Page<BorderEvent> query(Scope scope, EventQuery q) {
        return query(scope, q, event -> true);
    }

    public boolean acknowledged(UUID id) { return acknowledged.contains(id); }
    public Set<UUID> acknowledgements() { return Set.copyOf(acknowledged); }

    public boolean acknowledge(UUID id) {
        if (!ids.contains(id) || !acknowledged.add(id)) return false;
        onChange.run();
        return true;
    }

    public Page<BorderEvent> query(Scope scope, EventQuery q, java.util.function.Predicate<BorderEvent> include) {
        List<BorderEvent> rows = new ArrayList<>();
        int total = 0;
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (!scope.allows(e) || !q.matches(e) || !include.test(e)) continue;
            if (total >= q.offset() && rows.size() < q.limit()) rows.add(e);
            total++;
        }
        return new Page<>(rows, total, q.offset());
    }

    /** Every match, newest first, up to {@code max}: for export. */
    public List<BorderEvent> matching(Scope scope, EventQuery q, int max) {
        List<BorderEvent> rows = new ArrayList<>();
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext() && rows.size() < max; ) {
            BorderEvent e = it.next();
            if (scope.allows(e) && q.matches(e)) rows.add(e);
        }
        return rows;
    }

    public java.util.Optional<BorderEvent> get(Scope scope, UUID id) {
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (e.id().equals(id)) return scope.allows(e) ? java.util.Optional.of(e) : java.util.Optional.empty();
        }
        return java.util.Optional.empty();
    }

    /**
     * The visitor register: for each (authority, person) the <em>last observed successful</em> clearance, entry or departure, newest
     * first. It is what that authority last did about the person, not where they are: BorderLink does not track location, and a
     * later refusal or interrupted attempt does not change the status (it stays visible in the refusal / interrupted registers).
     * The status is derived from the scope-visible history first; search, country and date filters are applied to the derived
     * status afterwards, so a filter can hide a visitor but never make an older event look current. Records imported without a
     * known direction are not classified, and records pruned by retention are simply absent.
     */
    public Page<BorderEvent> visitors(Scope scope, EventQuery q) {
        Map<String, BorderEvent> last = new LinkedHashMap<>();
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (e.outcome() != Outcome.CLEARED || !e.directionKnown() || !scope.allows(e)) continue;
            last.putIfAbsent(e.authorityCountryId() + "|" + e.playerId(), e);
        }
        EventQuery filter = q.withOutcomes(Set.of());
        List<BorderEvent> all = new ArrayList<>();
        for (BorderEvent e : last.values()) if (filter.matches(e)) all.add(e);
        all.sort(java.util.Comparator.comparingLong((BorderEvent e) -> e.hasTime() ? e.epochMillisUtc() : Long.MIN_VALUE).reversed());
        int from = Math.min(q.offset(), all.size());
        return new Page<>(all.subList(from, Math.min(all.size(), from + q.limit())), all.size(), q.offset());
    }

    // ------------------------------------------------------------------ one person's own records (holder-only)
    //
    // These take the person's id. They are never reachable with an id the client supplied: the caller passes the id of the
    // authenticated player. They show completed clearances only (the stamps and statistics of a passport); refusals, interrupted
    // and abandoned attempts belong to the authority's registers, not to a traveller's passport.

    /** A completed clearance of {@code player} with a known direction, i.e. something a stamp can be made from. */
    private static boolean stampable(BorderEvent e, UUID player) {
        return e.outcome() == Outcome.CLEARED && e.playerId().equals(player) && e.directionKnown();
    }

    /**
     * The person's completed clearances, newest first, one page. {@code only} limits to entries or departures (null = both).
     * Window clamped to {@link EventQuery#MAX_LIMIT}.
     */
    public Page<BorderEvent> stampsOf(UUID player, Clearance only, int offset, int limit) {
        int lim = Math.min(EventQuery.MAX_LIMIT, Math.max(1, limit)), off = Math.max(0, offset);
        List<BorderEvent> rows = new ArrayList<>();
        int total = 0;
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (!stampable(e, player) || (only != null && e.clearance() != only)) continue;
            if (total >= off && rows.size() < lim) rows.add(e);
            total++;
        }
        return new Page<>(rows, total, off);
    }

    /**
     * The person's completed clearances paired into stays (see {@link Stays}), newest first, one page. Only the person's own stampable
     * events are ever read, so nobody else's record can appear, and each event appears in exactly one row.
     */
    public Page<Stays.Stay> staysOf(UUID player, int offset, int limit) {
        int lim = Math.min(EventQuery.MAX_LIMIT, Math.max(1, limit)), off = Math.max(0, offset);
        List<BorderEvent> mine = new ArrayList<>();
        for (BorderEvent e : events) if (stampable(e, player)) mine.add(e);
        List<Stays.Stay> all = Stays.pair(mine);
        int from = Math.min(off, all.size());
        return new Page<>(new ArrayList<>(all.subList(from, Math.min(all.size(), from + lim))), all.size(), off);
    }

    /** One of the person's own completed clearances by id (the receipt of it); empty for anyone else's, a refusal or an unknown id. */
    public java.util.Optional<BorderEvent> receiptOf(UUID player, UUID eventId) {
        for (Iterator<BorderEvent> it = events.descendingIterator(); it.hasNext(); ) {
            BorderEvent e = it.next();
            if (e.id().equals(eventId)) return e.outcome() == Outcome.CLEARED && e.playerId().equals(player) ? java.util.Optional.of(e) : java.util.Optional.empty();
        }
        return java.util.Optional.empty();
    }

    public TravelSummary summaryOf(UUID player) {
        int entries = 0, departures = 0, unclassified = 0, undated = 0;
        long first = BorderEvent.UNKNOWN_TIME, last = BorderEvent.UNKNOWN_TIME;
        Map<String, int[]> visits = new LinkedHashMap<>();
        Map<String, Long> visitLast = new HashMap<>();
        for (BorderEvent e : events) {
            if (e.outcome() != Outcome.CLEARED || !e.playerId().equals(player)) continue;
            if (!e.hasTime()) undated++;
            else {
                first = first == BorderEvent.UNKNOWN_TIME ? e.epochMillisUtc() : Math.min(first, e.epochMillisUtc());
                last = Math.max(last, e.epochMillisUtc());
            }
            if (!e.directionKnown()) { unclassified++; continue; }
            if (e.clearance() == Clearance.DEPARTURE) { departures++; continue; }
            entries++;
            if (!e.toCountryId().isEmpty()) {
                visits.computeIfAbsent(e.toCountryId(), k -> new int[1])[0]++;
                if (e.hasTime()) visitLast.merge(e.toCountryId(), e.epochMillisUtc(), Math::max);
            }
        }
        List<TravelSummary.Visit> visited = new ArrayList<>();
        for (var v : visits.entrySet()) visited.add(new TravelSummary.Visit(v.getKey(), v.getValue()[0], visitLast.getOrDefault(v.getKey(), BorderEvent.UNKNOWN_TIME)));
        visited.sort(java.util.Comparator.comparingLong(TravelSummary.Visit::lastMillis).reversed().thenComparing(TravelSummary.Visit::countryId));
        return new TravelSummary(entries, departures, unclassified, undated, first, last, visited);
    }

    public Stats stats(Scope scope, long nowMillis, int dailyDays) {
        int[] windows = {1, 7, 30};
        int[][] counts = new int[windows.length][4];
        int[][] kinds = new int[windows.length][2];
        List<Set<UUID>> people = new ArrayList<>();
        for (int i = 0; i < windows.length; i++) people.add(new HashSet<>());
        long today = nowMillis - Math.floorMod(nowMillis, DAY);
        int[][] daily = new int[dailyDays][3];
        int undated = 0, total = 0;
        for (BorderEvent e : events) {
            if (!scope.allows(e)) continue;
            total++;
            if (!e.hasTime()) { undated++; continue; }
            long age = nowMillis - e.epochMillisUtc();
            if (age < 0) continue;   // from the future (clock moved back): not counted rather than guessed
            for (int i = 0; i < windows.length; i++) {
                if (age < windows[i] * DAY) {
                    counts[i][e.outcome().ordinal()]++;
                    if (e.outcome() == Outcome.CLEARED && e.directionKnown()) kinds[i][e.clearance() == Clearance.ENTRY ? 0 : 1]++;
                    people.get(i).add(e.playerId());
                }
            }
            long dayStart = e.epochMillisUtc() - Math.floorMod(e.epochMillisUtc(), DAY);
            int back = (int) ((today - dayStart) / DAY);
            if (back >= 0 && back < dailyDays) daily[dailyDays - 1 - back][e.outcome() == Outcome.CLEARED ? 0 : e.outcome() == Outcome.REFUSED ? 1 : 2]++;
        }
        List<Stats.Period> periods = new ArrayList<>();
        for (int i = 0; i < windows.length; i++) {
            periods.add(new Stats.Period(windows[i], counts[i][Outcome.CLEARED.ordinal()], counts[i][Outcome.REFUSED.ordinal()],
                    counts[i][Outcome.INTERRUPTED.ordinal()], counts[i][Outcome.ABANDONED.ordinal()], kinds[i][0], kinds[i][1], people.get(i).size()));
        }
        List<Stats.Day> days = new ArrayList<>();
        for (int i = 0; i < dailyDays; i++) days.add(new Stats.Day(today - (long) (dailyDays - 1 - i) * DAY, daily[i][0], daily[i][1], daily[i][2]));
        return new Stats(periods, days, undated, total);
    }

    /** Per-checkpoint counts for the monitoring tab: how busy and how often refused, over the last {@code days}. */
    public Map<String, int[]> perCheckpoint(Scope scope, long nowMillis, int days) {
        Map<String, int[]> out = new HashMap<>();
        for (BorderEvent e : events) {
            if (!scope.allows(e) || !e.hasTime() || nowMillis - e.epochMillisUtc() >= days * DAY || nowMillis < e.epochMillisUtc()) continue;
            out.computeIfAbsent(e.checkpointId(), k -> new int[4])[e.outcome().ordinal()]++;
        }
        return out;
    }
}
