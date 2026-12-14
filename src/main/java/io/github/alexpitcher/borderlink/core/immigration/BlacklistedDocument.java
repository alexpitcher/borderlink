package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Objects;
import java.util.UUID;

/**
 * One authority's reversible refusal of one passport (#65). It is scoped to the country whose checkpoints enforce it: Borealis can blacklist an
 * Aurelia passport at Borealis checkpoints (entry <em>and</em> departure checks it runs) without touching the issuer's record or any other
 * country's policy. It is not a revocation (the issuer's permanent, global invalidation) and not a person restriction (about a person, not a document).
 * A blacklisted passport is refused and treated as a security incident; it is never confiscated.
 *
 * @param authorityCountryId the enforcing country (the checkpoint's authority)
 * @param passportSerial     copied when listed, so history stays readable if the passport later changes
 * @param untilMillis        0 = until lifted
 * @param liftedAt           0 while in force
 */
public record BlacklistedDocument(UUID id, String authorityCountryId, UUID passportId, String passportSerial, String holderName, String reason,
                                  long createdAt, long untilMillis, String createdBy, long liftedAt, String liftedBy) {

    public BlacklistedDocument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(authorityCountryId, "authorityCountryId");
        Objects.requireNonNull(passportId, "passportId");
        passportSerial = passportSerial == null ? "" : passportSerial;
        holderName = holderName == null ? "" : holderName;
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("a blacklisting needs a reason");
        if (reason.length() > 120) throw new IllegalArgumentException("reason is at most 120 characters");
        createdBy = createdBy == null ? "" : createdBy;
        liftedBy = liftedBy == null ? "" : liftedBy;
    }

    public boolean activeAt(long nowMillis) { return liftedAt == 0 && (untilMillis == 0 || nowMillis < untilMillis); }

    public BlacklistedDocument lifted(long nowMillis, String by) {
        return liftedAt > 0 ? this : new BlacklistedDocument(id, authorityCountryId, passportId, passportSerial, holderName, reason, createdAt, untilMillis,
                createdBy, Math.max(1, nowMillis), by);
    }
}
