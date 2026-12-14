package io.github.alexpitcher.borderlink.core.gate;

/** All gate timing, in server ticks (20 per second). Configurable per world; see docs/admin-guide.md. */
public record GateTimings(int admitTimeoutTicks, int admitDwellTicks, int processingTicks, int doorTicks,
                          int exitDwellTicks, int exitTimeoutTicks, int clearDwellTicks, int egressDwellTicks,
                          int displayHoldTicks, int releaseDelayTicks) {

    /** A lane that acts on its decision at once (every automated gate). */
    public GateTimings(int admitTimeoutTicks, int admitDwellTicks, int processingTicks, int doorTicks,
                       int exitDwellTicks, int exitTimeoutTicks, int clearDwellTicks, int egressDwellTicks, int displayHoldTicks) {
        this(admitTimeoutTicks, admitDwellTicks, processingTicks, doorTicks, exitDwellTicks, exitTimeoutTicks, clearDwellTicks,
                egressDwellTicks, displayHoldTicks, 0);
    }

    public GateTimings {
        require(admitTimeoutTicks >= 20, "admitTimeoutTicks must be >= 20");
        require(admitDwellTicks >= 1, "admitDwellTicks must be >= 1");
        require(processingTicks >= 1, "processingTicks must be >= 1");
        require(doorTicks >= 1, "doorTicks must be >= 1");
        require(exitDwellTicks >= 1, "exitDwellTicks must be >= 1");
        require(exitTimeoutTicks >= 20, "exitTimeoutTicks must be >= 20");
        require(clearDwellTicks >= 1, "clearDwellTicks must be >= 1");
        require(egressDwellTicks >= 1, "egressDwellTicks must be >= 1");
        require(displayHoldTicks >= 0, "displayHoldTicks must be >= 0");
        require(releaseDelayTicks >= 0, "releaseDelayTicks must be >= 0");
    }

    /**
     * The timings of a staffed booth: the passport is handed over and inspected during {@code processingTicks}, and after the decision the
     * lane waits {@code releaseDelayTicks} (stamp and return of the passport) before it acts on it.
     */
    public GateTimings staffed(int inspectionTicks, int releaseDelayTicks) {
        return new GateTimings(admitTimeoutTicks, admitDwellTicks, inspectionTicks, doorTicks, exitDwellTicks, exitTimeoutTicks,
                clearDwellTicks, egressDwellTicks, displayHoldTicks, releaseDelayTicks);
    }

    public static GateTimings defaults() {
        return new GateTimings(
                200, // 10 s for the admitted passenger to step in
                8,   // must stand inside for 0.4 s before the entry closes
                60,  // 3 s of "checking"
                16,  // door animation, 0.8 s (long enough to read as a moving barrier)
                5,   // must be seen beyond the exit for 0.25 s to count as crossed
                300, // 15 s to walk out of an open exit
                10,  // chamber must be empty 0.5 s before a door closes behind a leaver
                5,   // an unexpected occupant must be seen 0.25 s before egress
                60   // reader refusal stays on the display 3 s
        );   // no release delay: an automated gate acts on its decision at once
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
