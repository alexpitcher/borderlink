package io.github.alexpitcher.borderlink.core.territory;

import io.github.alexpitcher.borderlink.core.model.Clearance;

/**
 * What the territory map and an administrator's settings say about one piece of equipment. Derived on demand from the map
 * and the equipment's recorded position; never stored, so it can never be stale.
 */
public sealed interface Assignment {

    /** Why a crossing is what it is. */
    enum Basis {
        /** The admin chose the direction and the foreign country (the normal case: the gate stands wholly in one country). */
        ADMIN_SETTING,
        /** The map itself puts the two ends of the lane in two countries, so nothing needs choosing. */
        STRADDLES_BOUNDARY
    }

    /**
     * A gate that controls a border crossing. Four separate facts:
     *
     * @param location    the country the gate physically stands in (territory)
     * @param authority   the country whose border authority runs it
     * @param clearance   the check the authority performs ({@link Clearance#ENTRY} when it is the destination)
     * @param origin      the country travellers come from
     * @param destination the country they are going to
     * @param lane        which passports the lane accepts, relative to the authority
     */
    record Crossing(String location, String authority, Clearance clearance, String origin, String destination,
                    LaneMode lane, Basis basis) implements Assignment {

        public boolean foreignControlled() { return !authority.equals(location); }
    }

    /** Equipment that simply belongs to the country it stands in (kiosks, and later terminals). */
    record Home(String country) implements Assignment {}

    /**
     * Equipment that is safely disabled until the map or an admin resolves it.
     *
     * @param location the country the equipment stands in, if any
     */
    record Unassigned(Reason reason, String location) implements Assignment {}

    enum Reason {
        /** Not inside any country. */
        OUTSIDE_ANY_COUNTRY,
        /** A gate inside a country with no direction or foreign country chosen yet. The one case worth prompting for. */
        NEEDS_DIRECTION,
        /** The admin's choice no longer makes sense (the country was removed, or it equals the location). */
        INVALID_SETTING,
        /** The equipment type is not installed (an addon was removed). The record is kept, untouched. */
        UNKNOWN_TYPE
    }

    default boolean assigned() { return !(this instanceof Unassigned); }

    /** True when only an admin's choice can resolve it. */
    default boolean needsAdminChoice() {
        return this instanceof Unassigned u && (u.reason() == Reason.NEEDS_DIRECTION || u.reason() == Reason.INVALID_SETTING);
    }
}
