package io.github.alexpitcher.borderlink.core.model;

import java.util.Objects;
import java.util.UUID;

/**
 * A completed crossing, written only after the passenger was observed past the exit door. Deliberately minimal:
 * pseudonymous UUIDs and ids only, no names, coordinates or timestamps from the real clock.
 */
public record CrossingRecord(UUID txId, UUID passportId, UUID holderId, String checkpointId,
                             String fromCountryId, String toCountryId, long gameTick) {
    public CrossingRecord {
        Objects.requireNonNull(txId, "txId");
        Objects.requireNonNull(passportId, "passportId");
        Objects.requireNonNull(holderId, "holderId");
        Objects.requireNonNull(checkpointId, "checkpointId");
        Objects.requireNonNull(fromCountryId, "fromCountryId");
        Objects.requireNonNull(toCountryId, "toCountryId");
    }
}
