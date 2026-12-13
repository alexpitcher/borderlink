package io.github.alexpitcher.borderlink.core.dashboard;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side budget for distant-tile requests: one at a time per player and a minimum gap between them. A request whose
 * answer never comes back (the railway mod stopped answering) frees its slot after {@code busyTimeoutMillis}.
 */
public final class TileLimiter {

    private final long minGapMillis, busyTimeoutMillis;
    private final Map<UUID, Long> last = new HashMap<>();
    private final Map<UUID, Long> busySince = new HashMap<>();

    public TileLimiter(long minGapMillis, long busyTimeoutMillis) {
        this.minGapMillis = minGapMillis;
        this.busyTimeoutMillis = busyTimeoutMillis;
    }

    /** True when the request may go ahead; marks the player busy until {@link #done}. */
    public synchronized boolean tryAcquire(UUID player, long nowMillis) {
        Long since = busySince.get(player);
        if (since != null && nowMillis - since < busyTimeoutMillis) return false;
        Long at = last.get(player);
        if (at != null && nowMillis - at < minGapMillis) return false;
        busySince.put(player, nowMillis);
        last.put(player, nowMillis);
        return true;
    }

    public synchronized void done(UUID player) { busySince.remove(player); }

    public synchronized void forget(UUID player) { busySince.remove(player); last.remove(player); }
}
