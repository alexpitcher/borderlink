package io.github.alexpitcher.borderlink.compat.mtr;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;

/** Runs BorderLink's MTR reader against MTR 4.0.5's own data classes (no Minecraft needed for these). */
class MtrReaderTest {

    private static Rail rail(Position a, Position b, boolean platform) {
        return platform
                ? Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<>(), TransportMode.TRAIN)
                : Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<>(), 80, 80, false, false, true, true, false, TransportMode.TRAIN);
    }

    @Test
    void readsStationsRailsAndARouteThatFollowsTheTrack() {
        ClientData d = new ClientData();

        Station central = new Station(d);
        central.setName("Central|中央");
        central.setColor(0xE5484D);
        central.setCorners(new Position(0, 60, 0), new Position(20, 70, 10));
        d.stations.add(central);

        // platform A (x 0..8) -- track -- platform B (x 100..108), with a connecting rail between the platforms' far ends
        Position a1 = new Position(0, 64, 5), a2 = new Position(8, 64, 5), b1 = new Position(100, 64, 5), b2 = new Position(108, 64, 5);
        Platform pa = new Platform(a1, a2, TransportMode.TRAIN, d), pb = new Platform(b1, b2, TransportMode.TRAIN, d);
        d.platforms.add(pa);
        d.platforms.add(pb);
        Rail platformA = rail(a1, a2, true), platformB = rail(b1, b2, true), link = rail(a2, b1, false);
        d.rails.add(platformA);
        d.rails.add(platformB);
        d.rails.add(link);
        d.sync();

        Route route = new Route(TransportMode.TRAIN, d);
        route.setName("Line 1|一号线");
        route.setColor(0x2255CC);
        route.getRoutePlatforms().add(new RoutePlatformData(pa.getId()));
        route.getRoutePlatforms().add(new RoutePlatformData(pb.getId()));
        d.routes.add(route);
        SimplifiedRoute.addToList(new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<>(), route);
        // the client's list of simplified routes is filled by MTR's own sync; do the same through its public method
        d.simplifiedRoutes.add(simplified(route, d));

        TransitMap map = MtrReader.build(d, "minecraft:overworld", 1);

        assertEquals(1, map.stations().size());
        TransitMap.Station s = map.stations().get(0);
        assertEquals("Central", s.shortName());
        assertEquals(0xE5484D, s.colour());
        assertEquals(0, s.bounds().minX());
        assertEquals(20, s.bounds().maxX());
        assertEquals(10, s.bounds().maxZ());

        assertEquals(3, map.rails().size());
        long platforms = map.rails().stream().filter(r -> r.kind() == TransitMap.Kind.PLATFORM).count();
        assertEquals(2, platforms);

        assertEquals(1, map.routes().size());
        TransitMap.Route r = map.routes().get(0);
        assertEquals("Line 1", r.shortName());
        assertEquals(0x2255CC, r.colour());
        assertEquals(1, r.path().size());
        assertTrue(r.complete(), "the two platforms are joined by track, so the line should follow it");
        var p = r.path().get(0);
        assertTrue(p.size() >= 2);
        // runs from near platform A to near platform B along z=5
        assertTrue(p.bounds().minX() <= 8 && p.bounds().maxX() >= 100, "path should span the two platforms: " + p.bounds());
    }

    @Test
    void disconnectedPlatformsGetAStraightIncompleteLine() {
        ClientData d = new ClientData();
        Position a1 = new Position(0, 64, 0), a2 = new Position(8, 64, 0), b1 = new Position(200, 64, 0), b2 = new Position(208, 64, 0);
        Platform pa = new Platform(a1, a2, TransportMode.TRAIN, d), pb = new Platform(b1, b2, TransportMode.TRAIN, d);
        d.platforms.add(pa);
        d.platforms.add(pb);
        d.rails.add(rail(a1, a2, true));
        d.rails.add(rail(b1, b2, true));
        d.sync();
        Route route = new Route(TransportMode.TRAIN, d);
        route.setName("Gap");
        route.getRoutePlatforms().add(new RoutePlatformData(pa.getId()));
        route.getRoutePlatforms().add(new RoutePlatformData(pb.getId()));
        d.routes.add(route);
        d.simplifiedRoutes.add(simplified(route, d));

        TransitMap map = MtrReader.build(d, "minecraft:overworld", 1);
        assertEquals(1, map.routes().size());
        assertFalse(map.routes().get(0).complete());
        assertEquals(1, map.routes().get(0).path().size());
        assertEquals(2, map.routes().get(0).path().get(0).size());
    }

    @Test
    void emptyDataGivesAnEmptyMap() {
        assertTrue(MtrReader.build(new ClientData(), "minecraft:overworld", 1).isEmpty());
    }

    private static SimplifiedRoute simplified(Route route, ClientData d) {
        var list = new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<SimplifiedRoute>();
        route.getRoutePlatforms().forEach(rp -> rp.writePlatformCache(route, d.platformIdMap));
        SimplifiedRoute.addToList(list, route);
        return list.get(0);
    }
}
