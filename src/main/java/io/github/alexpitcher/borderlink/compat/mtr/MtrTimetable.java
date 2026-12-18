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
                        infos.add(new TimetableSource.Platform(p.getId(), p.getName(), p.getStationName(), (int) m.getX(), (int) m.getZ()));
                    }
                    arrivals(level, ids, perPlatform, (rows, now) -> done.accept(new Fetched(infos, rows, now, perPlatform)));
                }, DataResponse.class);
    }

    @Override
    public void fetchPlatforms(ServerLevel level, Collection<Long> platformIds, int perPlatform, Consumer<Fetched> done) {
        arrivals(level, platformIds, perPlatform, (rows, now) -> done.accept(new Fetched(List.of(), rows, now, perPlatform)));
    }

    @Override
    public void fetchDepotGeneration(ServerLevel level, Consumer<Long> done) {
        org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(level.getServer()), new org.mtr.mapping.holder.World(level),
                new DataRequest(UUID.randomUUID(), new Position(0, 0, 0), 100_000_000L), (DataResponse resp) -> {
                    ClientData d = new ClientData();
                    new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(resp)), d).write();
                    d.sync();
                    long stamp = -1;
                    for (org.mtr.core.data.Depot dep : d.depots) if (dep.getLastGeneratedStatus() == org.mtr.core.data.Depot.GeneratedStatus.SUCCESSFUL) stamp = Math.max(stamp, dep.getLastGeneratedMillis());
                    done.accept(stamp);
                }, DataResponse.class);
    }

    private interface Rows { void accept(List<Raw> rows, long now); }

    private static void arrivals(ServerLevel level, Collection<Long> ids, int perPlatform, Rows done) {
        if (ids.isEmpty()) { done.accept(List.of(), System.currentTimeMillis()); return; }
        var server = level.getServer();
        org.mtr.mod.Init.sendMessageC2S("arrivals", new org.mtr.mapping.holder.MinecraftServer(server), new org.mtr.mapping.holder.World(level),
                new ArrivalsRequest(new LongImmutableList(ids.stream().mapToLong(Long::longValue).toArray()), perPlatform, -1), (ArrivalsResponse resp) -> {
                    List<Raw> rows = new ArrayList<>();
                    for (ArrivalResponse a : resp.getArrivals())
                        rows.add(new Raw(a.getPlatformId(), a.getRouteId(), a.getArrival(), a.getDeparture(), a.getDeviation(), a.getRealtime(), a.getIsTerminating(),
                                a.getDestination(), a.getRouteName(), a.getRouteNumber(), a.getRouteColor()));
                    done.accept(rows, resp.getCurrentTime());
                }, ArrivalsResponse.class);
    }
}
