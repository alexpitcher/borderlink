package io.github.alexpitcher.borderlink.compat;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;

/**
 * The server's read-only view of a railway timetable. The only implementation reads Minecraft Transit Railway's own arrivals operation (the one its
 * passenger displays use); this interface is everything the timetable service knows, so BorderLink runs without MTR and never writes to it.
 * Callbacks run on the server thread. A call whose answer never comes simply never calls back.
 */
public interface TimetableSource {

    record Platform(long id, String name, String station, int x, int z, long stationId, int y) {
        public Platform(long id, String name, String station, int x, int z) { this(id, name, station, x, z, 0, 0); }
    }

    /** One stop of a route: the platform and the name of its station. */
    record Stop(long platformId, String station) {}

    /** One service as the source reports it; times in the source's millisecond clock ({@code currentTime}). */
    record Raw(long platformId, long routeId, long expected, long departure, long deviation, boolean realtime, boolean terminating,
               String destination, String routeName, String routeNumber, int routeColour) {
        public long scheduled() { return expected - deviation; }
    }

    /** @param routes the stops of each route in order, by route id (only from {@link #fetchAround}; empty when the source does not say)
     *  @param currentTime the source's own "now"; every time in {@code rows} is on that clock */
    record Fetched(List<Platform> platforms, List<Raw> rows, long currentTime, int perPlatform, java.util.Map<Long, List<Stop>> routes) {
        public Fetched(List<Platform> platforms, List<Raw> rows, long currentTime, int perPlatform) { this(platforms, rows, currentTime, perPlatform, java.util.Map.of()); }
    }

    /** The platforms within {@code radius} blocks of (x, z) and their next {@code perPlatform} services. */
    void fetchAround(ServerLevel level, int x, int z, int radius, int perPlatform, Consumer<Fetched> done);

    /**
     * Every platform call of one departure: the {@code departureIndex}-th of that siding, as last due before now, at its timetable times. This is the identity
     * operators' tools use; it names one vehicle run, so nothing is matched by similarity. Empty when the source no longer has it.
     */
    default void calls(net.minecraft.server.MinecraftServer server, String dimension, long sidingId, int departureIndex, Consumer<List<Raw>> done) { done.accept(List.of()); }

    /** The next {@code perPlatform} services of exactly these platforms (no platform data). */
    void fetchPlatforms(ServerLevel level, Collection<Long> platformIds, int perPlatform, Consumer<Fetched> done);
}
