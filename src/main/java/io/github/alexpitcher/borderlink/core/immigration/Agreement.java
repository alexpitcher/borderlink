package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * An international agreement between countries. It only ever takes effect when <em>every</em> party has accepted it through its own
 * authorised administrator; a proposer's acceptance covers only the proposer's own country.
 *
 * <p>Stored state is {@link State}; what a reader sees ({@link Status}) also depends on the clock: an accepted agreement is
 * scheduled until its effective date, active in between, and expired after its end.
 *
 * @param accepted  parties that accepted the <em>current</em> terms
 * @param amendment a proposed change awaiting acceptance by every party (null if none); the current terms keep applying meanwhile
 * @param revision  1 for the first accepted terms, +1 for each accepted amendment or party departure
 */
public record Agreement(UUID id, Terms terms, int revision, Set<String> accepted, State state, long createdAt, String proposerCountry,
                        String proposerName, long endedAt, String endedBy, String endReason, Amendment amendment) {

    public enum State { PROPOSED, ACCEPTED, CANCELLED, REJECTED }

    public enum Status { PROPOSED, SCHEDULED, ACTIVE, EXPIRED, CANCELLED, REJECTED }

    /** Fingerprint of the terms currently waiting for acceptance: the pending amendment if there is one, else the proposal. */
    public String pendingDigest() { return amendment != null ? amendment.terms().digest() : terms.digest(); }

    public record Amendment(Terms terms, Set<String> accepted, String proposerCountry, String proposerName, long at) {
        public Amendment {
            Objects.requireNonNull(terms, "terms");
            accepted = Collections.unmodifiableSet(new TreeSet<>(accepted));
        }
    }

    public Agreement {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(terms, "terms");
        Objects.requireNonNull(state, "state");
        accepted = Collections.unmodifiableSet(new TreeSet<>(accepted));
        proposerCountry = proposerCountry == null ? "" : proposerCountry;
        proposerName = proposerName == null ? "" : proposerName;
        endedBy = endedBy == null ? "" : endedBy;
        endReason = endReason == null ? "" : endReason;
    }

    public Status statusAt(long nowMillis) {
        return switch (state) {
            case PROPOSED -> Status.PROPOSED;
            case CANCELLED -> Status.CANCELLED;
            case REJECTED -> Status.REJECTED;
            case ACCEPTED -> {
                if (terms.expiresAt() != 0 && nowMillis >= terms.expiresAt()) yield Status.EXPIRED;
                if (nowMillis < terms.effectiveFrom()) yield Status.SCHEDULED;
                yield Status.ACTIVE;
            }
        };
    }

    public boolean activeAt(long nowMillis) { return statusAt(nowMillis) == Status.ACTIVE; }

    /** Parties that still have to accept the proposal (or, if there is a pending amendment, the amendment). */
    public Set<String> awaiting() {
        Set<String> out = new TreeSet<>();
        if (amendment != null) {
            out.addAll(amendment.terms().parties());
            out.addAll(terms.parties());
            out.removeAll(amendment.accepted());
        } else if (state == State.PROPOSED) {
            out.addAll(terms.parties());
            out.removeAll(accepted);
        }
        return out;
    }

    Agreement with(Terms t, int rev, Set<String> acc, State st, Amendment am) {
        return new Agreement(id, t, rev, acc, st, createdAt, proposerCountry, proposerName, endedAt, endedBy, endReason, am);
    }

    Agreement ended(State st, long at, String by, String reason) {
        return new Agreement(id, terms, revision, accepted, st, createdAt, proposerCountry, proposerName, at, by, reason, null);
    }
}
