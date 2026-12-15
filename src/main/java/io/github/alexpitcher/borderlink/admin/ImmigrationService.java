package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.immigration.Held;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument;
import io.github.alexpitcher.borderlink.core.immigration.AgreementRegistry;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Offer;
import io.github.alexpitcher.borderlink.core.immigration.Restriction;
import io.github.alexpitcher.borderlink.core.immigration.Row;
import io.github.alexpitcher.borderlink.core.immigration.Subject;
import io.github.alexpitcher.borderlink.core.immigration.Terms;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Everything an administrator or a traveller can DO in the immigration system, as one server-side surface: edit a country's
 * policy, propose / accept / amend / leave an agreement, apply for an authorization, revoke it, restrict a person.
 *
 * <p>Rules that hold for every operation:
 * <ul>
 *   <li><b>Country-scoped authority.</b> An action on a country needs {@link Actor#canAdminister}. A country the actor cannot
 *       administer and a country that does not exist fail identically ({@code err.denied}), so ids cannot be probed.</li>
 *   <li><b>Nobody grants on behalf of another country.</b> A proposer accepts only for the countries it administers; every other
 *       party must accept by an explicit action of its own administrators. An agreement takes effect only when every party has.</li>
 *   <li><b>Everything that changes the rules is audited</b> (who, when, which countries), in the territory audit log.</li>
 *   <li><b>Time.</b> Authorizations, agreements and restrictions use real UTC time ({@code nowMillis}); passport validity is the
 *       game clock ({@code nowTick}). The two are never converted into one another.</li>
 * </ul>
 */
public final class ImmigrationService {

    /** @param key message key ({@code borderlink.imm.ok.*} / {@code borderlink.imm.err.*}); @param id the record created or changed, when there is one */
    public record Result(boolean ok, String key, List<String> args, UUID id) {
        static Result ok(String key, UUID id, String... args) { return new Result(true, "borderlink.imm.ok." + key, List.of(args), id); }
        static Result ok(String key, String... args) { return ok(key, null, args); }
        static Result fail(String key, String... args) { return new Result(false, "borderlink.imm.err." + key, List.of(args), null); }
    }

    private ImmigrationService() {}

    // ------------------------------------------------------------------ scope

    private static Optional<Country> administered(BorderLinkData data, Actor actor, String countryId) {
        if (countryId == null || !actor.canAdminister(countryId)) return Optional.empty();
        return data.definitions().country(countryId);
    }

    private static void audit(BorderLinkData data, Actor actor, long now, String summary, String... countries) {
        data.territory().audit().add(now, actor.id(), actor.name(), summary, java.util.Arrays.stream(countries).filter(c -> c != null && !c.isEmpty()).toList());
    }

    private static String name(BorderLinkData data, String countryId) { return data.definitions().country(countryId).map(Country::displayName).orElse(countryId); }

    // ------------------------------------------------------------------ policy

    /**
     * Save a country's immigration policy. {@code expectedRevision} is the revision the editor loaded; if someone else saved in
     * between the save is refused rather than silently overwriting their work. Identical content is a no-op (no revision).
     */
    public static Result savePolicy(BorderLinkData data, Actor actor, String countryId, ImmigrationPolicy draft, long expectedRevision, long nowMillis) {
        Country c = administered(data, actor, countryId).orElse(null);
        if (c == null) return Result.fail("denied");
        if (data.immigration().revision(countryId) != expectedRevision) return Result.fail("stale_policy");
        String problem = validate(data, draft);
        if (problem != null) return Result.fail(problem);
        draft = draft.relabelled(countryId);   // the label never claims a preset the rules are not
        long before = data.immigration().revision(countryId);
        long after = data.immigration().save(c, draft, nowMillis, actor.name());
        if (after != before) audit(data, actor, nowMillis, "saved immigration policy of " + c.displayName() + " (revision " + after + ", " + draft.preset().name().toLowerCase(java.util.Locale.ROOT) + ")", countryId);
        return Result.ok("policy_saved", Long.toString(after));
    }

    /** Every country a policy names must exist: a typo or a deleted country would silently never match. */
    static String validate(BorderLinkData data, ImmigrationPolicy p) {
        for (Group g : p.groups()) for (String m : g.members()) if (data.definitions().country(m).isEmpty()) return "unknown_country";
        for (Row r : p.rows()) if (r.subject().kind() == Subject.Kind.COUNTRY && data.definitions().country(r.subject().id()).isEmpty()) return "unknown_country";
        for (Offer o : p.offers().values()) for (String n : o.eligible()) if (data.definitions().country(n).isEmpty()) return "unknown_country";
        for (String n : p.citizenship().listedOthers()) if (data.definitions().country(n).isEmpty()) return "unknown_country";
        return null;
    }

    /** What a traveller of a given nationality, holding a given kind of authorization in a given state, would get at the country. Nothing is saved. */

    public static Optional<AccessResolver.Result> preview(BorderLinkData data, Actor actor, String countryId, ImmigrationPolicy draft, String nationalityId,
                                                          Held held, AuthKind kind, long nowMillis) {
        if (administered(data, actor, countryId).isEmpty() || data.definitions().country(nationalityId).isEmpty()) return Optional.empty();
        UUID who = new UUID(0, 1);
        List<Authorization> auths = new ArrayList<>();
        if (held != Held.NOTHING) {
            long day = AccessResolver.DAY_MS;
            long from = held == Held.EXPIRED ? nowMillis - 20 * day : nowMillis - day;
            long until = held == Held.EXPIRED ? nowMillis - day : nowMillis + 30 * day;
            int entries = kind == AuthKind.RESIDENCE ? 0 : 1;
            Authorization a = new Authorization(new UUID(0, 2), kind, countryId, who, "", nationalityId, from, from, until, 30, entries,
                    held == Held.EXHAUSTED ? 1 : 0, List.of(), held == Held.REVOKED ? nowMillis - 1 : 0, held == Held.REVOKED ? "preview" : "", "", 0);
            auths.add(a);
        }
        var active = data.immigration().agreements().activeAt(nowMillis);
        return Optional.of(AccessResolver.resolve(new AccessResolver.Input(countryId, draft, data.immigration().revision(countryId), nationalityId, who, auths, active,
                Optional.empty(), nowMillis)));
    }

    // ------------------------------------------------------------------ agreements

    public static Result propose(BorderLinkData data, Actor actor, String proposerCountry, Terms terms, long nowMillis) {
        Country c = administered(data, actor, proposerCountry).orElse(null);
        if (c == null) return Result.fail("denied");
        if (!terms.parties().contains(proposerCountry)) return Result.fail("not_party");
        for (String party : terms.parties()) if (data.definitions().country(party).isEmpty()) return Result.fail("unknown_country");
        if (data.immigration().agreements().all().size() >= 500) return Result.fail("too_many_agreements");
        UUID id = UUID.randomUUID();
        AgreementRegistry.Result r = data.immigration().agreements().propose(id, terms, proposerCountry, actor.name(), nowMillis);
        if (!r.ok()) return new Result(false, r.key(), List.of(), null);
        audit(data, actor, nowMillis, "proposed agreement \"" + terms.name() + "\" between " + names(data, terms.parties()), terms.parties().toArray(String[]::new));
        return Result.ok("agreement_proposed", id, terms.name());
    }

    /** One explicit acceptance, by one party, by an administrator of that party. */
    public static Result accept(BorderLinkData data, Actor actor, UUID agreementId, String country, String reviewedDigest, long nowMillis) {
        if (administered(data, actor, country).isEmpty()) return Result.fail("denied");
        Optional<Agreement> before = data.immigration().agreements().get(agreementId);
        if (before.isEmpty() || !involves(before.get(), country)) return Result.fail("denied");
        AgreementRegistry.Result r = data.immigration().agreements().accept(agreementId, country, reviewedDigest, nowMillis);
        if (!r.ok()) return new Result(false, r.key(), List.of(), null);
        audit(data, actor, nowMillis, "accepted agreement \"" + r.agreement().terms().name() + "\" for " + name(data, country)
                + (r.nowEffective() ? " (all parties have accepted)" : ""), r.agreement().terms().parties().toArray(String[]::new));
        return Result.ok(r.nowEffective() ? "agreement_agreed" : "agreement_accepted", agreementId, r.agreement().terms().name());
    }

    public static Result decline(BorderLinkData data, Actor actor, UUID agreementId, String country, long nowMillis) {
        return act(data, actor, agreementId, country, nowMillis, "declined", "agreement_declined", (reg, id) -> reg.decline(id, country, actor.name(), nowMillis));
    }

    /** The proposer takes back a proposal nobody has fully accepted yet. */
    public static Result withdraw(BorderLinkData data, Actor actor, UUID agreementId, String country, long nowMillis) {
        return act(data, actor, agreementId, country, nowMillis, "withdrew", "agreement_withdrawn", (reg, id) -> reg.withdraw(id, country, actor.name(), nowMillis));
    }

    /** Leave (a bilateral agreement is then cancelled; a multilateral one continues without this party). Unilateral and immediate. */
    public static Result leave(BorderLinkData data, Actor actor, UUID agreementId, String country, long nowMillis) {
        return act(data, actor, agreementId, country, nowMillis, "left", "agreement_left", (reg, id) -> reg.leave(id, country, actor.name(), nowMillis));
    }

    /** Change the terms of a proposal that is still being negotiated (acceptances are reset). */
    public static Result revise(BorderLinkData data, Actor actor, UUID agreementId, String country, Terms terms, long nowMillis) {
        for (String party : terms.parties()) if (data.definitions().country(party).isEmpty()) return Result.fail("unknown_country");
        return act(data, actor, agreementId, country, nowMillis, "revised", "agreement_revised", (reg, id) -> reg.revise(id, terms, country, nowMillis));
    }

    /** Propose new terms for an agreed agreement. The old terms keep applying until every party (old and new) accepts. */
    public static Result amend(BorderLinkData data, Actor actor, UUID agreementId, String country, Terms terms, long nowMillis) {
        for (String party : terms.parties()) if (data.definitions().country(party).isEmpty()) return Result.fail("unknown_country");
        return act(data, actor, agreementId, country, nowMillis, "proposed an amendment to", "agreement_amendment_proposed", (reg, id) -> reg.amend(id, terms, country, actor.name(), nowMillis));
    }

    private interface RegistryOp { AgreementRegistry.Result run(AgreementRegistry reg, UUID id); }

    private static Result act(BorderLinkData data, Actor actor, UUID id, String country, long now, String verb, String okKey, RegistryOp op) {
        if (administered(data, actor, country).isEmpty()) return Result.fail("denied");
        Optional<Agreement> a = data.immigration().agreements().get(id);
        if (a.isEmpty() || !involves(a.get(), country)) return Result.fail("denied");
        AgreementRegistry.Result r = op.run(data.immigration().agreements(), id);
        if (!r.ok()) return new Result(false, r.key(), List.of(), null);
        audit(data, actor, now, verb + " agreement \"" + a.get().terms().name() + "\" for " + name(data, country), a.get().terms().parties().toArray(String[]::new));
        return Result.ok(okKey, id, a.get().terms().name());
    }

    private static boolean involves(Agreement a, String country) {
        return a.terms().parties().contains(country) || (a.amendment() != null && a.amendment().terms().parties().contains(country));
    }

    private static String names(BorderLinkData data, java.util.Collection<String> ids) {
        return ids.stream().map(i -> name(data, i)).collect(java.util.stream.Collectors.joining(", "));
    }

    // ------------------------------------------------------------------ applying (automatic issuance)

    /**
     * A traveller applies for an authorization to enter {@code destinationId} with one of their own, valid passports. No
     * approval step: an eligible applicant is issued immediately. Refused when the passport is not theirs / not valid, when the
     * country does not offer this kind, when their nationality does not need or may not apply for it, when they are restricted,
     * or when they already hold a usable one of that kind.
     */
    public static Result apply(BorderLinkData data, UUID applicant, String applicantName, UUID passportId, String destinationId, AuthKind kind, long nowTick, long nowMillis) {
        Result no = applyCheck(data, applicant, passportId, destinationId, kind, nowTick, nowMillis);
        if (no != null) return no;
        Country dest = data.definitions().country(destinationId).orElseThrow();
        Offer offer = data.immigration().effective(dest).offers().get(kind);
        PassportRecord pp = data.passports().get(passportId).orElseThrow();
        long validUntil = nowMillis + offer.validityDays() * AccessResolver.DAY_MS;
        Authorization a = new Authorization(UUID.randomUUID(), kind, destinationId, applicant, applicantName, pp.countryId(), nowMillis, nowMillis, validUntil, offer.stayDays(),
                offer.entries(), 0, List.of(), 0, "", "", data.immigration().revision(destinationId));
        data.immigration().authorizations().add(a);
        return Result.ok("authorization_issued", a.id(), kind.key(), dest.displayName());
    }

    /** Why this application would be refused right now (null = it would be issued). Changes nothing; the kiosk uses it to explain a disabled button. */
    public static Result applyCheck(BorderLinkData data, UUID applicant, UUID passportId, String destinationId, AuthKind kind, long nowTick, long nowMillis) {
        Country dest = data.definitions().country(destinationId).orElse(null);
        PassportRecord pp = passportId == null ? null : data.passports().get(passportId).orElse(null);
        if (dest == null) return Result.fail("unknown_country");
        if (pp == null || !pp.holderId().equals(applicant)) return Result.fail("no_passport");
        if (pp.status() != PassportStatus.ACTIVE) return Result.fail("passport_not_valid");
        if (pp.isExpiredAt(nowTick)) return Result.fail("passport_expired");
        if (kind == AuthKind.RESIDENCE) return Result.fail("not_offered", dest.displayName());      // residence is granted by the country, never applied for
        ImmigrationPolicy policy = data.immigration().effective(dest);
        Offer offer = policy.offers().get(kind);
        if (offer == null || !offer.enabled()) return Result.fail("not_offered", dest.displayName());
        String nat = pp.countryId();
        if (nat.equals(destinationId)) return Result.fail("own_national", dest.displayName());
        if (!NetworkScope.recognisedAtDestination(data, destinationId, "").test(nat)) return Result.fail("not_eligible", dest.displayName());
        if (data.immigration().restrictions().activeFor(destinationId, applicant, nowMillis).isPresent()) return Result.fail("restricted", dest.displayName());
        // What does this nationality need? Resolve with nothing in hand: the answer says which kinds help.
        var needed = AccessResolver.resolve(new AccessResolver.Input(destinationId, policy, data.immigration().revision(destinationId), nat, applicant, List.of(),
                data.immigration().agreements().activeAt(nowMillis), Optional.empty(), nowMillis));
        if (needed.access() == Access.PROHIBITED) return Result.fail("not_eligible", dest.displayName());
        if (!AccessResolver.accepted(needed.access()).contains(kind)) return Result.fail("not_needed", dest.displayName());
        if (!offer.eligible().isEmpty() && !offer.eligible().contains(nat)) return Result.fail("not_eligible", dest.displayName());
        for (Authorization a : data.immigration().authorizations().forHolder(applicant)) {
            boolean same = a.kind() == kind && a.issuerCountryId().equals(destinationId) && a.nationalityId().equals(nat);
            if (same && (a.usableAt(nowMillis) || a.statusAt(nowMillis) == Authorization.Status.NOT_YET_VALID)) return Result.fail("already_holds", dest.displayName());
        }
        return null;
    }

    // ------------------------------------------------------------------ authorizations, residence, restrictions

    public static Result revoke(BorderLinkData data, Actor actor, UUID authorizationId, String reason, long nowMillis) {
        Authorization a = data.immigration().authorizations().get(authorizationId).orElse(null);
        if (a == null || administered(data, actor, a.issuerCountryId()).isEmpty()) return Result.fail("denied");
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty() || why.length() > 120) return Result.fail("reason_needed");
        if (a.revokedAt() > 0) return Result.fail("already_revoked");
        data.immigration().authorizations().revoke(authorizationId, nowMillis, actor.name(), why);
        audit(data, actor, nowMillis, "revoked " + a.kind().key() + " of " + a.holderName() + " for " + name(data, a.issuerCountryId()) + ": " + why, a.issuerCountryId());
        return Result.ok("authorization_revoked", authorizationId, a.holderName());
    }

    /** A residence permit: the country recognises this person as a resident (exempt from the nationality rules when its policy says so). */
    public static Result grantResidence(BorderLinkData data, Actor actor, String countryId, UUID holder, int validityDays, long nowTick, long nowMillis) {
        Country c = administered(data, actor, countryId).orElse(null);
        if (c == null) return Result.fail("denied");
        if (validityDays < 1 || validityDays > Offer.MAX_VALIDITY_DAYS) return Result.fail("bad_duration");
        var accepts = NetworkScope.recognisedAtDestination(data, countryId, "");
        PassportRecord pp = data.passports().forHolder(holder).stream()
                .filter(p -> p.status() == PassportStatus.ACTIVE && !p.isExpiredAt(nowTick) && !p.countryId().equals(countryId) && accepts.test(p.countryId()))
                .findFirst().orElse(null);
        if (pp == null) return Result.fail("no_foreign_passport");   // a resident needs a nationality of their own to be bound to
        for (Authorization a : data.immigration().authorizations().forHolder(holder)) {
            if (a.kind() == AuthKind.RESIDENCE && a.issuerCountryId().equals(countryId) && a.nationalityId().equals(pp.countryId()) && a.usableAt(nowMillis)) return Result.fail("already_holds", c.displayName());
        }
        Authorization a = new Authorization(UUID.randomUUID(), AuthKind.RESIDENCE, countryId, holder, pp.holderName(), pp.countryId(), nowMillis, nowMillis,
                nowMillis + validityDays * AccessResolver.DAY_MS, 0, 0, 0, List.of(), 0, "", "", data.immigration().revision(countryId));
        data.immigration().authorizations().add(a);
        audit(data, actor, nowMillis, "granted residence in " + c.displayName() + " to " + pp.holderName(), countryId);
        return Result.ok("residence_granted", a.id(), pp.holderName());
    }

    public static Result restrict(BorderLinkData data, Actor actor, String countryId, UUID holder, String holderName, String reason, long untilMillis, long nowMillis) {
        Country c = administered(data, actor, countryId).orElse(null);
        if (c == null) return Result.fail("denied");
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty() || why.length() > 120) return Result.fail("reason_needed");
        if (untilMillis != 0 && untilMillis <= nowMillis) return Result.fail("bad_duration");
        Restriction r = new Restriction(UUID.randomUUID(), countryId, holder, holderName, why, nowMillis, untilMillis, actor.name(), 0, "");
        if (!data.immigration().restrictions().add(r)) return Result.fail("too_many_restrictions");
        audit(data, actor, nowMillis, "restricted entry of " + holderName + " to " + c.displayName() + ": " + why, countryId);
        return Result.ok("restriction_added", r.id(), holderName);
    }

    /**
     * This authority refuses this passport at its checkpoints (#65). Scoped to {@code countryId}, which the actor must administer: it never changes the
     * issuer's record, other countries' policy or the passport's validity elsewhere, and lifting it never undoes a revocation. Reversible and audited.
     */
    public static Result blacklist(BorderLinkData data, Actor actor, String countryId, UUID passportId, String reason, long untilMillis, long nowMillis) {
        Country c = administered(data, actor, countryId).orElse(null);
        if (c == null) return Result.fail("denied");
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty() || why.length() > 120) return Result.fail("reason_needed");
        if (untilMillis != 0 && untilMillis <= nowMillis) return Result.fail("bad_duration");
        PassportRecord p = passportId == null ? null : data.passports().get(passportId).orElse(null);
        if (p == null) return Result.fail("no_such_passport");
        if (data.immigration().blacklist().activeFor(countryId, passportId, nowMillis).isPresent()) return Result.fail("already_blacklisted", p.serial());
        BlacklistedDocument b = new BlacklistedDocument(UUID.randomUUID(), countryId, passportId, p.serial(), p.holderName(), why, nowMillis, untilMillis, actor.name(), 0, "");
        if (!data.immigration().blacklist().add(b, nowMillis)) return Result.fail("too_many_blacklisted");
        audit(data, actor, nowMillis, "blacklisted passport " + p.serial() + " at " + c.displayName() + "'s checkpoints: " + why, countryId);
        return Result.ok("blacklisted", b.id(), p.serial());
    }

    public static Result unblacklist(BorderLinkData data, Actor actor, UUID blacklistId, long nowMillis) {
        BlacklistedDocument b = data.immigration().blacklist().get(blacklistId).orElse(null);
        if (b == null || administered(data, actor, b.authorityCountryId()).isEmpty()) return Result.fail("denied");
        if (!data.immigration().blacklist().lift(blacklistId, nowMillis, actor.name())) return Result.fail("not_active");
        audit(data, actor, nowMillis, "removed passport " + b.passportSerial() + " from the blacklist of " + name(data, b.authorityCountryId()), b.authorityCountryId());
        return Result.ok("unblacklisted", blacklistId, b.passportSerial());
    }

    public static Result lift(BorderLinkData data, Actor actor, UUID restrictionId, long nowMillis) {
        Restriction r = data.immigration().restrictions().get(restrictionId).orElse(null);
        if (r == null || administered(data, actor, r.countryId()).isEmpty()) return Result.fail("denied");
        if (!data.immigration().restrictions().lift(restrictionId, nowMillis, actor.name())) return Result.fail("not_active");
        audit(data, actor, nowMillis, "lifted the entry restriction of " + r.holderName() + " to " + name(data, r.countryId()), r.countryId());
        return Result.ok("restriction_lifted", restrictionId, r.holderName());
    }
}
