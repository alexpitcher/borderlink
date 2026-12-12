package io.github.alexpitcher.borderlink.core.model;

import java.util.Set;

/**
 * A one-directional crossing point between two countries. A physical gate is bound to exactly one checkpoint;
 * a station with traffic both ways has two gates (two checkpoints).
 *
 * @param eligibleNationalities issuing-country ids allowed to use this lane; empty means every nationality
 *                              (an "all passports" lane). Used for lane categories such as "French/EU" or "other".
 * @param accessible            display flag for wide/accessible lanes (the lane geometry itself decides clearance)
 */
public record Checkpoint(String id, String displayName, String fromCountryId, String toCountryId,
                         Set<String> eligibleNationalities, boolean accessible) {
    public Checkpoint {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id must not be blank");
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException("displayName must not be blank");
        if (fromCountryId == null || fromCountryId.isBlank()) throw new IllegalArgumentException("from must not be blank");
        if (toCountryId == null || toCountryId.isBlank()) throw new IllegalArgumentException("to must not be blank");
        if (fromCountryId.equals(toCountryId)) throw new IllegalArgumentException("from and to must differ");
        eligibleNationalities = Set.copyOf(eligibleNationalities);
    }

    /** An all-passports, standard-width lane. */
    public Checkpoint(String id, String displayName, String fromCountryId, String toCountryId) {
        this(id, displayName, fromCountryId, toCountryId, Set.of(), false);
    }

    public boolean admitsNationality(String countryId) {
        return eligibleNationalities.isEmpty() || eligibleNationalities.contains(countryId);
    }
}
