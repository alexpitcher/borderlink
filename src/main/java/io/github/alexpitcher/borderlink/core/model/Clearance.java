package io.github.alexpitcher.borderlink.core.model;

/**
 * Which check a border authority performs at a checkpoint. It is a property of the <em>authority</em>, not of where the
 * building stands: a French officer at a Paris departure gate and a British officer posted in the same Paris station
 * ("juxtaposed" control) are both standing in France.
 */
public enum Clearance {
    /** The authority is the destination: it decides whether the traveller may enter its country. */
    ENTRY,
    /** The authority is the origin: it clears the traveller to leave its country. */
    DEPARTURE
}
