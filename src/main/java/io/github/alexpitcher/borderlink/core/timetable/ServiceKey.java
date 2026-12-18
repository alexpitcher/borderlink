package io.github.alexpitcher.borderlink.core.timetable;

/**
 * The identity of one scheduled service as passenger information sees it: the platform, the route and the scheduled time
 * (the time MTR would show with no delay, {@code arrival - deviation}). MTR's {@code departureIndex} is deliberately not part of
 * it: regenerating a depot renumbers it. Two keys name the same service when platform and route match and the times are within
 * {@link #TOLERANCE_MS}.
 */
public record ServiceKey(long platformId, long routeId, long scheduledMs) {

    /** Measured scheduled-time jitter is 1 ms; 5 s is generous without confusing neighbouring services of a busy line. */
    public static final long TOLERANCE_MS = 5_000;

    public boolean sameService(ServiceKey o) {
        return platformId == o.platformId && routeId == o.routeId && Math.abs(scheduledMs - o.scheduledMs) <= TOLERANCE_MS;
    }
}
