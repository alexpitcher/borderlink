package io.github.alexpitcher.borderlink.block;

/**
 * Where in its flash cycle a security light or LED is, derived from the <b>server's activation time</b> (#65): every device bound to the same incident
 * window carries the same {@code from} (a game time), so a zone flashes in step and a client that arrives mid-incident shows the right phase at once.
 *
 * <p>The client does not animate from the world clock (see {@code AnimationClock}: it is huge on old worlds and steps backwards below 20 TPS), so at the moment
 * an update arrives it works out how many ticks have passed since activation (two nearby game times, so the number is small and exact) and then counts on its
 * own animation clock from there. No per-tick traffic.
 */
public final class AlarmPhase {

    private long from;
    private float elapsedAtSync;
    private float clockAtSync;

    /** @param from the activation game time (0 = idle); @param gameTimeNow the client level's game time when the update arrived; @param clockNow {@code AnimationClock.now(0)} then */
    public void sync(long from, long gameTimeNow, float clockNow) {
        this.from = from;
        this.elapsedAtSync = from == 0 ? 0 : Math.max(0, gameTimeNow - from);
        this.clockAtSync = clockNow;
    }

    public long from() { return from; }

    /** Ticks since activation at this client-clock reading. */
    public float ticks(float clockNow) { return elapsedAtSync + (clockNow - clockAtSync); }
}
