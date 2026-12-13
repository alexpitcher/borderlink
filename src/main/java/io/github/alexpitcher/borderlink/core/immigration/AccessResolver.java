package io.github.alexpitcher.borderlink.core.immigration;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Decides whether a traveller of a given nationality may enter a destination, and on what basis. Pure and deterministic: the same
 * inputs always give the same answer and the same explanation, which is what lets the policy editor preview it exactly as the gate
 * will decide it.
 *
 * <h2>Order of resolution (documented in ADR 0008)</h2>
 * <ol>
 *   <li>Own nationals are admitted (if the policy admits them); they never need an authorization.</li>
 *   <li>An individual restriction in force refuses foreigners.</li>
 *   <li>A usable residence permit admits (if the policy exempts residents).</li>
 *   <li>The country's own rule for the nationality ({@link PolicyResolver}) and any active agreement provision are compared; the
 *       more favourable wins, except that an <em>explicit prohibition of that exact country</em> is never overridden by an
 *       agreement (the editor warns about the contradiction).</li>
 *   <li>The resulting access level is enforced: free movement and visa-free admit; ETA/visa require a usable authorization
 *       (issued by the destination or recognised through an agreement), or a transit allowance; prohibited refuses.</li>
 * </ol>
 */
public final class AccessResolver {

    public static final long DAY_MS = 86_400_000L;
    public static final long HOUR_MS = 3_600_000L;

    private AccessResolver() {}

    /** One line of explanation: a lang-key suffix (under {@code borderlink.imm.step.}) and its arguments. */
    public record Step(String key, List<String> args) {
        public Step { args = List.copyOf(args); }
        static Step of(String key, String... args) { return new Step(key, List.of(args)); }
    }

    /**
     * @param holder        the traveller; null for a hypothetical traveller in a preview (no authorizations, no restrictions)
     * @param held          the traveller's authorizations (all of them; filtering is done here)
     */
    public record Input(String destinationId, ImmigrationPolicy policy, long policyRevision, String nationalityId, UUID holder,
                        List<Authorization> held, List<Agreement> agreements, Optional<Restriction> restriction, long nowMillis) {
        public Input { held = List.copyOf(held); agreements = List.copyOf(agreements); }
    }

    /**
     * What was decided. Exactly one of {@code admitted()} / {@code denial()} is meaningful.
     * @param basis       machine-readable reason for the admission, e.g. {@code visa_free:group:union} (recorded on the ledger event)
     * @param authorization the authorization this entry consumes when completed (null if none)
     * @param stayUntil   real UTC millis the stay is allowed until; 0 = no limit
     */
    public record Result(boolean admitted, Access access, String basis, UUID authorization, long stayUntil, long policyRevision,
                         DenialReason denial, List<String> denialArgs, List<Step> steps) {
        public Result { denialArgs = List.copyOf(denialArgs); steps = List.copyOf(steps); }
    }

