package io.github.alexpitcher.borderlink.core.dashboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Combines the network near the player (what MTR streams to the client) with distant tiles. Nothing is drawn twice: a
 * station or route that both describe is taken from the nearby data (MTR's own, fresher and complete there), and a rail
 * is dropped when an identical one is already present.
 */
public final class TransitMerge {

    private TransitMerge() {}

    public static TransitMap merge(TransitMap nearby, Collection<TransitMap> tiles, long revision) {
        Map<Long, TransitMap.Station> stations = new LinkedHashMap<>();
        Map<Long, TransitMap.Route> routes = new LinkedHashMap<>();
        List<TransitMap.Rail> rails = new ArrayList<>(nearby.rails());
        Set<Long> seen = new HashSet<>();
        for (TransitMap.Rail r : rails) seen.add(railKey(r));
        for (TransitMap.Station s : nearby.stations()) stations.put(s.id(), s);
        for (TransitMap.Route r : nearby.routes()) routes.put(r.id(), r);
        for (TransitMap t : tiles) {
            for (TransitMap.Station s : t.stations()) stations.putIfAbsent(s.id(), s);
            for (TransitMap.Route r : t.routes()) {
                TransitMap.Route have = routes.get(r.id());
                // a tile can know a route's stops that the nearby data does not: keep whichever has more of the route drawn
                if (have == null || r.path().size() > have.path().size()) routes.put(r.id(), r);
            }
            for (TransitMap.Rail r : t.rails()) if (seen.add(railKey(r))) rails.add(r);
        }
        return new TransitMap(revision, new ArrayList<>(stations.values()), new ArrayList<>(routes.values()), rails);
    }

    static long railKey(TransitMap.Rail r) {
        var l = r.line();
        long h = r.kind().ordinal() * 31L + l.size();
        if (l.size() == 0) return h;
        h = h * 1_000_003L + Math.round(l.x(0) * 2);
        h = h * 1_000_003L + Math.round(l.z(0) * 2);
        h = h * 1_000_003L + Math.round(l.x(l.size() - 1) * 2);
        h = h * 1_000_003L + Math.round(l.z(l.size() - 1) * 2);
        return h;
    }
}
