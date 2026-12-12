package io.github.alexpitcher.borderlink.compat.mtr;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.compat.TransitSource;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Kind;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Polyline;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.SimplifiedRoutePlatform;
import org.mtr.core.data.Station;
import org.mtr.core.tool.Vector;
import org.mtr.mod.client.MinecraftClientData;

/**
 * Reads Minecraft Transit Railway's client-side network (the same {@code MinecraftClientData} MTR's own dashboard and
 * in-world signs read) into BorderLink's {@link TransitMap}. This is the only class in BorderLink that names MTR types for
 * the map; it is compiled against the pinned 4.0.5 jar and only ever loaded after {@code TransitSources} has checked that
 * MTR 4.x is installed.
 *
 * <p>What MTR sends the client: it streams the stations, platforms, rails and routes within the player's render distance
 * (the same data its in-world displays use). So the layers show the network around the player, plus every route MTR
 * summarises for the whole dimension (route names/colours/stop lists), with route lines drawn where their platforms are
 * loaded. That is MTR's own behaviour, not something this reader can widen.
 *
 * <p>Route lines follow the real track: for each pair of consecutive stops the shortest connected rail path (by rail
 * length) between the two platforms' rails; if the two are not connected in the loaded data the line is drawn straight
 * between the platforms and the route is marked incomplete.
 */
public final class MtrReader implements TransitSource {

    private static final double SAMPLE_STEP = 4.0;
    private static final double SIMPLIFY = 0.6;
    private static final int MAX_NODES_PER_SEARCH = 6000;
    private static final int MAX_TOTAL_NODES = 400_000;

    private final String version;
    private TransitMap last = TransitMap.EMPTY;
    private long lastSignature = Long.MIN_VALUE;
    private String lastDimension = "";

    private MtrReader(String version) { this.version = version; }

    public static TransitSource create(String version) {
        // Touch the classes the reader needs, so a changed MTR fails here (and is reported once) rather than every frame.
        MinecraftClientData.getInstance();
        return new MtrReader(version);
    }

    @Override
    public String label() { return "Minecraft Transit Railway " + version; }

    @Override
    public synchronized TransitMap read(String dimension) {
        try {
            ClientData d = MinecraftClientData.getInstance();
            long sig = signature(d);
            if (sig == lastSignature && dimension.equals(lastDimension)) return last;
            TransitMap built = build(d, dimension, last.revision() + 1);
            lastSignature = sig;
            lastDimension = dimension;
            last = built;
        } catch (RuntimeException e) {
            // MTR mutates its data from its own network handler; a read caught mid-update is retried on the next call.
            Init.LOGGER.debug("MTR data was changing while the map read it; keeping the previous picture", e);
        }
        return last;
    }

    /** A cheap fingerprint of "has anything on the map changed": sizes and ids, not geometry. */
    private static long signature(ClientData d) {
        long h = 17;
        h = h * 31 + d.stations.size();
        h = h * 31 + d.platforms.size();
        h = h * 31 + d.rails.size();
        h = h * 31 + d.simplifiedRoutes.size();
        h = h * 31 + d.routes.size();
        for (Station s : d.stations) h = h * 31 + s.getId() * 7 + s.getColor() + s.getName().hashCode() + s.getMinX() + s.getMaxX() * 3 + s.getMinZ() * 5 + s.getMaxZ() * 11;
        for (SimplifiedRoute r : d.simplifiedRoutes) h = h * 31 + r.getId() + r.getColor() + r.getName().hashCode() + r.getPlatforms().size();
        return h;
    }

    /** Visible for tests: turns a client data set into the map picture (no Minecraft needed). */
    public static TransitMap build(ClientData d, String dimension, long revision) {
        List<TransitMap.Station> stations = new ArrayList<>();
        for (Station s : d.stations) {
            if (!s.isValid()) continue;
            stations.add(new TransitMap.Station(s.getId(), s.getName(), s.getColor() & 0xFFFFFF,
                    new Rect((int) s.getMinX(), (int) s.getMinZ(), (int) s.getMaxX(), (int) s.getMaxZ()), dimension));
        }

        List<TransitMap.Rail> rails = new ArrayList<>();
        for (Rail r : d.rails) {
            if (!r.isValid()) continue;
            Polyline line = sample(r);
            if (line.size() >= 2) rails.add(new TransitMap.Rail(r.isPlatform() ? Kind.PLATFORM : r.isSiding() ? Kind.SIDING : Kind.RAIL, line));
        }

        Graph graph = new Graph(d);
        List<TransitMap.Route> routes = new ArrayList<>();
        int[] budget = {MAX_TOTAL_NODES};
        for (SimplifiedRoute r : d.simplifiedRoutes) routes.add(route(d, graph, r, budget));
        return new TransitMap(revision, stations, routes, rails);
    }

