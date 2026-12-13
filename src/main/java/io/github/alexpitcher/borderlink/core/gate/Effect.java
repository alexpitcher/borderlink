package io.github.alexpitcher.borderlink.core.gate;

import java.util.List;
import java.util.UUID;

/** Side effects requested by the state machine; the world adapter performs them. */
public sealed interface Effect {

    enum Cue { SCAN_ACCEPTED, SCAN_REFUSED, APPROVED, REFUSED }

    /** Edge-triggered request to move a door. The adapter additionally re-asserts targets every tick. */
    record DoorCommand(Door door, DoorTarget target) implements Effect {}

    /** Message to the passenger. {@code key} is a lang key. */
    record Notify(UUID player, String key, List<String> args, boolean refusal) implements Effect {
        public Notify { args = List.copyOf(args); }
    }

    record PlayCue(Cue cue) implements Effect {}

    /** The passenger has been seen past the exit door: write the crossing. Idempotent by {@code txId}. */
    record RecordCrossing(UUID txId, UUID passportId, UUID playerId) implements Effect {}

    /**
     * The transaction finished without a crossing (or, for COMPLETED, after one). {@code detail} is a stable machine key that
     * refines the outcome: the denial reason for REFUSED, empty otherwise.
     */
    record TransactionEnded(UUID txId, UUID playerId, UUID passportId, TxOutcome outcome, String detail) implements Effect {
        public TransactionEnded { detail = detail == null ? "" : detail; }

        public TransactionEnded(UUID txId, UUID playerId, TxOutcome outcome) { this(txId, playerId, null, outcome, ""); }

        public TransactionEnded(UUID txId, UUID playerId, TxOutcome outcome, String detail) { this(txId, playerId, null, outcome, detail); }
    }

    /**
     * A tap at the reader was refused before anything started (no document, expired, wrong lane ...). There is no transaction, so
     * {@code attemptId} is the id the request carried: it makes the resulting event idempotent like any other.
     */
    record ScanRefused(UUID attemptId, UUID playerId, UUID passportId, io.github.alexpitcher.borderlink.core.policy.DenialReason reason) implements Effect {}
}
