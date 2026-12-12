package io.github.alexpitcher.borderlink.core.policy;

/** Why a passenger was refused. Each maps to a lang key {@code borderlink.denial.<name>} so it is always readable. */
public enum DenialReason {
    CHECKPOINT_UNAVAILABLE,
    NO_DOCUMENT,
    UNKNOWN_DOCUMENT,
    WRONG_HOLDER,
    DOCUMENT_REVOKED,
    DOCUMENT_REPLACED,
    DOCUMENT_EXPIRED,
    ISSUER_UNKNOWN,
    WRONG_LANE,
    DOCUMENT_EXPIRES_TOO_SOON,
    ENTRY_NOT_PERMITTED;

    public String translationKey() {
        return "borderlink.denial." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
