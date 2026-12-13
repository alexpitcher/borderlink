package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The lifecycle of international agreements. Pure rules, no knowledge of who the acting player is: the caller states which country
 * acts and has already established that the player administers it. Every method here acts for exactly one country, so nobody
 * can accept, cancel or amend on behalf of a country they were not authorised for by a single call.
 */
public final class AgreementRegistry {

    public static final int MAX_AGREEMENTS = 200;

    /** @param key empty when ok; otherwise a lang key explaining the refusal */
    public record Result(boolean ok, String key, Agreement agreement, boolean nowEffective) {
        static Result ok(Agreement a) { return new Result(true, "", a, false); }
        static Result ok(Agreement a, boolean effective) { return new Result(true, "", a, effective); }
        static Result fail(String key) { return new Result(false, key, null, false); }
    }

    private final Map<UUID, Agreement> byId = new LinkedHashMap<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public static AgreementRegistry of(Collection<Agreement> all) {
        AgreementRegistry r = new AgreementRegistry();
        for (Agreement a : all) r.byId.put(a.id(), a);
        return r;
    }

    public Optional<Agreement> get(UUID id) { return Optional.ofNullable(id == null ? null : byId.get(id)); }

    public List<Agreement> all() { return Collections.unmodifiableList(new ArrayList<>(byId.values())); }

    public int size() { return byId.size(); }

    public List<Agreement> involving(String countryId) {
        List<Agreement> out = new ArrayList<>();
        for (Agreement a : byId.values()) {
            if (a.terms().parties().contains(countryId) || (a.amendment() != null && a.amendment().terms().parties().contains(countryId))) out.add(a);
        }
        return out;
    }

    /** Agreements in force right now, in a stable order (by id), for the resolver. */
    public List<Agreement> activeAt(long nowMillis) {
        List<Agreement> out = new ArrayList<>();
        for (Agreement a : byId.values()) if (a.activeAt(nowMillis)) out.add(a);
        out.sort(java.util.Comparator.comparing(Agreement::id));
        return out;
    }

    // ------------------------------------------------------------------ proposing and accepting

    /** A new proposal. The proposing country has accepted by proposing; every other party must accept itself. */
    public Result propose(UUID id, Terms terms, String proposerCountry, String proposerName, long nowMillis) {
        if (!terms.parties().contains(proposerCountry)) return Result.fail("borderlink.imm.err.proposer_not_party");
        if (byId.size() >= MAX_AGREEMENTS || byId.containsKey(id)) return Result.fail("borderlink.imm.err.too_many");
        Set<String> accepted = new TreeSet<>(Set.of(proposerCountry));
        Agreement a = new Agreement(id, terms, 0, accepted, Agreement.State.PROPOSED, nowMillis, proposerCountry, proposerName, 0, "", "", null);
        boolean done = accepted.containsAll(terms.parties());
        a = done ? a.with(terms, 1, accepted, Agreement.State.ACCEPTED, null) : a;
        byId.put(id, a);
        onChange.run();
        return Result.ok(a, done);
    }

    /**
     * {@code country} accepts the proposal (or, when one is pending, the amendment). Idempotent.
     * @param reviewedDigest {@link Terms#digest()} of the terms the administrator was shown; if the pending terms are no longer
     *                       those (revised, amended or replaced in the meantime) nothing is accepted and the caller refreshes
     */
    public Result accept(UUID id, String country, String reviewedDigest, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (reviewedDigest == null || !reviewedDigest.equals(a.pendingDigest())) return Result.fail("borderlink.imm.err.stale_terms");
        if (a.amendment() != null) {
            Agreement.Amendment am = a.amendment();
            Set<String> need = new TreeSet<>(am.terms().parties());
            need.addAll(a.terms().parties());
            if (!need.contains(country)) return Result.fail("borderlink.imm.err.not_party");
            Set<String> acc = new TreeSet<>(am.accepted());
            acc.add(country);
            if (acc.containsAll(need)) {
                Agreement next = a.with(am.terms(), a.revision() + 1, am.terms().parties(), Agreement.State.ACCEPTED, null);
                byId.put(id, next);
                onChange.run();
                return Result.ok(next, true);
            }
            byId.put(id, a.with(a.terms(), a.revision(), a.accepted(), a.state(), new Agreement.Amendment(am.terms(), acc, am.proposerCountry(), am.proposerName(), am.at())));
            onChange.run();
            return Result.ok(byId.get(id), false);
        }
        if (a.state() != Agreement.State.PROPOSED) return Result.fail("borderlink.imm.err.not_pending");
        if (!a.terms().parties().contains(country)) return Result.fail("borderlink.imm.err.not_party");
        Set<String> acc = new TreeSet<>(a.accepted());
        acc.add(country);
        if (acc.containsAll(a.terms().parties())) {
            Agreement next = a.with(a.terms(), 1, acc, Agreement.State.ACCEPTED, null);
            byId.put(id, next);
            onChange.run();
            return Result.ok(next, true);
        }
        byId.put(id, a.with(a.terms(), a.revision(), acc, a.state(), null));
        onChange.run();
        return Result.ok(byId.get(id), false);
    }