    static Polyline sample(Rail rail) {
        double len = rail.railMath.getLength();
        int n = Math.max(2, (int) Math.ceil(len / SAMPLE_STEP) + 1);
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) {
            Vector v = rail.railMath.getPosition(len * i / (n - 1), false);
            xs[i] = v.x + 0.5;
            zs[i] = v.z + 0.5;
        }
        return new Polyline(xs, zs).simplified(SIMPLIFY);
    }

    private static TransitMap.Route route(ClientData d, Graph graph, SimplifiedRoute r, int[] budget) {
        List<Platform> stops = new ArrayList<>();
        List<Long> stationIds = new ArrayList<>();
        boolean complete = true;
        for (SimplifiedRoutePlatform sp : r.getPlatforms()) {
            Platform p = d.platformIdMap.get(sp.getPlatformId());
            stationIds.add(sp.getStationId());
            if (p == null) complete = false; else stops.add(p);
        }
        List<Polyline> path = new ArrayList<>();
        for (int i = 0; i + 1 < stops.size(); i++) {
            Polyline seg = graph.path(stops.get(i), stops.get(i + 1), budget);
            if (seg == null) {
                complete = false;
                Position a = stops.get(i).getMidPosition(), b = stops.get(i + 1).getMidPosition();
                seg = new Polyline(new double[]{a.getX() + 0.5, b.getX() + 0.5}, new double[]{a.getZ() + 0.5, b.getZ() + 0.5});
            }
            path.add(seg);
        }
        return new TransitMap.Route(r.getId(), r.getName(), r.getColor() & 0xFFFFFF, path, stationIds, complete);
    }

    /** The loaded rail network as a directed graph over rail end points. */
    private static final class Graph {
        private final Map<Position, List<Edge>> out = new HashMap<>();
        private final Map<Long, Polyline> pathCache = new HashMap<>();
        private final Map<Long, List<Position>> nodesOf = new HashMap<>();

        private record Edge(Position to, double length, Rail rail) {}

        Graph(ClientData d) {
            d.positionsToRail.forEach((from, tos) -> {
                List<Edge> edges = new ArrayList<>(tos.size());
                tos.forEach((to, rail) -> edges.add(new Edge(to, rail.railMath.getLength(), rail)));
                out.put(from, edges);
            });
        }

        private List<Position> nodes(Platform p) {
            return nodesOf.computeIfAbsent(p.getId(), id -> {
                List<Position> found = new ArrayList<>(2);
                for (Position pos : out.keySet()) if (p.containsPos(pos)) found.add(pos);
                return found;
            });
        }

        /** Shortest path between two platforms' rails, or null if none is connected within the search limits. */
        Polyline path(Platform a, Platform b, int[] budget) {
            long key = a.getId() * 31 + b.getId();
            if (pathCache.containsKey(key)) return pathCache.get(key);
            Polyline result = search(a, b, budget);
            pathCache.put(key, result);
            return result;
        }

        private Polyline search(Platform a, Platform b, int[] budget) {
            List<Position> starts = nodes(a), goals = nodes(b);
            if (starts.isEmpty() || goals.isEmpty() || budget[0] <= 0) return null;
            Map<Position, Double> dist = new HashMap<>();
            Map<Position, Edge> via = new HashMap<>();
            Map<Position, Position> prev = new HashMap<>();
            record Item(Position at, double d) {}
            PriorityQueue<Item> queue = new PriorityQueue<>((x, y) -> Double.compare(x.d, y.d));
            for (Position s : starts) { dist.put(s, 0.0); queue.add(new Item(s, 0)); }
            Position reached = null;
            int steps = 0;
            while (!queue.isEmpty() && steps < MAX_NODES_PER_SEARCH && budget[0] > 0) {
                Item it = queue.poll();
                if (it.d > dist.getOrDefault(it.at, Double.MAX_VALUE)) continue;
                steps++;
                budget[0]--;
                if (goals.contains(it.at) && !starts.contains(it.at)) { reached = it.at; break; }
                for (Edge e : out.getOrDefault(it.at, List.of())) {
                    double nd = it.d + e.length;
                    if (nd < dist.getOrDefault(e.to, Double.MAX_VALUE)) {
                        dist.put(e.to, nd);
                        via.put(e.to, e);
                        prev.put(e.to, it.at);
                        queue.add(new Item(e.to, nd));
                    }
                }
            }
            if (reached == null) return null;
            List<Rail> chain = new ArrayList<>();
            for (Position at = reached; via.containsKey(at); at = prev.get(at)) chain.add(0, via.get(at).rail);
            List<double[]> pts = new ArrayList<>();
            Position am = a.getMidPosition(), bm = b.getMidPosition();
            pts.add(new double[]{am.getX() + 0.5, am.getZ() + 0.5});
            for (Rail r : chain) {
                Polyline s = sample(r);
                for (int i = 0; i < s.size(); i++) pts.add(new double[]{s.x(i), s.z(i)});
            }
            pts.add(new double[]{bm.getX() + 0.5, bm.getZ() + 0.5});
            double[] xs = new double[pts.size()], zs = new double[pts.size()];
            for (int i = 0; i < xs.length; i++) { xs[i] = pts.get(i)[0]; zs[i] = pts.get(i)[1]; }
            return new Polyline(xs, zs).simplified(SIMPLIFY);
        }
    }
}
