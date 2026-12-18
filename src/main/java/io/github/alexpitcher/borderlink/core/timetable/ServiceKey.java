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
     * route and platform can be closer: the window is reduced using their observed spacing, and the cancellation retains that bound.
     */
    public static final long TOLERANCE_MS = 20_000;

    public boolean sameService(ServiceKey o) {
        return platformId == o.platformId && routeId == o.routeId && Math.abs(scheduledMs - o.scheduledMs) <= TOLERANCE_MS;
    }

    /** Same platform and route, and within {@code tolerance} (see {@link #toleranceFor}). */
    public boolean sameService(ServiceKey o, long tolerance) {
        return platformId == o.platformId && routeId == o.routeId && Math.abs(scheduledMs - o.scheduledMs) <= tolerance;
    }

    /** The smallest distance from {@code k} to another key of {@code set} on the same platform and route ({@code Long.MAX_VALUE} when there is none). */
    public static long gap(ServiceKey k, java.util.Collection<ServiceKey> set) {
        long gap = Long.MAX_VALUE;
        for (ServiceKey l : set) {
            if (l == k || l.platformId != k.platformId || l.routeId != k.routeId) continue;
            long d = Math.abs(l.scheduledMs - k.scheduledMs);
            if (d > 0 && d < gap) gap = d;
        }
        return gap;
    }

    private static long half(long gap) { return gap == Long.MAX_VALUE ? TOLERANCE_MS : Math.min(TOLERANCE_MS, gap / 2); }

    /**
     * The tolerance to use for a key of {@code set}: the shared maximum, but never more than half the distance to the neighbouring key of the
     * same platform and route, so one service can never be taken for a different service close to it.
     */
    public static long toleranceFor(ServiceKey candidate, java.util.Collection<ServiceKey> set) { return Math.max(1_000, half(gap(candidate, set))); }

    /**
     * The one rule for who is who, used by cancelling, reinstating, reconciling, the dashboard list and (ported to {@code board.js}) the
     * passenger displays: pair keys of {@code a} with keys of {@code b} one-to-one, nearest first, a pair only when platform and route match and
     * the times are within the smaller of the two keys' tolerances (each measured against its own set). A key is never paired twice, so two
     * services 12 s apart stay two services however each of them drifts.
     *
     * @return for each index of {@code a}, the index of its partner in {@code b}, or -1
     */
    public static int[] assign(java.util.List<ServiceKey> a, java.util.List<ServiceKey> b) {
        return assign(a, b, null);
    }

    /** Optional previously observed caps for the left-hand identities, retained even after a neighbour vanishes. */
    public static int[] assign(java.util.List<ServiceKey> a, java.util.List<ServiceKey> b, long[] caps) {
        int[] out = new int[a.size()];
        java.util.Arrays.fill(out, -1);
        record P(int i, int j, long d) {}
        java.util.List<P> pairs = new java.util.ArrayList<>();
        long[] ta = new long[a.size()], tb = new long[b.size()];
        for (int i = 0; i < ta.length; i++) ta[i] = Math.min(toleranceFor(a.get(i), a), caps == null ? TOLERANCE_MS : caps[i]);
        for (int j = 0; j < tb.length; j++) tb[j] = toleranceFor(b.get(j), b);
        for (int i = 0; i < ta.length; i++)
            for (int j = 0; j < tb.length; j++) {
                ServiceKey x = a.get(i), y = b.get(j);
                if (x.platformId != y.platformId || x.routeId != y.routeId) continue;
                long d = Math.abs(x.scheduledMs - y.scheduledMs);
                if (d <= Math.min(ta[i], tb[j])) pairs.add(new P(i, j, d));
            }
        pairs.sort(java.util.Comparator.comparingLong(P::d));
        boolean[] usedB = new boolean[tb.length];
        for (P p : pairs) if (out[p.i] < 0 && !usedB[p.j]) { out[p.i] = p.j; usedB[p.j] = true; }
        return out;
    }
}
