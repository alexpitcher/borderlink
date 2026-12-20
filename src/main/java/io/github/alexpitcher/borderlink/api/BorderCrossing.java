package io.github.alexpitcher.borderlink.api;

/**
 * One place where a straight segment passes from one country (or from no country) into another.
 *
 * @param fromCountryId the country just before the crossing, or {@code ""} for open land belonging to no country
 * @param toCountryId   the country just after it, or {@code ""} for open land
 * @param t             how far along the segment, from 0.0 (its start) to 1.0 (its end)
 * @param x             the X coordinate of the crossing in block space (a block column spans {@code n} to {@code n+1})
 * @param z             the Z coordinate of the crossing in block space
 */
public record BorderCrossing(String fromCountryId, String toCountryId, double t, double x, double z) {

    /** True when both sides are countries (a real border, not a country's edge onto open land). */
    public boolean betweenCountries() { return !fromCountryId.isEmpty() && !toCountryId.isEmpty(); }
}
