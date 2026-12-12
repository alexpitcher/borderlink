package io.github.alexpitcher.borderlink.core.geometry;

/** Where a passenger is relative to a lane. */
public enum Zone {
    /** Between the two doors. */
    CHAMBER,
    /** Beyond the exit door, i.e. on the destination side. */
    EXIT_SIDE,
    /** Anywhere else (including the approach side). */
    OTHER
}