    /** A party declines a proposal (it ends, rejected) or an amendment (the amendment is dropped; the agreement continues). */
    public Result decline(UUID id, String country, String by, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (a.amendment() != null) {
            Set<String> need = new TreeSet<>(a.amendment().terms().parties());
            need.addAll(a.terms().parties());
            if (!need.contains(country)) return Result.fail("borderlink.imm.err.not_party");
            byId.put(id, a.with(a.terms(), a.revision(), a.accepted(), a.state(), null));
            onChange.run();
            return Result.ok(byId.get(id));
        }
        if (a.state() != Agreement.State.PROPOSED) return Result.fail("borderlink.imm.err.not_pending");
        if (!a.terms().parties().contains(country)) return Result.fail("borderlink.imm.err.not_party");
        byId.put(id, a.ended(Agreement.State.REJECTED, nowMillis, by, "declined by " + country));
        onChange.run();
        return Result.ok(byId.get(id));
    }

    /** The proposing country withdraws its own pending proposal or amendment. */
    public Result withdraw(UUID id, String country, String by, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (a.amendment() != null) {
            if (!a.amendment().proposerCountry().equals(country)) return Result.fail("borderlink.imm.err.not_proposer");
            byId.put(id, a.with(a.terms(), a.revision(), a.accepted(), a.state(), null));
            onChange.run();
            return Result.ok(byId.get(id));
        }
        if (a.state() != Agreement.State.PROPOSED) return Result.fail("borderlink.imm.err.not_pending");
        if (!a.proposerCountry().equals(country)) return Result.fail("borderlink.imm.err.not_proposer");
        byId.put(id, a.ended(Agreement.State.CANCELLED, nowMillis, by, "withdrawn by " + country));
        onChange.run();
        return Result.ok(byId.get(id));
    }

    /** The proposer changes a proposal nobody else has accepted yet: new terms, acceptances reset to the proposer alone. */
    public Result revise(UUID id, Terms terms, String country, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (a.state() != Agreement.State.PROPOSED || a.amendment() != null) return Result.fail("borderlink.imm.err.not_pending");
        if (!a.proposerCountry().equals(country) || !terms.parties().contains(country)) return Result.fail("borderlink.imm.err.not_proposer");
        byId.put(id, a.with(terms, 0, new TreeSet<>(Set.of(country)), Agreement.State.PROPOSED, null));
        onChange.run();
        return Result.ok(byId.get(id));
    }

    // ------------------------------------------------------------------ amending and ending

    /**
     * A change to an accepted agreement. The current terms keep applying until every party (old and new) has accepted; the
     * proposing country has accepted by proposing. Replaces any earlier pending amendment.
     */
    public Result amend(UUID id, Terms terms, String country, String byName, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (a.state() != Agreement.State.ACCEPTED || a.statusAt(nowMillis) == Agreement.Status.EXPIRED) return Result.fail("borderlink.imm.err.not_amendable");
        if (!a.terms().parties().contains(country) && !terms.parties().contains(country)) return Result.fail("borderlink.imm.err.not_party");
        if (terms.equals(a.terms())) return Result.fail("borderlink.imm.err.no_change");
        Set<String> need = new TreeSet<>(terms.parties());
        need.addAll(a.terms().parties());
        Set<String> acc = new TreeSet<>(Set.of(country));
        if (acc.containsAll(need)) {   // a single party altering its own agreement: only possible when it is the only party, which Terms forbids
            return Result.fail("borderlink.imm.err.not_party");
        }
        byId.put(id, a.with(a.terms(), a.revision(), a.accepted(), a.state(), new Agreement.Amendment(terms, acc, country, byName, nowMillis)));
        onChange.run();
        return Result.ok(byId.get(id));
    }

    /**
     * {@code country} ends its participation in an accepted agreement, effective at once for future scans. A bilateral agreement
     * is cancelled; in a multilateral one the others continue among themselves without the provisions that involved the leaver.
     */
    public Result leave(UUID id, String country, String by, long nowMillis) {
        Agreement a = byId.get(id);
        if (a == null) return Result.fail("borderlink.imm.err.unknown_agreement");
        if (a.state() != Agreement.State.ACCEPTED) return Result.fail("borderlink.imm.err.not_accepted");
        if (!a.terms().parties().contains(country)) return Result.fail("borderlink.imm.err.not_party");
        Set<String> rest = new TreeSet<>(a.terms().parties());
        rest.remove(country);
        List<Provision> kept = new ArrayList<>();
        for (Provision p : a.terms().provisions()) if (!p.granter().equals(country) && !p.beneficiary().equals(country)) kept.add(p);
        if (rest.size() < 2 || kept.isEmpty()) {
            byId.put(id, a.ended(Agreement.State.CANCELLED, nowMillis, by, "cancelled by " + country));
        } else {
            Terms next = a.terms().withParties(rest, kept);
            Set<String> acc = new TreeSet<>(a.accepted());
            acc.remove(country);
            Agreement.Amendment am = a.amendment();
            byId.put(id, a.with(next, a.revision() + 1, acc, Agreement.State.ACCEPTED, am == null ? null
                    : new Agreement.Amendment(am.terms(), am.accepted(), am.proposerCountry(), am.proposerName(), am.at())));
        }
        onChange.run();
        return Result.ok(byId.get(id));
    }

    /** The country was deleted: it leaves every agreement and its pending proposals end. */
    public int removeCountry(String countryId, long nowMillis) {
        int changed = 0;
        for (Agreement a : new ArrayList<>(byId.values())) {
            if (!a.terms().parties().contains(countryId)) continue;
            Result r = a.state() == Agreement.State.ACCEPTED ? leave(a.id(), countryId, "system", nowMillis)
                    : a.state() == Agreement.State.PROPOSED ? decline(a.id(), countryId, "system", nowMillis) : null;
            if (r != null && r.ok()) changed++;
        }
        return changed;
    }
}
