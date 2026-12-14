package io.github.alexpitcher.borderlink.core.booth;

import io.github.alexpitcher.borderlink.core.gate.GateTimings;

/**
 * How long each part of a manual inspection takes, in server ticks (20 per second).
 *
 * <pre>
 *   tap ── handover ── inspect ──(decision)── stamp ── giveBack ── release
 *          └──── processing ────┘             └──── release delay ────┘
 * </pre>
 *
 * The lane's {@link GateTimings} carry only the two sums ({@link #processingTicks()}, {@link #releaseDelayTicks()}); the parts exist for
 * the officer's animation, which is a pure function of how long ago the tap happened.
 */
public record BoothTimings(int handoverTicks, int inspectTicks, int stampTicks, int giveBackTicks) {

    public BoothTimings {
        require(handoverTicks >= 4, "handoverTicks must be >= 4");
        require(inspectTicks >= 1, "inspectTicks must be >= 1");
        require(stampTicks >= 4, "stampTicks must be >= 4");
        require(giveBackTicks >= 4, "giveBackTicks must be >= 4");
    }

    public static BoothTimings defaults() {
        return new BoothTimings(14, 60, 10, 14);
    }

    /** Passport handed over and inspected: what a lane's PROCESSING phase lasts. */
    public int processingTicks() { return handoverTicks + inspectTicks; }

    /** Stamp and return, after the decision and before the lane acts on it. */
    public int releaseDelayTicks() { return stampTicks + giveBackTicks; }

    /** The whole inspection of an accepted passenger. */
    public int totalTicks() { return processingTicks() + releaseDelayTicks(); }

    /** The same lane timings with this booth's processing and release delay. */
    public GateTimings applyTo(GateTimings base) { return base.staffed(processingTicks(), releaseDelayTicks()); }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
