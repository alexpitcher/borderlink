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
    public ApiCountry {
        languages = languages == null ? List.of() : List.copyOf(languages);
    }
}
