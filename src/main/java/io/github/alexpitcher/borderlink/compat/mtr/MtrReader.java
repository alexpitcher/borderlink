package io.github.alexpitcher.borderlink.compat.mtr;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.compat.TransitSource;
import io.github.alexpitcher.borderlink.core.dashboard.Fingerprint;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Accuracy;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Kind;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Polyline;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Depot;
import org.mtr.core.data.PathData;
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
 * <p>Route lines, from most to least trustworthy ({@link Accuracy}): the rails of the path MTR generated for the depot that
 * runs the route (EXACT, when MTR provides it); else the shortest connected track between consecutive stops with sidings
 * excluded (INFERRED, which at a junction may not be the branch the real service takes); else a straight line between the
 * platforms (APPROXIMATE). Nothing is drawn as more certain than it is.
 */
public final class MtrReader implements TransitSource {

    private static final double SAMPLE_STEP = 4.0;
    private static final double SIMPLIFY = 0.6;
    private static final int MAX_NODES_PER_SEARCH = 6000;
    private static final int MAX_TOTAL_NODES = 400_000;

    private final String version;
    private TransitMap last = TransitMap.EMPTY;
    private Fingerprint.Digest lastSignature;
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
            Fingerprint.Digest sig = signature(d);
            if (sig.equals(lastSignature) && dimension.equals(lastDimension)) return last;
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

    /**
     * A digest of everything the map shows: station areas and names, every rail's geometry (both ends, the middle and the
     * length, so a moved or reshaped rail changes it even when the count does not), platform positions, each route's colour,
     * name and its stops <em>in order</em>, and the generated path of each depot. 128 bits, order-sensitive, so unrelated
     * changes cannot cancel out the way a sum of sizes and ids could.
     */
    static Fingerprint.Digest signature(ClientData d) {
        Fingerprint f = new Fingerprint();
        f.group(d.stations.size());
        for (Station s : d.stations) {
            f.add(s.getId()).add(s.getColor()).add(s.getName()).add(s.getMinX()).add(s.getMinZ()).add(s.getMaxX()).add(s.getMaxZ());
        }
        f.group(d.platforms.size());
        for (Platform p : d.platforms) {
            Position m = p.getMidPosition();
            f.add(p.getId()).add(m.getX()).add(m.getY()).add(m.getZ());
        }
        f.group(d.rails.size());
        for (Rail r : d.rails) addRail(f, r);
        f.group(d.simplifiedRoutes.size());
        for (SimplifiedRoute r : d.simplifiedRoutes) {
            f.add(r.getId()).add(r.getColor()).add(r.getName()).group(r.getPlatforms().size());
            for (SimplifiedRoutePlatform sp : r.getPlatforms()) f.add(sp.getPlatformId()).add(sp.getStationId());
        }
        f.group(d.depots.size());
        for (Depot dep : d.depots) {
            f.add(dep.getId()).group(dep.getRouteIds().size());
            dep.getRouteIds().forEach(id -> f.add(id));
            f.group(dep.getPath().size());
            for (PathData pd : dep.getPath()) addRail(f, pd.getRail());
        }
        return f.digest();
    }

    private static void addRail(Fingerprint f, Rail r) {
        double len = r.railMath.getLength();
        Vector s = r.railMath.getPosition(0, false), m = r.railMath.getPosition(len / 2, false), e = r.railMath.getPosition(len, false);
        f.add(len).add(s.x).add(s.y).add(s.z).add(m.x).add(m.z).add(e.x).add(e.y).add(e.z).add(r.isPlatform()).add(r.isSiding());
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
        boolean allKnown = true;
        for (SimplifiedRoutePlatform sp : r.getPlatforms()) {
            Platform p = d.platformIdMap.get(sp.getPlatformId());
            stationIds.add(sp.getStationId());
            if (p == null) allKnown = false; else stops.add(p);
        }
        List<Polyline> path = new ArrayList<>();
        List<Accuracy> accuracy = new ArrayList<>();
        List<Polyline> exact = allKnown ? exactPath(d, r.getId(), stops) : null;
        for (int i = 0; i + 1 < stops.size(); i++) {
            Polyline seg = exact != null ? exact.get(i) : null;
            Accuracy how = Accuracy.EXACT;
            if (seg == null) {
                seg = graph.path(stops.get(i), stops.get(i + 1), budget);
                how = Accuracy.INFERRED;
            }
            if (seg == null) {
                Position a = stops.get(i).getMidPosition(), b = stops.get(i + 1).getMidPosition();
                seg = new Polyline(new double[]{a.getX() + 0.5, b.getX() + 0.5}, new double[]{a.getZ() + 0.5, b.getZ() + 0.5});
                how = Accuracy.APPROXIMATE;
            }
            path.add(seg);
            accuracy.add(how);
        }
        if (!allKnown) {
            // some stops are not loaded: whatever was drawn between the known ones is not the whole route
            for (int i = 0; i < accuracy.size(); i++) if (accuracy.get(i) == Accuracy.EXACT) accuracy.set(i, Accuracy.INFERRED);
        }
        return new TransitMap.Route(r.getId(), r.getName(), r.getColor() & 0xFFFFFF, path, accuracy, stationIds);
    }

