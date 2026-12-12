package io.github.alexpitcher.borderlink.core.territory;

/** Which passports a gate lane accepts, relative to the country whose authority runs the gate. */
public enum LaneMode {
    /** Every passport. */
    ALL,
    /** Only the authority's own nationals (a "national / EU" lane). */
    NATIONALS,
    /** Every passport except the authority's own (an "all other passports" lane). */
    FOREIGNERS
}
