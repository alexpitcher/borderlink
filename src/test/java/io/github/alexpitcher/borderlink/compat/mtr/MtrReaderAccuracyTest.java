package io.github.alexpitcher.borderlink.compat.mtr;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Accuracy;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Depot;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

/**
 * Change detection and route accuracy, against MTR 4.0.5's own data classes: a junction where the shortest track is not the
 * track the service runs, sidings that must not carry a passenger route, and a map signature that notices a change which
 * leaves every object count the same.
 */
class MtrReaderAccuracyTest {

    private static Rail track(Position a, Position b) {
        return Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, true, false, TransportMode.TRAIN);
    }

    private static Rail siding(Position a, Position b) {
        return Rail.newSidingRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
    }

    private static Rail platformRail(Position a, Position b) {
        return Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
    }

    /** Platform A (x 0..8), platform B (x 100..108), a short direct track and a longer northern branch between them. */
    private static final class Junction {
        final ClientData d = new ClientData();
        final Position a1 = new Position(0, 64, 0), a2 = new Position(8, 64, 0), b1 = new Position(100, 64, 0), b2 = new Position(108, 64, 0);
        final Position north = new Position(54, 64, -40);
        final Platform pa = new Platform(a1, a2, TransportMode.TRAIN, d), pb = new Platform(b1, b2, TransportMode.TRAIN, d);
        final Rail railA = platformRail(a1, a2), railB = platformRail(b1, b2), direct = track(a2, b1), toNorth = track(a2, north), fromNorth = track(north, b1);
        Route route;

        Junction(boolean withSidingShortcut) {
            d.platforms.add(pa);
            d.platforms.add(pb);
            d.rails.add(railA);
            d.rails.add(railB);
            if (withSidingShortcut) d.rails.add(siding(a2, b1)); else d.rails.add(direct);
            d.rails.add(toNorth);
            d.rails.add(fromNorth);
            d.sync();
            route = new Route(TransportMode.TRAIN, d);
            route.setName("Line");
            route.getRoutePlatforms().add(new RoutePlatformData(pa.getId()));
            route.getRoutePlatforms().add(new RoutePlatformData(pb.getId()));
            d.routes.add(route);
            var list = new ObjectArrayList<SimplifiedRoute>();
            route.getRoutePlatforms().forEach(rp -> rp.writePlatformCache(route, d.platformIdMap));
            SimplifiedRoute.addToList(list, route);
            d.simplifiedRoutes.add(list.get(0));
        }

        void addDepotPathViaNorth() {
            Depot dep = new Depot(TransportMode.TRAIN, d);
            dep.getRouteIds().add(route.getId());
            dep.getPath().add(new PathData(railA, 0, 0, 0, a1, a2));
            dep.getPath().add(new PathData(toNorth, 0, 0, -1, a2, north));
            dep.getPath().add(new PathData(fromNorth, 0, 0, -1, north, b1));
            dep.getPath().add(new PathData(railB, 0, 0, 1, b1, b2));
            d.depots.add(dep);
        }
    }

    @Test
    void withoutMtrsOwnPathTheShortestTrackIsDrawnAndSaidToBeInferred() {
        Junction j = new Junction(false);
        TransitMap.Route r = MtrReader.build(j.d, "minecraft:overworld", 1).routes().get(0);
        assertEquals(java.util.List.of(Accuracy.INFERRED), r.accuracy());
        assertTrue(r.complete());
        assertFalse(r.exact());
        assertTrue(r.path().get(0).bounds().minZ() > -10, "the shortest way is the direct track: " + r.path().get(0).bounds());
    }

    @Test
    void mtrsOwnDepotPathWinsAtAJunctionEvenWhenItIsLonger() {
        Junction j = new Junction(false);
        j.addDepotPathViaNorth();
        TransitMap.Route r = MtrReader.build(j.d, "minecraft:overworld", 1).routes().get(0);
        assertEquals(java.util.List.of(Accuracy.EXACT), r.accuracy());
        assertTrue(r.exact());
        assertTrue(r.path().get(0).bounds().minZ() <= -30, "the service runs via the northern branch: " + r.path().get(0).bounds());
    }

    @Test
    void aSidingIsNeverUsedAsTheTrackBetweenTwoStops() {
        Junction j = new Junction(true);          // the only short link is a siding, so the long branch is the real way
        TransitMap.Route r = MtrReader.build(j.d, "minecraft:overworld", 1).routes().get(0);
        assertEquals(java.util.List.of(Accuracy.INFERRED), r.accuracy());
        assertTrue(r.path().get(0).bounds().minZ() <= -30, "via the northern branch, not the siding: " + r.path().get(0).bounds());
    }

    @Test
    void aDepotPathWhoseRailsDoNotJoinUpIsNotTrustedAsExact() {
        Junction j = new Junction(false);
        Depot dep = new Depot(TransportMode.TRAIN, j.d);
        dep.getRouteIds().add(j.route.getId());
        dep.getPath().add(new PathData(j.railA, 0, 0, 0, j.a1, j.a2));
        dep.getPath().add(new PathData(j.fromNorth, 0, 0, -1, j.north, j.b1));        // a gap: nothing joins a2 to north
        dep.getPath().add(new PathData(j.railB, 0, 0, 1, j.b1, j.b2));
        j.d.depots.add(dep);
        TransitMap.Route r = MtrReader.build(j.d, "minecraft:overworld", 1).routes().get(0);
        assertEquals(java.util.List.of(Accuracy.INFERRED), r.accuracy());
    }

    @Test
    void aMissingPlatformMarksTheLineIncompleteNotExact() {
        Junction j = new Junction(false);
        j.d.platformIdMap.remove(j.pb.getId());
        TransitMap.Route r = MtrReader.build(j.d, "minecraft:overworld", 1).routes().get(0);
        assertTrue(r.path().isEmpty() || !r.exact());
    }

    // ------------------------------------------------------------------ change detection

    @Test
    void reshapingARailChangesTheSignatureEvenThoughEveryCountIsTheSame() {
        Junction j = new Junction(false);
        var before = MtrReader.signature(j.d);
        assertEquals(before, MtrReader.signature(j.d), "unchanged data gives an unchanged digest");

        j.d.rails.remove(j.fromNorth);
        j.d.rails.add(track(j.north, new Position(100, 64, 6)));          // same number of rails; one now ends somewhere else
        j.d.sync();
        assertEquals(5, j.d.rails.size());
        assertNotEquals(before, MtrReader.signature(j.d));
    }

    @Test
    void movingAPlatformChangesTheSignatureEvenThoughEveryCountIsTheSame() {
        ClientData d = new ClientData();
        Platform p = new Platform(new Position(0, 64, 0), new Position(8, 64, 0), TransportMode.TRAIN, d);
        d.platforms.add(p);
        var before = MtrReader.signature(d);
        d.platforms.remove(p);
        d.platforms.add(new Platform(new Position(0, 64, 20), new Position(8, 64, 20), TransportMode.TRAIN, d));
        assertNotEquals(before, MtrReader.signature(d));
    }

    @Test
    void reorderingARoutesStopsChangesTheSignature() {
        Junction j = new Junction(false);
        var before = MtrReader.signature(j.d);
        j.d.simplifiedRoutes.clear();
        j.route.getRoutePlatforms().clear();
        j.route.getRoutePlatforms().add(new RoutePlatformData(j.pb.getId()));
        j.route.getRoutePlatforms().add(new RoutePlatformData(j.pa.getId()));
        var list = new ObjectArrayList<SimplifiedRoute>();
        j.route.getRoutePlatforms().forEach(rp -> rp.writePlatformCache(j.route, j.d.platformIdMap));
        SimplifiedRoute.addToList(list, j.route);
        j.d.simplifiedRoutes.add(list.get(0));
        assertNotEquals(before, MtrReader.signature(j.d), "same stops, same counts, opposite order");
    }

    @Test
    void thePlatformPairKeyCannotCollideTheWayAnArithmeticKeyDid() {
        // the old key was from * 31 + to: (1, 0) and (0, 31) both gave 31
        var cache = new HashMap<MtrNetwork.PlatformPair, String>();
        cache.put(new MtrNetwork.PlatformPair(1, 0), "a");
        cache.put(new MtrNetwork.PlatformPair(0, 31), "b");
        cache.put(new MtrNetwork.PlatformPair(0, 1), "reverse");
        assertEquals(3, cache.size());
        assertEquals("a", cache.get(new MtrNetwork.PlatformPair(1, 0)));
        assertEquals(Long.MIN_VALUE, new MtrNetwork.PlatformPair(Long.MIN_VALUE, Long.MAX_VALUE).from());
    }
}