    /**
     * The route's track as MTR itself generated it, if the data has a depot that runs this route and carries its path: the
     * rails a vehicle actually uses, in order, so a junction is followed the way the service goes rather than the way is
     * shortest. Returns one polyline per consecutive pair of stops, or null when the route cannot be matched to a path with
     * certainty: no depot path, a stop that does not appear in order, or rails that do not join up. (Whether MTR sends
     * depot paths to a client is MTR's choice; see ADR 0006. This is what the reader does when they are present.)
     */
    static List<Polyline> exactPath(ClientData d, long routeId, List<Platform> stops) {
        if (stops.size() < 2) return null;
        for (Depot dep : d.depots) {
            if (!dep.getRouteIds().contains(routeId) || dep.getPath().isEmpty()) continue;
            List<PathData> path = dep.getPath();
            int[] at = new int[stops.size()];
            int cursor = 0;
            boolean ok = true;
            for (int k = 0; k < stops.size() && ok; k++) {
                int found = -1;
                for (int i = cursor; i < path.size(); i++) {
                    Rail rail = path.get(i).getRail();
                    if (rail.isPlatform() && stops.get(k).containsPos(new Position(rail.railMath.getPosition(0, false)))) { found = i; break; }
                }
                if (found < 0) ok = false; else { at[k] = found; cursor = found + 1; }
            }
            if (!ok) continue;
            List<Polyline> out = new ArrayList<>();
            for (int k = 0; k + 1 < stops.size() && ok; k++) {
                List<double[]> pts = new ArrayList<>();
                Position start = stops.get(k).getMidPosition(), end = stops.get(k + 1).getMidPosition();
                pts.add(new double[]{start.getX() + 0.5, start.getZ() + 0.5});
                PathData previous = null;
                for (int i = at[k]; i <= at[k + 1]; i++) {
                    PathData pd = path.get(i);
                    if (previous != null && !previous.getOrderedPosition2().equals(pd.getOrderedPosition1())) { ok = false; break; }
                    Polyline s = sample(pd.getRail());
                    boolean forward = distance(s.x(0), s.z(0), pd.getOrderedPosition1()) <= distance(s.x(s.size() - 1), s.z(s.size() - 1), pd.getOrderedPosition1());
                    for (int j = 0; j < s.size(); j++) { int jj = forward ? j : s.size() - 1 - j; pts.add(new double[]{s.x(jj), s.z(jj)}); }
                    previous = pd;
                }
                pts.add(new double[]{end.getX() + 0.5, end.getZ() + 0.5});
                double[] xs = new double[pts.size()], zs = new double[pts.size()];
                for (int i = 0; i < xs.length; i++) { xs[i] = pts.get(i)[0]; zs[i] = pts.get(i)[1]; }
                out.add(new Polyline(xs, zs).simplified(SIMPLIFY));
            }
            if (ok) return out;
        }
        return null;
    }

    private static double distance(double x, double z, Position p) {
        double dx = x - (p.getX() + 0.5), dz = z - (p.getZ() + 0.5);
        return dx * dx + dz * dz;
    }

    /** Two platforms in the order a service runs between them: a pair, never a number computed from the two ids. */
    record PlatformPair(long from, long to) {}

    /** The loaded rail network as a directed graph over rail end points. */
    private static final class Graph {
        private final Map<Position, List<Edge>> out = new HashMap<>();
        private final Map<PlatformPair, Polyline> pathCache = new HashMap<>();
        private final Map<Long, List<Position>> nodesOf = new HashMap<>();

        private record Edge(Position to, double length, Rail rail) {}

        Graph(ClientData d) {
            d.positionsToRail.forEach((from, tos) -> {
                List<Edge> edges = new ArrayList<>(tos.size());
                // Sidings are depot storage: a service in passenger operation does not run through them between two stops.
                tos.forEach((to, rail) -> { if (!rail.isSiding()) edges.add(new Edge(to, rail.railMath.getLength(), rail)); });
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
            PlatformPair key = new PlatformPair(a.getId(), b.getId());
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
