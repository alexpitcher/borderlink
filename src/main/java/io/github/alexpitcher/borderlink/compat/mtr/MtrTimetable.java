package io.github.alexpitcher.borderlink.compat.mtr;

import io.github.alexpitcher.borderlink.compat.TimetableSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Position;
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.core.operation.ArrivalsRequest;
import org.mtr.core.operation.ArrivalsResponse;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongImmutableList;

/**
 * Reads MTR 4.0.5's server-side data through the same operations its own client uses ({@code get_data}, {@code arrivals}); verified against the pinned jar
 * (see docs/evidence/level2-spikes). The only class in BorderLink that names MTR types for the timetable, loaded only after {@code TimetableSources} checked the version.
 * It only reads: nothing here can alter a depot, siding, route or vehicle.
 */
public final class MtrTimetable implements TimetableSource {

    private MtrTimetable() {}

    public static TimetableSource create() {
        Guard.touch();
        return new MtrTimetable();
    }

    private static final class Guard { static void touch() { org.mtr.mod.Init.class.getName(); ArrivalsRequest.class.getName(); DataRequest.class.getName(); } }

    @Override
    public void fetchAround(ServerLevel level, int x, int z, int radius, int perPlatform, Consumer<Fetched> done) {
        var server = level.getServer();
        org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(server), new org.mtr.mapping.holder.World(level),
                new DataRequest(UUID.randomUUID(), new Position(x, 0, z), radius), (DataResponse resp) -> {
                    ClientData d = new ClientData();
                    new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(resp)), d).write();
                    d.sync();
                    List<org.mtr.core.data.Platform> platforms = new ArrayList<>(d.platforms);
                    List<Long> ids = new ArrayList<>();
                    List<TimetableSource.Platform> infos = new ArrayList<>();
                    for (org.mtr.core.data.Platform p : platforms) {
                        ids.add(p.getId());
                        Position m = p.getMidPosition();
                        infos.add(new TimetableSource.Platform(p.getId(), p.getName(), p.getStationName(), (int) m.getX(), (int) m.getZ(),
                                p.area == null ? 0 : p.area.getId(), (int) m.getY()));
                    }
                    java.util.Map<Long, List<Stop>> routes = new java.util.HashMap<>();
                    for (org.mtr.core.data.SimplifiedRoute r : d.simplifiedRoutes) {
                        List<Stop> stops = new ArrayList<>();
                        for (org.mtr.core.data.SimplifiedRoutePlatform s : r.getPlatforms()) stops.add(new Stop(s.getPlatformId(), s.getStationName()));
                        routes.put(r.getId(), stops);
                    }
                    arrivals(level, ids, perPlatform, (rows, now) -> done.accept(new Fetched(infos, rows, now, perPlatform, routes)));
                }, DataResponse.class);
    }

    @Override
    public void fetchPlatforms(ServerLevel level, Collection<Long> platformIds, int perPlatform, Consumer<Fetched> done) {
        arrivals(level, platformIds, perPlatform, (rows, now) -> done.accept(new Fetched(List.of(), rows, now, perPlatform)));
    }

    private static java.lang.reflect.Field main, simulators, departures, stopTimes, trips;
    private static java.lang.reflect.Method repeat;

    private static <T extends java.lang.reflect.AccessibleObject> T open(T m) { m.setAccessible(true); return m; }

    /** MTR does not publish these; looked up only when an operator's tool has confirmed something, and refused as a whole if MTR differs from the pinned build. */
    private static synchronized void find() throws ReflectiveOperationException {
        if (repeat != null) return;
        var siding = org.mtr.core.data.Siding.class;
        main = open(org.mtr.mod.Init.class.getDeclaredField("main"));
        simulators = open(org.mtr.core.Main.class.getDeclaredField("simulators"));
        departures = open(siding.getDeclaredField("departures"));
        stopTimes = open(siding.getDeclaredField("platformTripStopTimes"));
        trips = open(siding.getDeclaredField("trips"));
        repeat = open(siding.getDeclaredMethod("getRepeatInterval", long.class));
    }

    @Override
    public void calls(net.minecraft.server.MinecraftServer server, String dimension, long sidingId, int departureIndex, Consumer<List<Raw>> done) {
        try {
            find();
            for (Object o : (List<?>) simulators.get(main.get(null))) {
                var sim = (org.mtr.core.simulation.Simulator) o;
                if (!sim.dimension.equals(dimension)) continue;
                sim.run(() -> {                                                      // MTR's own thread: its data may only be read there
                    List<Raw> rows = new ArrayList<>();
                    try { read(sim, sidingId, departureIndex, rows); }
                    catch (ReflectiveOperationException | RuntimeException e) { io.github.alexpitcher.borderlink.Init.LOGGER.warn("MTR's timetable for a departure could not be read", e); }
                    server.execute(() -> done.accept(rows));
                });
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            io.github.alexpitcher.borderlink.Init.LOGGER.warn("MTR's timetable for a departure could not be read", e);
        }
        done.accept(List.of());
    }

    /** The same sum MTR does for its own predictions ({@code Siding.iterateArrivals}): time of leaving the siding + the trip's time to each platform. */
    private static void read(org.mtr.core.simulation.Simulator sim, long sidingId, int index, List<Raw> rows) throws ReflectiveOperationException {
        var siding = sim.sidingIdMap.get(sidingId);
        if (siding == null || siding.area == null) return;
        org.mtr.core.data.Depot depot = siding.area;
        var due = (org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList) departures.get(siding);
        if (index < 0 || index >= due.size()) return;
        long every = (Long) repeat.invoke(siding, 86_400_000L), soon = sim.getCurrentMillis() + 2_000;
        long left = soon - Math.floorMod(soon - due.getLong(index), every);
        int lastTrip = ((List<?>) trips.get(siding)).size() - 1;
        for (Object set : ((java.util.Map<?, ?>) stopTimes.get(siding)).values()) for (Object o : (Collection<?>) set) {
            var stop = (org.mtr.core.data.Trip.StopTime) o;
            var platform = sim.platformIdMap.get(stop.platformId);
            if (platform == null || rows.size() >= 512) continue;
            if (depot.getRepeatInfinitely() && stop.trip.tripIndexInBlock >= lastTrip && stop.tripStopIndex >= stop.trip.route.getRoutePlatforms().size() - 1) continue;
            var a = new ArrivalResponse(stop.customDestination, left + stop.startTime, left + stop.endTime, 0, false, index, stop.tripStopIndex, stop.trip.route, platform);
            rows.add(raw(a));
        }
    }

    private static Raw raw(ArrivalResponse a) {
        return new Raw(a.getPlatformId(), a.getRouteId(), a.getArrival(), a.getDeparture(), a.getDeviation(), a.getRealtime(), a.getIsTerminating(),
                a.getDestination(), a.getRouteName(), a.getRouteNumber(), a.getRouteColor());
    }

    private interface Rows { void accept(List<Raw> rows, long now); }

    private static void arrivals(ServerLevel level, Collection<Long> ids, int perPlatform, Rows done) {
        if (ids.isEmpty()) { done.accept(List.of(), System.currentTimeMillis()); return; }
        var server = level.getServer();
        org.mtr.mod.Init.sendMessageC2S("arrivals", new org.mtr.mapping.holder.MinecraftServer(server), new org.mtr.mapping.holder.World(level),
                new ArrivalsRequest(new LongImmutableList(ids.stream().mapToLong(Long::longValue).toArray()), perPlatform, -1), (ArrivalsResponse resp) -> {
                    List<Raw> rows = new ArrayList<>();
                    for (ArrivalResponse a : resp.getArrivals()) rows.add(raw(a));
                    done.accept(rows, resp.getCurrentTime());
                }, ArrivalsResponse.class);
    }
}
