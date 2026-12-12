package io.github.alexpitcher.borderlink.core.territory;

import java.util.Objects;
import java.util.UUID;

/**
 * A registered piece of border equipment with a stable, unique identity that survives restarts and chunk reloads.
 *
 * @param fromOverride for a gate: the country travellers come from, when an admin resolved an ambiguous placement; empty otherwise
 * @param toOverride   for a gate: the country travellers enter, when an admin resolved an ambiguous placement; empty otherwise
 */
public record Equipment(UUID id, Kind kind, String dimension, int x, int y, int z, String fromOverride, String toOverride) {

    public enum Kind { GATE, KIOSK }

    public Equipment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(dimension, "dimension");
        fromOverride = fromOverride == null ? "" : fromOverride;
        toOverride = toOverride == null ? "" : toOverride;
    }

    public Equipment(UUID id, Kind kind, String dimension, int x, int y, int z) {
        this(id, kind, dimension, x, y, z, "", "");
    }

    public boolean hasOverride() { return !fromOverride.isEmpty() && !toOverride.isEmpty(); }

    public Equipment withOverride(String from, String to) {
        return new Equipment(id, kind, dimension, x, y, z, from, to);
    }

    public boolean sameSpot(String dim, int px, int py, int pz) {
        return dimension.equals(dim) && x == px && y == py && z == pz;
    }
}
