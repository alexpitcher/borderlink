package io.github.alexpitcher.borderlink.core.board;

import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Which platforms a board serves and which trains it lists. Pure rules, no game types. */
public final class BoardRules {

    public static final int REACH = 160, MAX_STOPS = 12, MAX_NAME = 64;

    public record Plat(long id, String name, String station, long stationId, int x, int y, int z) {}

    /** One stop of a route, in order. */
    public record Stop(long platformId, String station) {}

    /** One train as the source lists it; {@code deviation} is live minus timetable. */
    public record Train(long platformId, long routeId, long arrival, long departure, long deviation, boolean realtime, boolean terminating,
                        String destination, String routeName, String routeNumber, int colour) {
        public ServiceKey key() { return new ServiceKey(platformId, routeId, arrival - deviation); }
    }

    /** A service its operator has confirmed as held back or cancelled, with the timetable's own times for this platform. {@code ended}: released, until the source lists it again. */
    public record Confirmed(Train train, boolean held, boolean ended) {
        public Confirmed(Train train, boolean held) { this(train, held, false); }
    }

    /** A held or cancelled service gives way to running ones this long after its time, when a board has no room for both. */
    static final long YIELD_MS = 120_000;

    private BoardRules() {}

    /** The platform nearest to the board within {@link #REACH} blocks, or null. */
    public static Plat nearest(Collection<Plat> all, int x, int y, int z) {
        Plat best = null;
        double bestD = (double) REACH * REACH;
        for (Plat p : all) {
            double dx = p.x - x, dy = p.y - y, dz = p.z - z, d = dx * dx + dy * dy + dz * dz;
            if (d < bestD || d == bestD && best != null && p.id < best.id) { best = p; bestD = d; }
        }
        return best;
    }

    /** Every platform of that platform's station (by id: two stations may share a name), in platform-name order; only itself when it has no station. */
    public static List<Plat> stationOf(Collection<Plat> all, Plat one) {
        List<Plat> out = new ArrayList<>();
        for (Plat p : all) if (p.id == one.id || one.stationId != 0 && p.stationId == one.stationId) out.add(p);
        out.sort(Comparator.comparing((Plat p) -> p.name.length()).thenComparing(Plat::name).thenComparing(Plat::id));
        return out;
    }

    /** The choice after {@code current} when an installer clicks through the platforms: automatic (0), then each platform, then automatic again. */
    public static long nextPlatform(List<Plat> station, long current) {
        if (station.isEmpty()) return 0;
        if (current == 0) return station.get(0).id;
        for (int i = 0; i + 1 < station.size(); i++) if (station.get(i).id == current) return station.get(i + 1).id;
        return 0;
    }

    public static List<BoardRow> rows(BoardStyle style, List<Plat> platforms, List<Train> trains, Map<Long, List<Stop>> routes, List<Cancellation> cancelled, long now) {
        return rows(style, platforms, trains, routes, cancelled, List.of(), now);
    }

