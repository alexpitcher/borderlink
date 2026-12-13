package io.github.alexpitcher.borderlink.core.immigration;

public enum ProvisionType {
    /** The granter admits the beneficiary's nationals without time limit. */
    FREE_MOVEMENT,
    /** The granter admits the beneficiary's nationals for visits of {@code stayDays} without any authorization. */
    VISA_FREE,
    /** The granter admits the beneficiary's nationals with an ETA instead of a visa. */
    ETA_REQUIRED,
    /** The granter lets the beneficiary's nationals pass through for {@code transitHours} without a visa. */
    TRANSIT,
    /** The granter accepts authorizations (of the listed kinds) issued by the beneficiary country as if it had issued them. */
    RECOGNISE_PERMITS;

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
