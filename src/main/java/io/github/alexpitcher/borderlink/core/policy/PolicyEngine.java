package io.github.alexpitcher.borderlink.core.policy;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;

import java.util.Optional;

/**
 * Pure, deterministic immigration policy. Ordered checks; the first failing check produces the refusal.
 *
 * <p>Order matters and is documented because it determines which reason a passenger sees when several apply
 * (most fundamental problem first). Later issues add rules (visas, residency) by inserting checks here, not by
 * creating a parallel evaluator.
 */
public final class PolicyEngine {

    /** Evaluate all checks up to and including {@code upTo}. */
    public Decision evaluate(Stage upTo, Presentation p, Definitions defs, PassportRegistry registry, long nowTick) {
        // --- READER stage: is this a valid, current document presented by its holder? ---
        Optional<Checkpoint> checkpoint = defs.checkpoint(p.checkpointId());
        if (checkpoint.isEmpty()) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);
        Optional<Country> from = defs.country(checkpoint.get().fromCountryId());
        Optional<Country> to = defs.country(checkpoint.get().toCountryId());
        if (from.isEmpty() || to.isEmpty()) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);

        if (p.claimedPassportId() == null) return Decision.deny(DenialReason.NO_DOCUMENT);
        Optional<PassportRecord> found = registry.get(p.claimedPassportId());
        if (found.isEmpty()) return Decision.deny(DenialReason.UNKNOWN_DOCUMENT);
        PassportRecord doc = found.get();

        if (!doc.holderId().equals(p.presenterId())) return Decision.deny(DenialReason.WRONG_HOLDER);
        if (doc.status() == PassportStatus.REVOKED) return Decision.deny(DenialReason.DOCUMENT_REVOKED);
        if (doc.status() == PassportStatus.REPLACED) return Decision.deny(DenialReason.DOCUMENT_REPLACED);
        if (doc.isExpiredAt(nowTick)) return Decision.deny(DenialReason.DOCUMENT_EXPIRED);
        Optional<Country> issuer = defs.country(doc.countryId());
        if (issuer.isEmpty()) return Decision.deny(DenialReason.ISSUER_UNKNOWN, doc.countryId());

        // Lane category (e.g. "French/EU only"). Checked at the reader so a passenger is not admitted to the wrong lane.
        if (!checkpoint.get().admitsNationality(doc.countryId())) {
            return Decision.deny(DenialReason.WRONG_LANE, checkpoint.get().displayName());
        }

        if (upTo == Stage.READER) {
            return Decision.approve(doc.id(), doc.countryId());
        }

        // --- CHAMBER stage ---
        // Departure clearance: the origin's authority only confirms a valid document and its holder (done above); whether
        // the traveller may enter the destination is the destination's decision, taken at its own entry checkpoint.
        if (checkpoint.get().clearance() == io.github.alexpitcher.borderlink.core.model.Clearance.DEPARTURE) {
            return Decision.approve(doc.id(), doc.countryId());
        }
        // Entry clearance: may this nationality enter the destination, with enough validity left?
        Country destination = to.get();
        EntryPolicy entry = destination.entry();
        boolean ownNational = doc.countryId().equals(destination.id());
        boolean admitted;
        if (ownNational) {
            admitted = entry.allowOwnNationals();
        } else {
            admitted = switch (entry.mode()) {
                case OPEN -> true;
                case NATIONALS_ONLY -> false;
                case AGREEMENTS -> entry.visaFreeFrom().contains(doc.countryId());
            };
        }
        if (!admitted) {
            return Decision.deny(DenialReason.ENTRY_NOT_PERMITTED, destination.displayName(), issuer.get().demonym());
        }
        long required = TimeUnits.daysToTicks(entry.minValidityDays());
        if (required > 0 && doc.expiresAtTick() - nowTick < required) {
            return Decision.deny(DenialReason.DOCUMENT_EXPIRES_TOO_SOON, Integer.toString(entry.minValidityDays()));
        }
        return Decision.approve(doc.id(), doc.countryId());
    }
}
