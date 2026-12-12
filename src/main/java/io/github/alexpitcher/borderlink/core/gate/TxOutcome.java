package io.github.alexpitcher.borderlink.core.gate;

public enum TxOutcome {
    /** Passenger crossed; crossing recorded. */
    COMPLETED,
    /** Policy refused the passenger inside the gate. */
    REFUSED,
    /** Passenger did not step in / walk out in time. */
    TIMED_OUT,
    /** Passenger went offline, died, or left the lane unexpectedly. */
    DISCONNECTED,
    /** Server restart / chunk reload interrupted the transaction. */
    INTERRUPTED,
    /** Lane went out of service mid-transaction. */
    FAULT,
    /** Operator reset or emergency override. */
    RESET
}
