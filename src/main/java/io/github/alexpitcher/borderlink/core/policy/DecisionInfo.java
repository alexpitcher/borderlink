package io.github.alexpitcher.borderlink.core.policy;

import java.util.UUID;

/**
 * What a decision was based on, kept for the ledger: which revision of the authority's policy it used, why the traveller was
 * admitted (a machine key such as {@code visa_free:group:union}), the authorization an entry will consume once it is completed
 * and the real UTC time the permitted stay ends (0 = none). All fields have neutral defaults; {@link #NONE} says "nothing".
 */
public record DecisionInfo(long policyRevision, String basis, UUID authorizationId, long stayUntilMillis) {
    public static final DecisionInfo NONE = new DecisionInfo(0, "", null, 0);

    public DecisionInfo {
        basis = basis == null ? "" : basis;
    }
}
