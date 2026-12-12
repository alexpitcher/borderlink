package io.github.alexpitcher.borderlink.core.territory;

import java.util.Objects;

/**
 * One rectangle of territory belonging to a country. A country may own many regions (islands, exclaves, both sides of
 * a tunnel). Regions are independent of any block: removing a gate or terminal never changes them.
 *
 * @param id        stable, never reused within a world ({@code r1}, {@code r2}, ...)
 * @param countryId id of the owning country (a {@link io.github.alexpitcher.borderlink.core.model.Country})
 * @param dimension dimension id such as {@code minecraft:overworld}; regions never apply across dimensions
 */
public record Region(String id, String countryId, String dimension, Rect rect) {
    public Region {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("region id must not be blank");
        if (countryId == null || countryId.isBlank()) throw new IllegalArgumentException("country must not be blank");
        if (dimension == null || dimension.isBlank()) throw new IllegalArgumentException("dimension must not be blank");
        Objects.requireNonNull(rect, "rect");
    }

    public boolean contains(String dim, int x, int z) {
        return dimension.equals(dim) && rect.contains(x, z);
    }
}