    public static Result resolve(Input in) {
        List<Step> steps = new ArrayList<>();
        ImmigrationPolicy p = in.policy();
        long now = in.nowMillis();

        // 1. own nationals
        if (in.nationalityId().equals(in.destinationId())) {
            if (!p.ownNationalsAdmitted()) {
                steps.add(Step.of("own_nationals_not_admitted"));
                return deny(in, Access.PROHIBITED, DenialReason.ENTRY_NOT_PERMITTED, List.of(), steps);
            }
            steps.add(Step.of("own_national"));
            return admit(in, Access.FREE_MOVEMENT, "own_national", null, 0, steps);
        }

        // 2. individual restriction
        if (in.restriction().isPresent() && in.restriction().get().activeAt(now)) {
            steps.add(Step.of("restricted", in.restriction().get().reason()));
            return deny(in, Access.PROHIBITED, DenialReason.ENTRY_RESTRICTED, List.of(in.restriction().get().reason()), steps);
        }

        // 3. resident
        if (p.residentsExempt()) {
            Authorization permit = usable(in, List.of(AuthKind.RESIDENCE)).orElse(null);
            if (permit != null) {
                steps.add(Step.of("resident"));
                return admit(in, Access.FREE_MOVEMENT, "resident", permit.id(), 0, steps);
            }
        }

        // 4. the country's own rule against agreements
        PolicyResolver.Match own = PolicyResolver.match(p, in.nationalityId());
        steps.add(switch (own.source()) {
            case COUNTRY_RULE -> Step.of("country_rule", own.rule().access().key());
            case GROUP_RULE -> Step.of("group_rule", own.key(), own.rule().access().key());
            case FALLBACK -> Step.of("fallback", own.rule().access().key());
        });
        for (String over : own.overriddenGroups()) steps.add(Step.of("group_conflict", own.key(), over));

        Rule rule = own.rule();
        String source = switch (own.source()) {
            case COUNTRY_RULE -> "country:" + own.key();
            case GROUP_RULE -> "group:" + own.key();
            case FALLBACK -> "fallback";
        };
        Provision best = bestProvision(in);
        boolean explicitProhibition = own.source() == PolicyResolver.Source.COUNTRY_RULE && own.rule().access() == Access.PROHIBITED;
        if (best != null) {
            if (explicitProhibition) {
                steps.add(Step.of("agreement_overridden", agreementOf(in, best).id().toString()));
            } else if (Rule.compareFavourability(best.accessRule(), rule) < 0) {
                rule = best.accessRule();
                Agreement ag = agreementOf(in, best);
                source = "agreement:" + ag.id() + "@" + ag.revision();
                steps.add(Step.of("agreement", ag.terms().name(), rule.access().key()));
            }
        }
        int transitHours = Math.max(own.rule().transitHours(), transitHoursFromAgreements(in));

        // 5. enforce
        switch (rule.access()) {
            case FREE_MOVEMENT:
            case VISA_FREE: {
                long until = rule.unlimitedStay() ? 0 : now + rule.stayDays() * DAY_MS;
                return admit(in, rule.access(), rule.access().key() + ":" + source, null, until, steps);
            }
            case ETA_REQUIRED:
                return needAuthorization(in, rule, source, accepted(Access.ETA_REQUIRED), DenialReason.ETA_REQUIRED, transitHours, steps);
            case VISA_REQUIRED:
                return needAuthorization(in, rule, source, accepted(Access.VISA_REQUIRED), DenialReason.VISA_REQUIRED, transitHours, steps);
            default:
                steps.add(Step.of("prohibited"));
                return deny(in, Access.PROHIBITED, DenialReason.ENTRY_NOT_PERMITTED, List.of(), steps);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The kinds of authorization that satisfy an access level (empty where none is needed or none helps). */
    public static List<AuthKind> accepted(Access access) {
        return switch (access) {
            case ETA_REQUIRED -> List.of(AuthKind.ETA, AuthKind.TOURIST_VISA, AuthKind.WORK_VISA);
            case VISA_REQUIRED -> List.of(AuthKind.TOURIST_VISA, AuthKind.WORK_VISA, AuthKind.TRANSIT_VISA);
            default -> List.of();
        };
    }

    private static Result needAuthorization(Input in, Rule rule, String source, List<AuthKind> accepted, DenialReason missing, int transitHours, List<Step> steps) {
        Authorization a = usable(in, accepted).orElse(null);
        if (a != null) {
            steps.add(Step.of("authorization", a.kind().key(), Long.toString(a.validUntil())));
            long until = a.stayDays() == 0 ? 0 : in.nowMillis() + a.stayDays() * DAY_MS;
            return admit(in, rule.access(), "authorization:" + a.kind().key() + ":" + source, a.id(), until, steps);
        }
        if (transitHours > 0) {
            steps.add(Step.of("transit", Integer.toString(transitHours)));
            return admit(in, rule.access(), "transit:" + source, null, in.nowMillis() + transitHours * HOUR_MS, steps);
        }
        // explain the closest thing the traveller does hold, so the refusal says what to do
        Authorization near = nearest(in, accepted);
        if (near != null) {
            DenialReason r = switch (near.statusAt(in.nowMillis())) {
                case REVOKED -> DenialReason.AUTHORIZATION_REVOKED;
                case EXPIRED -> DenialReason.AUTHORIZATION_EXPIRED;
                case EXHAUSTED -> DenialReason.AUTHORIZATION_EXHAUSTED;
                case NOT_YET_VALID -> DenialReason.AUTHORIZATION_NOT_YET_VALID;
                default -> missing;
            };
            steps.add(Step.of("authorization_unusable", near.kind().key(), near.statusAt(in.nowMillis()).name().toLowerCase(java.util.Locale.ROOT)));
            return deny(in, rule.access(), r, List.of(near.kind().key()), steps);
        }
        steps.add(Step.of("authorization_missing", rule.access().key()));
        return deny(in, rule.access(), missing, List.of(), steps);
    }

    /** Usable authorizations of the traveller for this nationality, issued by the destination or recognised: soonest to expire first. */
    private static Optional<Authorization> usable(Input in, List<AuthKind> kinds) {
        return candidates(in, kinds).stream().filter(a -> a.usableAt(in.nowMillis()))
                .min(Comparator.comparingLong(Authorization::validUntil).thenComparing(Authorization::id));
    }

    /** The traveller's most recently issued matching authorization, usable or not. */
    private static Authorization nearest(Input in, List<AuthKind> kinds) {
        return candidates(in, kinds).stream().max(Comparator.comparingLong(Authorization::issuedAt).thenComparing(Authorization::id)).orElse(null);
    }

    private static List<Authorization> candidates(Input in, List<AuthKind> kinds) {
        List<Authorization> out = new ArrayList<>();
        if (in.holder() == null) return out;
        for (Authorization a : in.held()) {
            if (!a.holderId().equals(in.holder()) || !a.nationalityId().equals(in.nationalityId()) || !kinds.contains(a.kind())) continue;
            if (a.issuerCountryId().equals(in.destinationId()) || recognised(in, a.issuerCountryId(), a.kind())) out.add(a);
        }
        return out;
    }

    private static boolean recognised(Input in, String issuer, AuthKind kind) {
        for (Agreement ag : in.agreements()) {
            for (Provision pv : ag.terms().provisions()) {
                if (pv.type() == ProvisionType.RECOGNISE_PERMITS && pv.granter().equals(in.destinationId()) && pv.beneficiary().equals(issuer) && pv.kinds().contains(kind)) return true;
            }
        }
        return false;
    }

    /** The most favourable access provision granted by the destination to this nationality; ties go to the lowest agreement id. */
    private static Provision bestProvision(Input in) {
        Provision best = null;
        UUID bestId = null;
        for (Agreement ag : in.agreements()) {
            for (Provision pv : ag.terms().provisions()) {
                Rule r = pv.accessRule();
                if (r == null || !pv.granter().equals(in.destinationId()) || !pv.beneficiary().equals(in.nationalityId())) continue;
                if (best == null || Rule.compareFavourability(r, best.accessRule()) < 0
                        || (Rule.compareFavourability(r, best.accessRule()) == 0 && ag.id().compareTo(bestId) < 0)) {
                    best = pv;
                    bestId = ag.id();
                }
            }
        }
        return best;
    }

    private static Agreement agreementOf(Input in, Provision pv) {
        Agreement found = null;
        for (Agreement ag : in.agreements()) {
            if (ag.terms().provisions().contains(pv) && (found == null || ag.id().compareTo(found.id()) < 0)) found = ag;
        }
        return found;
    }

    private static int transitHoursFromAgreements(Input in) {
        int h = 0;
        for (Agreement ag : in.agreements()) {
            for (Provision pv : ag.terms().provisions()) {
                if (pv.type() == ProvisionType.TRANSIT && pv.granter().equals(in.destinationId()) && pv.beneficiary().equals(in.nationalityId())) h = Math.max(h, pv.transitHours());
            }
        }
        return h;
    }

    private static Result admit(Input in, Access access, String basis, UUID auth, long until, List<Step> steps) {
        return new Result(true, access, basis, auth, until, in.policyRevision(), null, List.of(), steps);
    }

    private static Result deny(Input in, Access access, DenialReason reason, List<String> args, List<Step> steps) {
        return new Result(false, access, "", null, 0, in.policyRevision(), reason, args, steps);
    }
}
