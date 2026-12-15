package io.github.alexpitcher.borderlink.core.model;

import java.util.Objects;

/**
 * Per-country passport cover and issuer artwork (#135), decoupled from {@link Country#colour()} so a country's territory-map
 * colour stays legible while its passport booklet uses an authentic cloth cover colour, native-script cover titles, and a
 * foil emblem. Pure cosmetic metadata: never affects passport identity, validity, or gate policy.
 *
 * @param coverColour     {@code -1} to inherit {@link Country#colour()}, or {@code 0xRRGGBB} cloth cover colour
 * @param headerLine      optional top overline on the front cover (e.g. {@code "UNION EUROPÉENNE"}, {@code "СОЮЗ СОВЕТСКИХ"}), max 40 chars
 * @param titleLine       optional main issuer title (e.g. {@code "RÉPUBLIQUE FRANÇAISE"}, {@code "СССР"}), max 48 chars; empty uses {@link Country#displayName()}
 * @param documentWord    optional document label at the foot (e.g. {@code "ПАСПОРТ"}, {@code "PAS · PASSPORT"}), max 32 chars; empty uses localised {@code Passport}
 * @param emblem          centre motif on the front cover
 * @param biometricSymbol whether to print the e-passport biometric chip symbol beneath the document word
 */
public record PassportDesign(
        int coverColour,
        String headerLine,
        String titleLine,
        String documentWord,
        Emblem emblem,
        boolean biometricSymbol) {

    public static final int INHERIT_COLOUR = -1;
    public static final int MAX_HEADER = 40, MAX_TITLE = 48, MAX_WORD = 32;

    public enum Emblem { FLAG, CREST, SOVIET, HARP }

    public static final PassportDesign DEFAULT = new PassportDesign(INHERIT_COLOUR, "", "", "", Emblem.FLAG, false);

    public PassportDesign {
        if (coverColour != INHERIT_COLOUR && (coverColour < 0 || (coverColour & 0xFF000000) != 0)) {
            throw new IllegalArgumentException("coverColour must be -1 or 0xRRGGBB");
        }
        headerLine = clean(headerLine, MAX_HEADER, "headerLine");
        titleLine = clean(titleLine, MAX_TITLE, "titleLine");
        documentWord = clean(documentWord, MAX_WORD, "documentWord");
        Objects.requireNonNull(emblem, "emblem");
    }

    public int effectiveCover(int countryColour) {
        return coverColour == INHERIT_COLOUR ? (countryColour & 0xFFFFFF) : coverColour;
    }

    public boolean isDefault() {
        return this.equals(DEFAULT);
    }

    private static String clean(String s, int max, String field) {
        String trimmed = s == null ? "" : s.trim();
        if (trimmed.length() > max) {
            throw new IllegalArgumentException(field + " must be <= " + max + " characters");
        }
        return trimmed;
    }
}
