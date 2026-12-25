package io.github.alexpitcher.borderlink.core.model;

import io.github.alexpitcher.borderlink.core.territory.GateSetting;

import java.util.Set;

/**
 * A one-directional crossing point between two countries. A physical gate is bound to exactly one checkpoint;
 * a station with traffic both ways has two gates (two checkpoints).
 *
 * <p>Three questions are kept apart on purpose, because real stations separate them:
 * <ul>
 *   <li><b>where the gate stands</b> is territory (the map), not part of the checkpoint;</li>
 *   <li><b>who governs it</b> is {@code authorityCountryId}: the origin (departure clearance) or the destination (entry
 *       clearance). It is usually the country the gate stands in, but a foreign authority may operate a gate on another
 *       country's soil;</li>
 *   <li><b>the journey</b> is {@code fromCountryId -> toCountryId}.</li>
 * </ul>
 *
 * @param authorityCountryId    the country whose border authority runs this checkpoint; must be {@code from} or {@code to}
 * @param eligibleNationalities issuing-country ids allowed to use this lane; empty means every nationality
 *                              (an "all passports" lane). Used for lane categories such as "French/EU" or "other".
 * @param accessible            display flag for wide/accessible lanes (the lane geometry itself decides clearance)
 */
public record Checkpoint(String id, String displayName, String fromCountryId, String toCountryId, String authorityCountryId,
                         Set<String> eligibleNationalities, boolean accessible) {
    public Checkpoint {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id must not be blank");
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException("displayName must not be blank");
        if (fromCountryId == null || fromCountryId.isBlank()) throw new IllegalArgumentException("from must not be blank");
        if (toCountryId == null || toCountryId.isBlank()) throw new IllegalArgumentException("to must not be blank");
        if (fromCountryId.equals(toCountryId)) throw new IllegalArgumentException("from and to must differ");
        if (authorityCountryId == null || authorityCountryId.isBlank()) authorityCountryId = toCountryId;
        if (!authorityCountryId.equals(fromCountryId) && !authorityCountryId.equals(toCountryId)) {
            throw new IllegalArgumentException("the authority must be the origin or the destination, got '" + authorityCountryId + "'");
        }
        // "any country" (#258) is only ever a departure's destination: never an origin, and never the authority (so never an arrival).
        if (GateSetting.ANY_COUNTRY.equals(fromCountryId) || GateSetting.ANY_COUNTRY.equals(authorityCountryId)) {
            throw new IllegalArgumentException("'" + GateSetting.ANY_COUNTRY + "' is only valid as the destination of a departure");
        }
        eligibleNationalities = Set.copyOf(eligibleNationalities);
    }

    /** A departure to any country (#258): {@link #toCountryId} names no country, and records carry no destination. */
    public boolean anyDestination() {
        return GateSetting.ANY_COUNTRY.equals(toCountryId);
    }

    /** Entry control by the destination country (the default for checkpoints written without an authority). */
    public Checkpoint(String id, String displayName, String fromCountryId, String toCountryId,
                      Set<String> eligibleNationalities, boolean accessible) {
        this(id, displayName, fromCountryId, toCountryId, toCountryId, eligibleNationalities, accessible);
    }

    /** An all-passports, standard-width lane with entry control by the destination. */
    public Checkpoint(String id, String displayName, String fromCountryId, String toCountryId) {
        this(id, displayName, fromCountryId, toCountryId, toCountryId, Set.of(), false);
    }

    public Clearance clearance() {
        return authorityCountryId.equals(toCountryId) ? Clearance.ENTRY : Clearance.DEPARTURE;
    }

    public boolean admitsNationality(String countryId) {
        return eligibleNationalities.isEmpty() || eligibleNationalities.contains(countryId);
    }
}
