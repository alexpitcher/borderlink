package io.github.alexpitcher.borderlink.core.immigration;

/**
 * What a destination requires of a traveller of a given nationality, from most to least favourable. The order is
 * meaningful: when two sources (the country's own rules and an agreement) both apply, the more favourable wins
 * (see {@link AccessResolver}).
 */
public enum Access {
    /** Admitted without a time limit (own union, resident-like movement). */
    FREE_MOVEMENT,
    /** Admitted for visits up to the rule's stay, no authorization needed. */
    VISA_FREE,
    /** An electronic travel authorization (ETA) must be held. */
    ETA_REQUIRED,
    /** A visa (tourist, work or transit) must be held. */
    VISA_REQUIRED,
    /** Entry is prohibited. */
    PROHIBITED;

    public boolean moreFavourableThan(Access other) { return ordinal() < other.ordinal(); }

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
