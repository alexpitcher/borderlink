package io.github.alexpitcher.borderlink.core.gate;

/**
 * Phases of one lane. The invariant the whole machine protects: <b>whenever someone is inside the chamber, at
 * least one door is (or is becoming) open on the side they entered from</b>, so nobody is ever trapped.
 */
public enum GatePhase {
    /** Lane geometry invalid or definitions missing. Doors stay shut unless someone is inside (then the entry opens). */
    OUT_OF_SERVICE,
    /** Both doors closed, ready for a scan. */
    IDLE,
    /** Entry open for one admitted passenger who has not yet settled inside. */
    ADMITTING,
    /** Passenger inside; entry door closing. */
    SECURING,
    /**
     * {@link GateFlow#CHAMBER_SCAN} only: one passenger stands in the chamber behind the closed entry and has not yet presented a
     * passport. Bounded by a timeout, after which the entry reopens.
     */
    AWAITING_PASSPORT,
    /** Both doors closed; identity/eligibility checks running. */
    PROCESSING,
    /** Approved; exit door opening. */
    OPENING_EXIT,
    /** Exit open; waiting until the passenger is observed beyond it. */
    EXIT_OPEN,
    /** Refused, interrupted or reset; entry door opening so the passenger can walk back out. */
    OPENING_RETURN,
    /** Entry open; waits until the chamber is empty, then resets. */
    RETURN_OPEN,
    /** Closing whichever door is open; then IDLE. */
    RESETTING,
    /** Operator/redstone override: both doors open until released. */
    EMERGENCY
}
