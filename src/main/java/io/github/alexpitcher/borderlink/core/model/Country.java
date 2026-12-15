package io.github.alexpitcher.borderlink.core.model;

import java.util.List;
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
 * @param colour                map/border colour as 0xRRGGBB
 * @param languages             language codes in display order (first is primary), e.g. {@code ["fr", "en"]}
 * @param flag                  simple flag description shown on the dashboard and screens
 */
public record Country(String id, String displayName, String demonym, String code,
                      int passportValidityDays, boolean selfServiceIssuance, EntryPolicy entry,
                      int colour, List<String> languages, Flag flag, PassportDesign passportDesign) {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,4}");
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}");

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
        if ((colour & 0xFF000000) != 0) throw new IllegalArgumentException("colour is 0xRRGGBB");
        languages = List.copyOf(Objects.requireNonNull(languages, "languages"));
        if (languages.isEmpty()) throw new IllegalArgumentException("at least one language is required");
        for (String l : languages) if (!LANGUAGE.matcher(l).matches()) throw new IllegalArgumentException("bad language code '" + l + "'");
        Objects.requireNonNull(flag, "flag");
        passportDesign = passportDesign == null ? PassportDesign.DEFAULT : passportDesign;
    }

    /** Convenience constructor preserving default passport cover design (inherits {@code colour} and {@code flag}). */
    public Country(String id, String displayName, String demonym, String code,
                   int passportValidityDays, boolean selfServiceIssuance, EntryPolicy entry,
                   int colour, List<String> languages, Flag flag) {
        this(id, displayName, demonym, code, passportValidityDays, selfServiceIssuance, entry,
                colour, languages, flag, PassportDesign.DEFAULT);
    }

    /** A country with the default look: a colour derived from its code, English, and a solid flag in that colour. */
    public Country(String id, String displayName, String demonym, String code,
                   int passportValidityDays, boolean selfServiceIssuance, EntryPolicy entry) {
        this(id, displayName, demonym, code, passportValidityDays, selfServiceIssuance, entry,
                defaultColour(code), List.of("en"), Flag.solid(defaultColour(code)), PassportDesign.DEFAULT);
    }

    /** Effective cloth cover colour for passports issued by this country. */
    public int effectivePassportCover() {
        return passportDesign.effectiveCover(colour);
    }

    /** Stable, readable fallback colour (hue from the code, fixed saturation/value) for countries that do not define one. */
    public static int defaultColour(String code) {
        float hue = Math.floorMod(code == null ? 0 : code.hashCode(), 360) / 60f;
        float s = 0.55f, v = 0.85f;
        float c = v * s;
        float x = c * (1 - Math.abs(hue % 2 - 1));
        float m = v - c;
        float r, g, b;
        switch ((int) hue) {
            case 0 -> { r = c; g = x; b = 0; }
            case 1 -> { r = x; g = c; b = 0; }
            case 2 -> { r = 0; g = c; b = x; }
            case 3 -> { r = 0; g = x; b = c; }
            case 4 -> { r = x; g = 0; b = c; }
            default -> { r = c; g = 0; b = x; }
        }
        return (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    private static void requireText(String s, String field) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
