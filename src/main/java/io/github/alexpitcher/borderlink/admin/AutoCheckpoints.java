package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;

import java.util.UUID;

/**
 * Checkpoints that the territory system creates for a gate on its own, one per gate, named after the gate's identity so they
 * can never collide with hand-written checkpoints from datapacks or imports. They are derived data: the map decides which
 * countries they join, and they disappear when the gate stops being a border.
 */
public final class AutoCheckpoints {

    public static final String PREFIX = "borderlink:gate/";

    private AutoCheckpoints() {}

    public static String idFor(UUID equipmentId) {
        return PREFIX + equipmentId.toString().replace("-", "");
    }

    public static boolean isAuto(String checkpointId) {
        return checkpointId != null && checkpointId.startsWith(PREFIX);
    }

    /**
     * The definitions with this gate's checkpoint set to {@code from -> to}. Returns the very same instance when nothing
     * changes, so callers can detect "no change" by identity and avoid marking the world dirty.
     */
    public static Definitions ensure(Definitions defs, UUID equipmentId, String from, String to, boolean accessible) {
        Country f = defs.country(from).orElseThrow(() -> new IllegalArgumentException("unknown country " + from));
        Country t = defs.country(to).orElseThrow(() -> new IllegalArgumentException("unknown country " + to));
        Checkpoint wanted = new Checkpoint(idFor(equipmentId), f.displayName() + " → " + t.displayName(), from, to, java.util.Set.of(), accessible);
        return defs.checkpoint(wanted.id()).filter(wanted::equals).isPresent() ? defs : defs.withCheckpoint(wanted);
    }

    /** The definitions without this gate's checkpoint; the same instance when it had none. */
    public static Definitions remove(Definitions defs, UUID equipmentId) {
        String id = idFor(equipmentId);
        return defs.checkpoint(id).isPresent() ? defs.withoutCheckpoint(id) : defs;
    }
}
