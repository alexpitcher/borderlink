package io.github.alexpitcher.borderlink.core.model;

import java.util.Objects;
import java.util.Set;

/**
 * Who a country admits. Visa support (issue #4) extends this with additional rules rather than replacing it.
 *
 * @param mode              how foreign passports are treated
 * @param visaFreeFrom      issuing-country ids admitted without a visa when {@code mode == AGREEMENTS}
 * @param allowOwnNationals whether holders of this country's own passport may enter
 * @param minValidityDays   passport must remain valid for at least this many in-game days after entry
 */
public record EntryPolicy(Mode mode, Set<String> visaFreeFrom, boolean allowOwnNationals, int minValidityDays) {

    public enum Mode { OPEN, NATIONALS_ONLY, AGREEMENTS }

    public EntryPolicy {
        Objects.requireNonNull(mode, "mode");
        visaFreeFrom = Set.copyOf(Objects.requireNonNull(visaFreeFrom, "visaFreeFrom"));
        if (minValidityDays < 0) {
            throw new IllegalArgumentException("minValidityDays must be >= 0");
        }
    }

    public static EntryPolicy open() {
        return new EntryPolicy(Mode.OPEN, Set.of(), true, 0);
    }
}
