package io.github.alexpitcher.borderlink.core.border;

/**
 * How a recorded border attempt ended. Only {@link #CLEARED} means the passenger actually passed the exit door; the other three are
 * kept apart on purpose because an administrator reads them differently.
 */
public enum Outcome {
    /** The authority cleared the passenger and they were then seen past the exit door. */
    CLEARED,
    /** The authority said no (at the reader or in the chamber); {@code reason} holds the denial. */
    REFUSED,
    /** The attempt was cut short by something that is not the passenger's choice: server restart, fault, reset, disconnect. */
    INTERRUPTED,
    /** The passenger did not go through with it: they did not step in, or did not walk out after being cleared. */
    ABANDONED;

    public boolean isCompleted() { return this == CLEARED; }
}
