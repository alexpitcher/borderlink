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
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;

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
    public record Context(Definitions defs, PassportRegistry passports, ImmigrationRegistry immigration, long nowTick, long nowMillis,
                          java.util.function.Predicate<String> recognisesIssuer) {
        /** Every issuer is recognised (the checkpoint is not in a network that restricts which passports it takes). */
        public Context(Definitions defs, PassportRegistry passports, ImmigrationRegistry immigration, long nowTick, long nowMillis) {
            this(defs, passports, immigration, nowTick, nowMillis, id -> true);
        }
    }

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
        // A departure to any country (#258) has no destination country to look up; only the origin decides.
        boolean anyDestination = checkpoint.get().anyDestination();
        if (from.isEmpty() || (to.isEmpty() && !anyDestination)) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);

        // The authority that runs this checkpoint decides whether a document is needed to pass it at all.
        Country authority = !anyDestination && checkpoint.get().authorityCountryId().equals(to.get().id()) ? to.get() : from.get();
        ImmigrationPolicy authPolicy = ctx.immigration().effective(authority);
        long authRevision = ctx.immigration().revision(authority.id());
        DecisionInfo base = new DecisionInfo(authRevision, "", null, 0);

        Decision problem = documentProblem(checkpoint.get(), p, ctx, defs, authority.id());
        if (problem != null) {
            // Open borders: a missing or merely unusable document (none, unknown, expired, replaced...) does not stop anyone; they simply pass
            // unrecorded as a named person. A document that is deliberately presented and is someone else's, revoked or blacklisted is a security
            // matter and is refused even then (#65).
            if (!authPolicy.documentRequired() && SecurityAlarm.classify(problem.reason()).isEmpty()) return Decision.approveAnonymous(new DecisionInfo(authRevision, "open_borders", null, 0));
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
        return entry(to.get(), defs.country(doc.countryId()).orElseThrow(), doc, authPolicy, authRevision, ctx).decision();
    }

    /**
     * The entry decision (may this passport's nationality enter {@code destination}, with enough validity left, and on what basis)
     * together with the explanation steps. Shared by the gate ({@code CHAMBER} stage) and the pre-travel preview, so a preview can
     * never say something the gate would not.
     */
    private record Entry(Decision decision, AccessResolver.Result access) {}

    private static Entry entry(Country destination, Country issuer, PassportRecord doc, ImmigrationPolicy policy, long authRevision, Context ctx) {
        long now = ctx.nowMillis();
        List<Agreement> agreements = ctx.immigration().agreements().activeAt(now);
        AccessResolver.Result r = AccessResolver.resolve(new AccessResolver.Input(destination.id(), policy, authRevision, doc.countryId(),
                doc.holderId(), ctx.immigration().authorizations().forHolder(doc.holderId()), agreements,
                ctx.immigration().restrictions().activeFor(destination.id(), doc.holderId(), now), now));
        if (!r.admitted()) {
            DecisionInfo info = new DecisionInfo(authRevision, "", null, 0);
            String dest = destination.displayName();
            return new Entry(switch (r.denial()) {
                case ENTRY_NOT_PERMITTED -> Decision.deny(r.denial(), info, dest, issuer.demonym());
                case ENTRY_RESTRICTED -> Decision.deny(r.denial(), info, dest, r.denialArgs().get(0));
                case AUTHORIZATION_EXPIRED, AUTHORIZATION_REVOKED, AUTHORIZATION_EXHAUSTED, AUTHORIZATION_NOT_YET_VALID ->
                        Decision.deny(r.denial(), info, dest);   // the kind is in the BMS record; the message says "travel authorization" so it reads on every display
                default -> Decision.deny(r.denial(), info, dest);
            }, r);
        }
        long required = TimeUnits.daysToTicks(policy.minValidityDays());
        if (required > 0 && doc.expiresAtTick() - ctx.nowTick() < required) {
            return new Entry(Decision.deny(DenialReason.DOCUMENT_EXPIRES_TOO_SOON, new DecisionInfo(authRevision, "", null, 0), Integer.toString(policy.minValidityDays())), r);
        }
        return new Entry(Decision.approve(doc.id(), doc.countryId(), new DecisionInfo(authRevision, r.basis(), r.authorization(), r.stayUntil())), r);
    }

    /**
     * What would happen if this passport's holder presented it at an entry checkpoint of {@code destinationId} right now, with the
     * explanation. <b>Information only</b>: nothing is consumed or recorded, it is not a reservation, and the real gate decides
     * again (with that moment's policy, documents and authorizations) when the passport is scanned.
     *
     * @param problem  the document problem (expired, revoked, replaced, unknown issuer) when the document itself is unusable, else null
     * @param access   how the destination's policy sees this nationality (null when the document itself is unusable)
     */
    public record Preview(boolean admitted, DenialReason denial, List<String> denialArgs, DecisionInfo info, AccessResolver.Result access) {}

    public Preview preview(PassportRecord doc, String destinationId, Context ctx) {
        Optional<Country> dest = ctx.defs().country(destinationId);
        if (dest.isEmpty()) return new Preview(false, DenialReason.CHECKPOINT_UNAVAILABLE, List.of(), new DecisionInfo(0, "", null, 0), null);
        ImmigrationPolicy policy = ctx.immigration().effective(dest.get());
        long rev = ctx.immigration().revision(dest.get().id());
        DenialReason problem = documentProblem(doc, dest.get().id(), ctx);
        if (problem != null) {
            // Open borders: an unusable document does not stop anyone, but a revoked or blacklisted one is still refused (#65).
            if (!policy.documentRequired() && SecurityAlarm.classify(problem).isEmpty()) return new Preview(true, null, List.of(), new DecisionInfo(rev, "open_borders", null, 0), null);
            return new Preview(false, problem, problem == DenialReason.ISSUER_UNKNOWN ? List.of(doc.countryId())
                    : problem == DenialReason.OTHER_NETWORK ? List.of(ctx.defs().country(doc.countryId()).map(Country::displayName).orElse(doc.countryId())) : List.of(), new DecisionInfo(rev, "", null, 0), null);
        }
        Country issuer = ctx.defs().country(doc.countryId()).orElseThrow();
        Entry e = entry(dest.get(), issuer, doc, policy, rev, ctx);
        Decision d = e.decision();
        return new Preview(d.approved(), d.approved() ? null : d.reason(), d.approved() ? List.<String>of() : d.args(), d.info(), e.access());
    }

    private static DenialReason documentProblem(PassportRecord doc, String authorityId, Context ctx) {
        if (doc.status() == PassportStatus.REVOKED) return DenialReason.DOCUMENT_REVOKED;
        if (ctx.immigration().blacklist().activeFor(authorityId, doc.id(), ctx.nowMillis()).isPresent()) return DenialReason.DOCUMENT_BLACKLISTED;
        if (doc.status() == PassportStatus.REPLACED) return DenialReason.DOCUMENT_REPLACED;
        if (doc.isExpiredAt(ctx.nowTick())) return DenialReason.DOCUMENT_EXPIRED;
        if (ctx.defs().country(doc.countryId()).isEmpty()) return DenialReason.ISSUER_UNKNOWN;
        if (!ctx.recognisesIssuer().test(doc.countryId())) return DenialReason.OTHER_NETWORK;
        return null;
    }

    /**
     * The first problem with the presented document, as a denial (null = the document is valid, held by its holder and fits the lane).
     * Priority when several apply, most serious first: no document, unknown document, WRONG HOLDER, REVOKED by its issuer, BLACKLISTED by the checkpoint's
     * authority, replaced, expired, unknown issuer, issuer of another dimension's network, wrong lane. The three security reasons come before the ordinary ones, so an expired passport that is
     * also blacklisted is a security incident.
     */
    private static Decision documentProblem(Checkpoint checkpoint, Presentation p, Context ctx, Definitions defs, String authorityId) {
        if (p.claimedPassportId() == null) return Decision.deny(DenialReason.NO_DOCUMENT);
        Optional<PassportRecord> found = ctx.passports().get(p.claimedPassportId());
        if (found.isEmpty()) return Decision.deny(DenialReason.UNKNOWN_DOCUMENT);
        PassportRecord doc = found.get();
        if (!doc.holderId().equals(p.presenterId())) return Decision.deny(DenialReason.WRONG_HOLDER);
        if (doc.status() == PassportStatus.REVOKED) return Decision.deny(DenialReason.DOCUMENT_REVOKED);
        if (ctx.immigration().blacklist().activeFor(authorityId, doc.id(), ctx.nowMillis()).isPresent()) return Decision.deny(DenialReason.DOCUMENT_BLACKLISTED);
        if (doc.status() == PassportStatus.REPLACED) return Decision.deny(DenialReason.DOCUMENT_REPLACED);
        if (doc.isExpiredAt(ctx.nowTick())) return Decision.deny(DenialReason.DOCUMENT_EXPIRED);
        if (defs.country(doc.countryId()).isEmpty()) return Decision.deny(DenialReason.ISSUER_UNKNOWN, doc.countryId());
        if (!ctx.recognisesIssuer().test(doc.countryId())) return Decision.deny(DenialReason.OTHER_NETWORK, defs.country(doc.countryId()).map(Country::displayName).orElse(doc.countryId()));
        // Lane category (e.g. "French/EU only"). Checked at the reader so a passenger is not admitted to the wrong lane.
        if (!checkpoint.admitsNationality(doc.countryId())) return Decision.deny(DenialReason.WRONG_LANE, checkpoint.displayName());
        return null;
    }
}
