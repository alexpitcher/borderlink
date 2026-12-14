package io.github.alexpitcher.borderlink.client;

/**
 * The clock for purely cosmetic client animation (door leaves, flag cloth): client ticks since start-up, standing still while the game
 * is paused. Deliberately not {@code Level.getGameTime()}: the server overwrites the client's copy of that every second, so on a server
 * running below 20 TPS it jumps backwards, which made door leaves skip to their end position and flag cloth rewind (#59).
 */
public final class AnimationClock {

    private static long ticks;

    private AnimationClock() {}

    /** One client tick has passed. */
    public static void tick(boolean paused) {
        if (!paused) ticks++;
    }

    /** Now, in ticks including the partial tick. Only meaningful compared with other readings of this clock. */
    public static float now(float partialTick) {
        return ticks + partialTick;
    }
}
