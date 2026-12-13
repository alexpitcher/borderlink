package io.github.alexpitcher.borderlink.core.policy;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationRegistry;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;

import java.util.List;
import java.util.Optional;

/**
 * Pure, deterministic immigration policy. Ordered checks; the first failing check produces the refusal.
 *
 * <p>Order matters and is documented because it determines which reason a passenger sees when several apply
 * (most fundamental problem first). There is one evaluator: visas, travel authorizations, agreements and residence rules are
 * resolved by {@link AccessResolver} <em>from</em> here, never in a parallel evaluator.
 *
 * <p>Three clocks are involved and are never mixed: passport validity is in game ticks ({@code nowTick}), authorization and
 * agreement validity and permitted stays are real UTC milliseconds ({@code nowMillis}).
 */
public final class PolicyEngine {

    /** Everything an evaluation reads. {@code nowMillis} is the real UTC clock; 0 where there is none (legacy callers). */
    public record Context(Definitions defs, PassportRegistry passports, ImmigrationRegistry immigration, long nowTick, long nowMillis) {}

    /** Legacy entry point: evaluates with every country on the policy its legacy entry rules stand for. */
    public Decision evaluate(Stage upTo, Presentation p, Definitions defs, PassportRegistry registry, long nowTick) {
        return evaluate(upTo, p, new Context(defs, registry, new ImmigrationRegistry(), nowTick, 0));
    }

    /** Evaluate all checks up to and including {@code upTo}. */
    public Decision evaluate(Stage upTo, Presentation p, Context ctx) {
        Definitions defs = ctx.defs();
        // --- READER stage: is this a valid, current document presented by its holder? ---
        Optional<Checkpoint> checkpoint = defs.checkpoint(p.checkpointId());
        if (checkpoint.isEmpty()) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);
        Optional<Country> from = defs.country(checkpoint.get().fromCountryId());
        Optional<Country> to = defs.country(checkpoint.get().toCountryId());
        if (from.isEmpty() || to.isEmpty()) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);

        // The authority that runs this checkpoint decides whether a document is needed to pass it at all.
        Country authority = checkpoint.get().authorityCountryId().equals(to.get().id()) ? to.get() : from.get();
        ImmigrationPolicy authPolicy = ctx.immigration().effective(authority);
        long authRevision = ctx.immigration().revision(authority.id());
        DecisionInfo base = new DecisionInfo(authRevision, "", null, 0);

        Decision problem = documentProblem(checkpoint.get(), p, ctx, defs);
        if (problem != null) {
            // Open borders: a missing or unusable document does not stop anyone; they simply pass unrecorded as a named person.
            if (!authPolicy.documentRequired()) return Decision.approveAnonymous(new DecisionInfo(authRevision, "open_borders", null, 0));
            return Decision.deny(problem.reason(), base, problem.args().toArray(new String[0]));
        }
        PassportRecord doc = ctx.passports().get(p.claimedPassportId()).orElseThrow();

        if (upTo == Stage.READER) {
            return Decision.approve(doc.id(), doc.countryId(), base);
        }

        // --- CHAMBER stage ---
        // Departure clearance: the origin's authority only confirms a valid document and its holder (done above); whether
        // the traveller may enter the destination is the destination's decision, taken at its own entry checkpoint.
        if (checkpoint.get().clearance() == Clearance.DEPARTURE) {
            return Decision.approve(doc.id(), doc.countryId(), new DecisionInfo(authRevision, "exit", null, 0));
        }
        // Entry clearance: may this nationality enter the destination, with enough validity left, and on what basis?
        Country destination = to.get();
        Country issuer = defs.country(doc.countryId()).orElseThrow();
        ImmigrationPolicy policy = authPolicy;
        long now = ctx.nowMillis();
        List<Agreement> agreements = ctx.immigration().agreements().activeAt(now);
        AccessResolver.Result r = AccessResolver.resolve(new AccessResolver.Input(destination.id(), policy, authRevision, doc.countryId(),
                doc.holderId(), ctx.immigration().authorizations().forHolder(doc.holderId()), agreements,
                ctx.immigration().restrictions().activeFor(destination.id(), doc.holderId(), now), now));
        if (!r.admitted()) {
            DecisionInfo info = new DecisionInfo(authRevision, "", null, 0);
            String dest = destination.displayName();
            return switch (r.denial()) {
                case ENTRY_NOT_PERMITTED -> Decision.deny(r.denial(), info, dest, issuer.demonym());
                case ENTRY_RESTRICTED -> Decision.deny(r.denial(), info, dest, r.denialArgs().get(0));
                case AUTHORIZATION_EXPIRED, AUTHORIZATION_REVOKED, AUTHORIZATION_EXHAUSTED, AUTHORIZATION_NOT_YET_VALID ->
                        Decision.deny(r.denial(), info, dest);   // the kind is in the BMS record; the message says "travel authorization" so it reads on every display
                default -> Decision.deny(r.denial(), info, dest);
            };
        }
        long required = TimeUnits.daysToTicks(policy.minValidityDays());
        if (required > 0 && doc.expiresAtTick() - ctx.nowTick() < required) {
            return Decision.deny(DenialReason.DOCUMENT_EXPIRES_TOO_SOON, new DecisionInfo(authRevision, "", null, 0), Integer.toString(policy.minValidityDays()));
        }
        return Decision.approve(doc.id(), doc.countryId(), new DecisionInfo(authRevision, r.basis(), r.authorization(), r.stayUntil()));
    }

    /** The first problem with the presented document, as a denial (null = the document is valid, held by its holder and fits the lane). */
    private static Decision documentProblem(Checkpoint checkpoint, Presentation p, Context ctx, Definitions defs) {
        if (p.claimedPassportId() == null) return Decision.deny(DenialReason.NO_DOCUMENT);
        Optional<PassportRecord> found = ctx.passports().get(p.claimedPassportId());
        if (found.isEmpty()) return Decision.deny(DenialReason.UNKNOWN_DOCUMENT);
        PassportRecord doc = found.get();
        if (!doc.holderId().equals(p.presenterId())) return Decision.deny(DenialReason.WRONG_HOLDER);
        if (doc.status() == PassportStatus.REVOKED) return Decision.deny(DenialReason.DOCUMENT_REVOKED);
        if (doc.status() == PassportStatus.REPLACED) return Decision.deny(DenialReason.DOCUMENT_REPLACED);
        if (doc.isExpiredAt(ctx.nowTick())) return Decision.deny(DenialReason.DOCUMENT_EXPIRED);
        if (defs.country(doc.countryId()).isEmpty()) return Decision.deny(DenialReason.ISSUER_UNKNOWN, doc.countryId());
        // Lane category (e.g. "French/EU only"). Checked at the reader so a passenger is not admitted to the wrong lane.
        if (!checkpoint.admitsNationality(doc.countryId())) return Decision.deny(DenialReason.WRONG_LANE, checkpoint.displayName());
        return null;
    }
}
