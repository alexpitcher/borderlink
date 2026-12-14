package io.github.alexpitcher.borderlink.core.booth;

import io.github.alexpitcher.borderlink.core.gate.GateTimings;

/**
 * How long each part of a manual inspection takes, in server ticks (20 per second).
 *
 * <pre>
 *   tap ── handover ── inspect ── stamp ── giveBack ── entry opens
 *          └──────────────── pre-admit ────────────────┘
 * </pre>
 *
 * The lane's {@link GateTimings} carry only the sum ({@link #totalTicks()}, its {@code preAdmitTicks}); the parts exist for the officer's
 * animation, which is a pure function of how long ago the tap happened.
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

    /** Passport handed over and inspected. */
    public int processingTicks() { return handoverTicks + inspectTicks; }

    /** Stamp and return of the passport. */
    public int releaseDelayTicks() { return stampTicks + giveBackTicks; }

    /** The whole inspection of an accepted passenger: what the officer takes before the entry door opens. */
    public int totalTicks() { return processingTicks() + releaseDelayTicks(); }

    /** In the chamber, after a person has seen the passport, the lane only runs a short last check. */
    public static final int CHAMBER_CHECK_TICKS = 20;

    /** The same lane timings with this booth's inspection in front of the entry door. */
    public GateTimings applyTo(GateTimings base) { return base.atDesk(totalTicks(), releaseDelayTicks(), Math.min(base.processingTicks(), CHAMBER_CHECK_TICKS)); }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
