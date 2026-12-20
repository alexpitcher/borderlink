package io.github.alexpitcher.borderlink.api;

/**
 * A country as another mod may see it.
 *
 * @param id          stable country id (for example {@code fr})
 * @param displayName the name shown to players
 * @param colour      map colour as {@code 0xRRGGBB}
 */
public record ApiCountry(String id, String displayName, int colour) {}
