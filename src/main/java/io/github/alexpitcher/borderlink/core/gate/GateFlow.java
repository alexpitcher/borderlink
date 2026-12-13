package io.github.alexpitcher.borderlink.core.gate;

/**
 * Where the passenger presents the passport, which decides the whole sequence of a lane.
 *
 * <p>The flow is not stored: it follows from where the reader physically stands relative to the two door lines
 * ({@code LaneAssembler}), so an installed gate keeps the flow it was built for.
 */
public enum GateFlow {
    /**
     * The original layout: the reader stands beside the <em>entry</em> door line. The passenger scans first, the entry opens for
     * them, they step in, it closes, the checks run, the exit opens. At rest both doors are closed.
     */
    ENTRY_SCAN,
    /**
     * The reader stands inside the checkpoint, beside the <em>exit</em> door line, facing the passenger. At rest the entry is open
     * and the exit closed: the passenger walks in, the entry closes behind them, they present the passport to the reader in the
     * chamber, and the exit opens when they are approved. A refusal reopens the entry so they can walk back out.
     */
    CHAMBER_SCAN
}
