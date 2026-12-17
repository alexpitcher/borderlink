package io.github.alexpitcher.borderlink.admin;

/**
 * Which asynchronous timetable read, if any, may still act for one dashboard session. Every read gets a unique token; only the token of the read
 * currently pending is accepted, so an answer that arrives after a timeout, after the session was closed or after a newer request began is dropped
 * and cannot cancel, reinstate or overwrite anything. Pure state, so the rule is unit-tested without a server.
 */
final class ReadGate {
    private long last;
    private long pending = -1;
    private long since = -1;

    /** A new read begins at game tick {@code tick}; any read still out is superseded. @return its token */
    long begin(long tick) { pending = ++last; since = tick; return pending; }

    boolean busy() { return pending >= 0; }

    /** Whether the answer carrying {@code token} may still act. If so the gate is released (one answer per read). */
    boolean accept(long token) {
        if (pending < 0 || token != pending) return false;
        pending = -1; since = -1;
        return true;
    }

    /** Gives up on the read in flight once it has been out for {@code timeoutTicks}. @return whether it was given up on */
    boolean timeOut(long tick, long timeoutTicks) {
        if (pending < 0 || tick - since < timeoutTicks) return false;
        pending = -1; since = -1;
        return true;
    }

    /** The session is ending or being replaced: no answer may act. */
    void invalidate() { pending = -1; since = -1; }
}
