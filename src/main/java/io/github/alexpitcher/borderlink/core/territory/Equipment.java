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
 * @param setting for a gate: the administrator's choices (direction, foreign country, ...); {@link GateSetting#NONE} otherwise
 */
public record Equipment(UUID id, String type, String dimension, int x, int y, int z, GateSetting setting,
                        int entryX, int entryZ, int exitX, int exitZ) {

    public Equipment {
        Objects.requireNonNull(id, "id");
        if (type == null || type.isBlank()) throw new IllegalArgumentException("equipment type must not be blank");
        Objects.requireNonNull(dimension, "dimension");
        setting = setting == null ? GateSetting.NONE : setting;
    }

    public Equipment(UUID id, String type, String dimension, int x, int y, int z) {
        this(id, type, dimension, x, y, z, GateSetting.NONE, x, z, x, z);
    }

    public Equipment withSetting(GateSetting s) {
        return new Equipment(id, type, dimension, x, y, z, s, entryX, entryZ, exitX, exitZ);
    }

    public Equipment withApproach(int entryX, int entryZ, int exitX, int exitZ) {
        return new Equipment(id, type, dimension, x, y, z, setting, entryX, entryZ, exitX, exitZ);
    }

    public boolean sameSpot(String dim, int px, int py, int pz) {
        return dimension.equals(dim) && x == px && y == py && z == pz;
    }
}
