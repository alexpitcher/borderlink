package io.github.alexpitcher.borderlink.core.territory;

import java.util.Objects;
import java.util.UUID;

/**
 * A registered piece of border equipment with a stable, unique identity that survives restarts and chunk reloads.
 *
 * <p>{@code entryX/entryZ} and {@code exitX/exitZ} are the block columns just outside the two ends of a gate lane (where
 * travellers wait, and where they arrive). The gate controller records them when its lane is valid, so the assignment can be
 * worked out from the registry alone, without loading chunks. For a kiosk both equal its own column.
 *
 * @param fromOverride for a gate: the country travellers come from, when an admin resolved an ambiguous placement; empty otherwise
 * @param toOverride   for a gate: the country travellers enter, when an admin resolved an ambiguous placement; empty otherwise
 */
public record Equipment(UUID id, String type, String dimension, int x, int y, int z, String fromOverride, String toOverride,
                        int entryX, int entryZ, int exitX, int exitZ) {

    public Equipment {
        Objects.requireNonNull(id, "id");
        if (type == null || type.isBlank()) throw new IllegalArgumentException("equipment type must not be blank");
        Objects.requireNonNull(dimension, "dimension");
        fromOverride = fromOverride == null ? "" : fromOverride;
        toOverride = toOverride == null ? "" : toOverride;
    }

    public Equipment(UUID id, String type, String dimension, int x, int y, int z) {
        this(id, type, dimension, x, y, z, "", "", x, z, x, z);
    }

    public Equipment(UUID id, String type, String dimension, int x, int y, int z, String fromOverride, String toOverride) {
        this(id, type, dimension, x, y, z, fromOverride, toOverride, x, z, x, z);
    }

    public boolean hasOverride() { return !fromOverride.isEmpty() && !toOverride.isEmpty(); }

    public Equipment withOverride(String from, String to) {
        return new Equipment(id, type, dimension, x, y, z, from, to, entryX, entryZ, exitX, exitZ);
    }

    public Equipment withApproach(int entryX, int entryZ, int exitX, int exitZ) {
        return new Equipment(id, type, dimension, x, y, z, fromOverride, toOverride, entryX, entryZ, exitX, exitZ);
    }

    public boolean sameSpot(String dim, int px, int py, int pz) {
        return dimension.equals(dim) && x == px && y == py && z == pz;
    }
}
