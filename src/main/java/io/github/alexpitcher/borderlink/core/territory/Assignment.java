package io.github.alexpitcher.borderlink.core.territory;

/**
 * What the territory map says about one piece of equipment. Derived on demand from the map and the equipment's recorded
 * position; never stored, so it can never be stale.
 */
public sealed interface Assignment {

    /** A gate whose two sides belong to two different countries: a real border crossing in the direction of travel. */
    record Border(String from, String to, boolean byOverride) implements Assignment {}

    /** Equipment that simply belongs to the country it stands in (kiosks, and later terminals). */
    record Home(String country) implements Assignment {}

    /**
     * Equipment that is safely disabled until the map or an admin resolves it.
     *
     * @param knownCountry the one country the equipment can see, if any
     * @param knownIsEntrySide for {@link Reason#NEEDS_DIRECTION}: whether {@code knownCountry} is the side travellers come from
     */
    record Unassigned(Reason reason, String knownCountry, boolean knownIsEntrySide) implements Assignment {}

    enum Reason {
        /** Not inside any country. */
        OUTSIDE_ANY_COUNTRY,
        /** A gate with the same country on both sides: not a border. */
        NOT_A_BORDER,
        /** Only one side is inside a country: the admin must say which country is on the other side. */
        NEEDS_DIRECTION,
        /** The equipment type is not installed (an addon was removed). The record is kept, untouched. */
        UNKNOWN_TYPE
    }

    default boolean assigned() { return !(this instanceof Unassigned); }

    /** True when only an admin's choice can resolve it (the one case worth prompting for). */
    default boolean needsAdminChoice() {
        return this instanceof Unassigned u && u.reason() == Reason.NEEDS_DIRECTION;
    }
}
