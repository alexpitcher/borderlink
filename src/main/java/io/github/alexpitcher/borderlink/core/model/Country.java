package io.github.alexpitcher.borderlink.core.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A fictional country or territory. Entirely data-driven; nothing about any country is hard-coded in the mod.
 *
 * @param id                    namespaced id, e.g. {@code borderlink_example:aurelia}
 * @param displayName           human-readable name
 * @param demonym               adjective for nationals, shown on documents
 * @param code                  2-4 letter code used in passport serial numbers
 * @param passportValidityDays  how long a newly issued passport stays valid, in in-game days
 * @param selfServiceIssuance   whether kiosks may issue passports automatically
 * @param entry                 entry rules for arriving travellers
 */
public record Country(String id, String displayName, String demonym, String code,
                      int passportValidityDays, boolean selfServiceIssuance, EntryPolicy entry) {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,4}");

    public Country {
        requireText(id, "id");
        requireText(displayName, "displayName");
        requireText(demonym, "demonym");
        if (code == null || !CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("code must be 2-4 characters of A-Z/0-9, got '" + code + "'");
        }
        if (passportValidityDays < 1) {
            throw new IllegalArgumentException("passportValidityDays must be >= 1");
        }
        Objects.requireNonNull(entry, "entry");
    }

    private static void requireText(String s, String field) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
