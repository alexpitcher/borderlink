package io.github.alexpitcher.borderlink.core.immigration;

/** The kinds of travel authorization a country can issue. */
public enum AuthKind {
    TOURIST_VISA, WORK_VISA, TRANSIT_VISA, ETA, RESIDENCE;

    public boolean isVisa() { return this == TOURIST_VISA || this == WORK_VISA || this == TRANSIT_VISA; }

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
