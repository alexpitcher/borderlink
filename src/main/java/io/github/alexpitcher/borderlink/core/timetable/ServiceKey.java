package io.github.alexpitcher.borderlink.core.timetable;

/**
 * The identity of one scheduled service as passenger information sees it: the platform, the route and the scheduled time
 * (the time MTR would show with no delay, {@code arrival - deviation}). MTR's {@code departureIndex} is deliberately not part of
 * it: regenerating a depot renumbers it. Two keys name the same service when platform and route match and the times are within
 * {@link #TOLERANCE_MS}.
 */
public record ServiceKey(long platformId, long routeId, long scheduledMs) {

    /**
     * How far the scheduled time of one service may move between two reads. Replayed probes moved by 3 ms; a real client run moved a service by
     * about 5 s when MTR switched it from schedule-only to live data, so 5 s was too tight and 20 s is used. Neighbouring services of the same
     * route at the same platform are never that close (a train needs far longer than that to leave and the next to arrive), and where two are
     * within reach the nearest one is chosen (see {@code CancellationBook}).
     */
    public static final long TOLERANCE_MS = 20_000;

    public boolean sameService(ServiceKey o) {
        return platformId == o.platformId && routeId == o.routeId && Math.abs(scheduledMs - o.scheduledMs) <= TOLERANCE_MS;
    }

    /**
     * The tolerance to use when matching a record against {@code candidate}, one of the services the timetable lists: the shared maximum, but never
     * more than half the distance from the candidate to the neighbouring listed service of the same platform and route, so a record whose own
     * service is missing can never be taken over by a different service close to it (the board script applies the same rule per route).
     */
    public static long toleranceFor(ServiceKey candidate, java.util.Collection<ServiceKey> listed) {
        long gap = Long.MAX_VALUE;
        for (ServiceKey l : listed) {
            if (l == candidate || l.platformId != candidate.platformId || l.routeId != candidate.routeId) continue;
            long d = Math.abs(l.scheduledMs - candidate.scheduledMs);
            if (d > 0 && d < gap) gap = d;
        }
        return Math.max(1_000, Math.min(TOLERANCE_MS, gap == Long.MAX_VALUE ? TOLERANCE_MS : gap / 2));
    }

    /** Same platform and route, and within {@code tolerance} (see {@link #toleranceFor}). */
    public boolean sameService(ServiceKey o, long tolerance) {
        return platformId == o.platformId && routeId == o.routeId && Math.abs(scheduledMs - o.scheduledMs) <= tolerance;
    }
}
