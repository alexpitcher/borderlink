package io.github.alexpitcher.borderlink.core.territory;

/** A requested change to the territory map. Applied in batches by {@link TerritoryRegistry#applyBatch}. */
public sealed interface Edit {

    /** Claim a new rectangle for a country. The server assigns the region id. */
    record Add(String countryId, String dimension, Rect rect) implements Edit {}

    /** Move or resize an existing region. */
    record Reshape(String regionId, Rect rect) implements Edit {}

    /** Give a region up. */
    record Remove(String regionId) implements Edit {}
}
