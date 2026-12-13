package io.github.alexpitcher.borderlink.core.immigration;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A visa, electronic travel authorization (ETA) or residence permit: an authoritative server record, never an item. It is bound to a
 * holder (player UUID) and the nationality it was issued for, so replacing a passport does not lose it and another player's
 * passport can never use it.
 *
 * <p>All times are real UTC epoch milliseconds. This is deliberately different from passport validity, which is counted in
 * in-game days (server ticks): see ADR 0008.
 *
 * @param entries      1 = single entry, n = at most n entries, 0 = unlimited
 * @param stayDays     real days of stay per entry; 0 = no limit
 * @param used         completed entries that consumed it
 * @param consumedTx   the most recent transaction ids that consumed it (idempotency); at most {@link #KEEP_TX}
 * @param revokedAt    0 while not revoked
 * @param policyRevision the issuing country's policy revision when it was issued
 */
public record Authorization(UUID id, AuthKind kind, String issuerCountryId, UUID holderId, String holderName, String nationalityId,
                            long issuedAt, long validFrom, long validUntil, int stayDays, int entries, int used, List<UUID> consumedTx,
                            long revokedAt, String revokedBy, String revokedReason, long policyRevision) {

    public static final int KEEP_TX = 100;

    public enum Status { ACTIVE, NOT_YET_VALID, EXPIRED, EXHAUSTED, REVOKED }

    public Authorization {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(issuerCountryId, "issuerCountryId");
        Objects.requireNonNull(holderId, "holderId");
        Objects.requireNonNull(nationalityId, "nationalityId");
        holderName = holderName == null ? "" : holderName;
        if (validUntil <= validFrom) throw new IllegalArgumentException("validUntil must be after validFrom");
        if (entries < 0 || used < 0) throw new IllegalArgumentException("entries/used must be >= 0");
        consumedTx = List.copyOf(consumedTx);
        revokedBy = revokedBy == null ? "" : revokedBy;
        revokedReason = revokedReason == null ? "" : revokedReason;
    }

    public Status statusAt(long nowMillis) {
        if (revokedAt > 0) return Status.REVOKED;
        if (entries > 0 && used >= entries) return Status.EXHAUSTED;
        if (nowMillis >= validUntil) return Status.EXPIRED;
        if (nowMillis < validFrom) return Status.NOT_YET_VALID;
        return Status.ACTIVE;
    }

    public boolean usableAt(long nowMillis) { return statusAt(nowMillis) == Status.ACTIVE; }

    /** Entries still available; {@code -1} = unlimited. */
    public int remaining() { return entries == 0 ? -1 : Math.max(0, entries - used); }

    public boolean hasConsumed(UUID txId) { return consumedTx.contains(txId); }

    /** The same record after one completed entry by {@code txId}; a transaction already counted changes nothing. */
    public Authorization consumed(UUID txId) {
        if (hasConsumed(txId)) return this;
        java.util.ArrayList<UUID> tx = new java.util.ArrayList<>(consumedTx);
        tx.add(txId);
        while (tx.size() > KEEP_TX) tx.remove(0);
        int nextUsed = entries > 0 ? Math.min(entries, used + 1) : used + 1;
        return new Authorization(id, kind, issuerCountryId, holderId, holderName, nationalityId, issuedAt, validFrom, validUntil,
                stayDays, entries, nextUsed, tx, revokedAt, revokedBy, revokedReason, policyRevision);
    }

    public Authorization revoked(long nowMillis, String by, String reason) {
        if (revokedAt > 0) return this;
        return new Authorization(id, kind, issuerCountryId, holderId, holderName, nationalityId, issuedAt, validFrom, validUntil,
                stayDays, entries, used, consumedTx, Math.max(1, nowMillis), by, reason, policyRevision);
    }
}
