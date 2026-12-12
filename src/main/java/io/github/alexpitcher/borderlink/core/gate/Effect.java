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

    record TransactionEnded(UUID txId, UUID playerId, TxOutcome outcome) implements Effect {}
}
