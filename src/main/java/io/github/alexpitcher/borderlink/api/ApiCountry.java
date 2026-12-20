package io.github.alexpitcher.borderlink.api;

import java.util.List;

/**
 * A country as another mod may see it.
 *
 * @param id          stable country id (for example {@code fr})
 * @param displayName the name shown to players
 * @param colour      map colour as {@code 0xRRGGBB}
 * @param languages   language codes in the country's own order (for example {@code ["fr", "en"]}); empty when none are set. Immutable.
 *                    Added in API 1.5.
 */
public record ApiCountry(String id, String displayName, int colour, List<String> languages) {
    /** The pre-1.5 shape, kept so a consumer compiled against API 1.0-1.4 that constructs an {@code ApiCountry} still links. Languages are empty. */
    public ApiCountry(String id, String displayName, int colour) {
        this(id, displayName, colour, List.of());
    }

    public ApiCountry {
        languages = languages == null ? List.of() : List.copyOf(languages);
    }
}
