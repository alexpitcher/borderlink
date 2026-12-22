package io.github.alexpitcher.borderlink.core.security;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;

import java.util.Locale;
import java.util.Optional;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;

/**
 * Which refusals are a <em>security</em> matter and the pure timing rules of a lane's alarm (issue #65).
 *
 * <p>Three refusals are security matters, each with its own reason key: a passport presented by someone other than its holder
 * ({@link DenialReason#WRONG_HOLDER}), one its issuer permanently revoked ({@link DenialReason#DOCUMENT_REVOKED}) and one the checkpoint's own authority
 * blacklisted ({@link DenialReason#DOCUMENT_BLACKLISTED}, reversible and scoped to that authority). The one policy evaluator refuses them; this class only
 * decides that they also count as security incidents. An ordinary refusal (expired, replaced, no visa, wrong lane...) does not. This is the single classifier:
 * the local alarm, the staff notification and any remote consumer of the ledger use it, never a second set of rules.
 *
 */
public final class SecurityAlarm {
    private SecurityAlarm() {}

    public enum Kind {
        HOLDER_MISMATCH, REVOKED_DOCUMENT, BLACKLISTED_DOCUMENT,
        /** A second person in the chamber at once (#259). Raised by the gate reader from the chamber occupancy, not from a refusal. */
        TAILGATING;

        /** Lang key of the short, public reason (no names, no passport identifiers). */
        public String translationKey() { return "borderlink.security.alarm." + name().toLowerCase(Locale.ROOT); }
    }

    public static Optional<Kind> classify(DenialReason reason) {
        if (reason == null) return Optional.empty();
        return switch (reason) {
            case WRONG_HOLDER -> Optional.of(Kind.HOLDER_MISMATCH);
            case DOCUMENT_REVOKED -> Optional.of(Kind.REVOKED_DOCUMENT);
            case DOCUMENT_BLACKLISTED -> Optional.of(Kind.BLACKLISTED_DOCUMENT);
            default -> Optional.empty();
        };
    }

    /**
     * The reason key of a tailgating incident (#259): a second person in a chamber while another is being processed. It is recorded as a refused
     * ledger event with no passport, so the staff notification, the console queue and the lane alarm all follow the same path as a refusal.
     */
    public static final String TAILGATING_REASON = "tailgating";

    /** The same, from the machine key a ledger event stores ({@code wrong_holder}, {@code document_revoked}, {@code tailgating}). */
    public static Optional<Kind> classify(String reasonKey) {
        if (reasonKey == null) return Optional.empty();
        if (TAILGATING_REASON.equals(reasonKey)) return Optional.of(Kind.TAILGATING);
        try { return classify(DenialReason.valueOf(reasonKey.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { return Optional.empty(); }
    }

    /** The incident kind of a ledger event, or empty: only a REFUSED event whose reason is one of the three security reasons is an incident. */
    public static Optional<Kind> incidentKind(BorderEvent e) {
        return e != null && e.outcome() == Outcome.REFUSED ? classify(e.reason()) : Optional.empty();
    }
}
