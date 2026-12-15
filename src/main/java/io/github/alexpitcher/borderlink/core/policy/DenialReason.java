package io.github.alexpitcher.borderlink.core.policy;

/** Why a passenger was refused. Each maps to a lang key {@code borderlink.denial.<name>} so it is always readable. */
public enum DenialReason {
    CHECKPOINT_UNAVAILABLE,
    NO_DOCUMENT,
    UNKNOWN_DOCUMENT,
    WRONG_HOLDER,
    DOCUMENT_REVOKED,
    /** The checkpoint's own authority has blacklisted this passport (reversible, scoped to that authority; #65). */
    DOCUMENT_BLACKLISTED,
    DOCUMENT_REPLACED,
    DOCUMENT_EXPIRED,
    ISSUER_UNKNOWN,
    /** The issuing country belongs to another dimension's network and this server does not accept passports across dimensions (#147). */
    OTHER_NETWORK,
    WRONG_LANE,
    DOCUMENT_EXPIRES_TOO_SOON,
    ENTRY_NOT_PERMITTED,
    /** An individual restriction placed by the destination country is in force. */
    ENTRY_RESTRICTED,
    ETA_REQUIRED,
    VISA_REQUIRED,
    AUTHORIZATION_EXPIRED,
    AUTHORIZATION_REVOKED,
    AUTHORIZATION_EXHAUSTED,
    AUTHORIZATION_NOT_YET_VALID;

    public String translationKey() {
        return "borderlink.denial." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
