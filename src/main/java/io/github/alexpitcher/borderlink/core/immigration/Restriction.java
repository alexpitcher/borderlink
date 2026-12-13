package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Objects;
import java.util.UUID;

/**
 * An individual entry restriction one country placed on one person: reasoned, optionally time-limited, auditable and
 * reversible. It only refuses new entries into that country; it never traps anyone and is never applied to events in the past.
 *
 * @param untilMillis 0 = until lifted
 * @param liftedAt    0 while in force
 */
public record Restriction(UUID id, String countryId, UUID holderId, String holderName, String reason, long createdAt, long untilMillis,
                          String createdBy, long liftedAt, String liftedBy) {

    public Restriction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(countryId, "countryId");
        Objects.requireNonNull(holderId, "holderId");
        holderName = holderName == null ? "" : holderName;
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("a restriction needs a reason");
        if (reason.length() > 120) throw new IllegalArgumentException("reason is at most 120 characters");
        createdBy = createdBy == null ? "" : createdBy;
        liftedBy = liftedBy == null ? "" : liftedBy;
    }

    public boolean activeAt(long nowMillis) { return liftedAt == 0 && (untilMillis == 0 || nowMillis < untilMillis); }

    public Restriction lifted(long nowMillis, String by) {
        return liftedAt > 0 ? this : new Restriction(id, countryId, holderId, holderName, reason, createdAt, untilMillis, createdBy, Math.max(1, nowMillis), by);
    }
}
