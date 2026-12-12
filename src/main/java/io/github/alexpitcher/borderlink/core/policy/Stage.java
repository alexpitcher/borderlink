package io.github.alexpitcher.borderlink.core.policy;

/** Policy checks run in two stages, mirroring a real e-gate: a document read at the reader, then the chamber check. */
public enum Stage {
    /** Cheap document checks at the reader pedestal. A failure refuses admission; no door opens. */
    READER,
    /** Full evaluation (document + destination policy) while the passenger is inside the gate. */
    CHAMBER
}
