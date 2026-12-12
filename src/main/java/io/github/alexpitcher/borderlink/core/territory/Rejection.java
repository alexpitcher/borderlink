package io.github.alexpitcher.borderlink.core.territory;

/** Why a territory edit was refused. The server reports exactly one reason and changes nothing. */
public enum Rejection {
    /** The client edited an out-of-date map; it must reload and retry. */
    STALE_REVISION,
    UNKNOWN_COUNTRY,
    UNKNOWN_REGION,
    /** Too small to be useful (an accidental click) or larger than the configured limit. */
    BAD_SIZE,
    OUT_OF_WORLD,
    BAD_DIMENSION,
    /** Would overlap another country's land in the same dimension. */
    OVERLAPS_OTHER_COUNTRY,
    EMPTY_BATCH,
    TOO_MANY_EDITS
}
