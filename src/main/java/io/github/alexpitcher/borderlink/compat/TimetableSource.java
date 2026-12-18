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

    record Platform(long id, String name, String station, int x, int z) {}

    /** One service as the source reports it; times in the source's millisecond clock ({@code currentTime}). */
    record Raw(long platformId, long routeId, long expected, long departure, long deviation, boolean realtime, boolean terminating,
               String destination, String routeName, String routeNumber, int routeColour) {
        public long scheduled() { return expected - deviation; }
    }

    /** @param currentTime the source's own "now"; every time in {@code rows} is on that clock */
    record Fetched(List<Platform> platforms, List<Raw> rows, long currentTime, int perPlatform) {}

    /** The platforms within {@code radius} blocks of (x, z) and their next {@code perPlatform} services. */
    void fetchAround(ServerLevel level, int x, int z, int radius, int perPlatform, Consumer<Fetched> done);

    /** The next {@code perPlatform} services of exactly these platforms (no platform data). */
    void fetchPlatforms(ServerLevel level, Collection<Long> platformIds, int perPlatform, Consumer<Fetched> done);

    /**
     * The newest time any depot finished (re)generating its timetable, in the source's own milliseconds, or -1 when unknown. A change means the
     * timetable was regenerated, which is what triggers an immediate reconciliation of cancelled entries.
     */
    default void fetchDepotGeneration(ServerLevel level, Consumer<Long> done) { done.accept(-1L); }
}
