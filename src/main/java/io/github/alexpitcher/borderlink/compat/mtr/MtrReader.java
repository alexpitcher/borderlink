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
    public static TransitMap build(ClientData d, String dimension, long revision) { return MtrNetwork.build(d, dimension, revision); }
}
