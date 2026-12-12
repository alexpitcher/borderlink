package io.github.alexpitcher.borderlink.core;

/** World time helpers. All BorderLink time is measured in server game ticks (monotonic, survives restarts). */
public final class TimeUnits {
    /** One in-game day. Document validity is expressed in these. */
    public static final long TICKS_PER_DAY = 24_000L;

    private TimeUnits() {}

    public static long dayOf(long gameTick) {
        return Math.floorDiv(gameTick, TICKS_PER_DAY);
    }

    public static long daysToTicks(long days) {
        return Math.multiplyExact(days, TICKS_PER_DAY);
    }
}
