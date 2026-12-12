package io.github.alexpitcher.borderlink.core.territory;

/** Which way travellers go through a gate relative to the country the gate stands in. */
public enum Direction {
    /** Travellers come from a foreign country into the country the gate stands in. */
    ARRIVAL,
    /** Travellers leave the country the gate stands in for a foreign country. */
    DEPARTURE
}