    /** @param confirmed what the railway's operator has confirmed; it replaces the same service (same platform, route and timetable time) from the other lists */
    public static List<BoardRow> rows(BoardStyle style, List<Plat> platforms, List<Train> trains, Map<Long, List<Stop>> routes, List<Cancellation> cancelled,
                                      List<Confirmed> confirmed, long now) {
        Map<Long, Plat> byId = new HashMap<>();
        for (Plat p : platforms) byId.put(p.id, p);
        List<Train> listed = new ArrayList<>();
        List<ServiceKey> keys = new ArrayList<>();
        for (Train t : trains) if (byId.containsKey(t.platformId) && !confirmed(confirmed, t.key())) { listed.add(t); keys.add(t.key()); }
        List<Cancellation> records = new ArrayList<>();
        for (Cancellation c : cancelled) if (byId.containsKey(c.key().platformId()) && !confirmed(confirmed, c.key())) records.add(c);
        int[] own = CancellationBook.assign(records, keys);
        Set<Integer> off = new LinkedHashSet<>();
        for (int i : own) if (i >= 0) off.add(i);

        List<BoardRow> out = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            Train t = listed.get(i);
            add(out, style, t, byId.get(t.platformId), routes.getOrDefault(t.routeId, List.of()), off.contains(i), false, now);
        }
        for (int r = 0; r < own.length; r++) {                       // cancelled, and no longer listed by the source: drawn from the operator's record
            if (own[r] >= 0) continue;
            Cancellation c = records.get(r);
            Train t = new Train(c.key().platformId(), c.key().routeId(), c.key().scheduledMs(), c.key().scheduledMs(), 0, false, c.info().terminating(),
                    c.destination(), c.info().routeName(), c.info().routeNumber(), c.info().colour());
            add(out, style, t, byId.get(t.platformId), routes.getOrDefault(t.routeId, List.of()), true, false, now);
        }
        for (Confirmed c : confirmed) {
            Plat p = byId.get(c.train.platformId);
            if (c.ended && keys.stream().anyMatch(k -> k.sameService(c.train.key(), 1_000))) continue;
            if (p != null) add(out, style, c.train, p, routes.getOrDefault(c.train.routeId, List.of()), !c.held, c.held, now);
        }
        out.sort(Comparator.comparingLong(BoardRow::scheduled).thenComparing(BoardRow::platform).thenComparing(BoardRow::place));
        for (int i = 0; out.size() > style.maxRows && i < out.size(); ) {
            BoardRow r = out.get(i);
            if ((r.cancelled() || r.held()) && r.scheduled() < now - YIELD_MS) out.remove(i); else i++;
        }
        return List.copyOf(out.subList(0, Math.min(style.maxRows, out.size())));
    }

    private static boolean confirmed(List<Confirmed> confirmed, ServiceKey k) {
        for (Confirmed c : confirmed) if (!c.ended && c.train.key().sameService(k, 1_000)) return true;
        return false;
    }

    private static void add(List<BoardRow> out, BoardStyle style, Train t, Plat p, List<Stop> route, boolean cancelled, boolean held, long now) {
        if (!style.arrivals && t.terminating) return;                 // a train that ends here does not depart
        int at = visit(route, t.platformId, t.terminating, style.arrivals);
        List<String> stops = new ArrayList<>();
        if (at >= 0) for (Stop s : style.arrivals ? route.subList(0, at) : route.subList(at + 1, route.size())) stops.add(clip(s.station));
        if (style.arrivals && stops.isEmpty()) return;                // it starts here (or its origin is unknown): not an arrival we can name
        String place = style.arrivals ? stops.get(0) : t.destination;
        while (stops.size() > MAX_STOPS) stops.remove(style.arrivals ? 1 : stops.size() - 2);     // the end of the line always stays
        long time = style.arrivals ? t.arrival : t.departure;
        BoardRow row = new BoardRow(second(time - t.deviation), coarse(time), coarse(t.arrival), coarse(t.departure), t.realtime, cancelled,
                clip(place), clip(t.routeNumber), clip(t.routeName), t.colour & 0xFFFFFF, clip(p.name), stops, held);
        if (row.listed(now)) out.add(row);
    }

    /**
     * Where on its route the train is when it calls here, or -1. A circular route may call at one platform several times and the source does not say which call
     * this is: then the choice is the one that lists only stops certain in every case (the last call for what is ahead, the first for what is behind).
     */
    static int visit(List<Stop> route, long platform, boolean terminating, boolean behind) {
        int at = -1;
        for (int i = 0; i < route.size() - (terminating ? 0 : 1); i++) if (route.get(i).platformId == platform) { at = i; if (behind && !terminating) break; }
        return at;
    }

    /** Live predictions move by milliseconds with every answer; rounding them keeps an unchanged board from being sent again. */
    private static long coarse(long ms) { return Math.round(ms / 5000.0) * 5000; }

    private static long second(long ms) { return Math.round(ms / 1000.0) * 1000; }

    private static String clip(String s) { return s == null ? "" : s.length() > MAX_NAME ? s.substring(0, MAX_NAME) : s; }

    /** A platform's own label: builders often write the word as well ("Platform 4", "Voie 2"), and every board already prints it. */
    public static String track(String raw, int turn) {
        String n = name(raw, turn), cut = n.replaceFirst("(?iu)^(platform|plat\\.?|voie|quai|gleis|bahnsteig|track)\\s+(?=\\S)", "");
        return cut.strip();
    }

    /** One language of an MTR name ("Paris Nord|Paris North||note"): the {@code turn}-th, wrapping round, without the note. */
    public static String name(String raw, int turn) {
        int note = raw.indexOf("||");
        String[] parts = (note >= 0 ? raw.substring(0, note) : raw).split("\\|");
        List<String> named = new ArrayList<>();
        for (String s : parts) if (!s.isBlank()) named.add(s.strip());
        return named.isEmpty() ? "" : named.get(Math.floorMod(turn, named.size()));
    }
}
