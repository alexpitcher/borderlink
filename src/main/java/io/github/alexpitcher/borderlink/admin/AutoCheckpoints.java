package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;

import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;

import java.util.Set;
import java.util.TreeSet;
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
     * The definitions with this gate's checkpoint set to what the crossing says. Returns the very same instance when nothing
     * changes, so callers can detect "no change" by identity and avoid marking the world dirty.
     */
    public static Definitions ensure(Definitions defs, UUID equipmentId, Assignment.Crossing c, boolean accessible) {
        return ensure(defs, defs.countries().keySet(), equipmentId, c, accessible);
    }

    /** As above, drawing {@code FOREIGNERS} from {@code networkCountries} so another dimension's countries are not listed (#147). */
    public static Definitions ensure(Definitions defs, Set<String> networkCountries, UUID equipmentId, Assignment.Crossing c, boolean accessible) {
        Country f = defs.country(c.origin()).orElseThrow(() -> new IllegalArgumentException("unknown country " + c.origin()));
        // A departure to any country (#258) has no destination country; its checkpoint names it "any country".
        Country t = GateSetting.ANY_COUNTRY.equals(c.destination()) ? null
                : defs.country(c.destination()).orElseThrow(() -> new IllegalArgumentException("unknown country " + c.destination()));
        defs.country(c.authority()).orElseThrow(() -> new IllegalArgumentException("unknown country " + c.authority()));
        Set<String> eligible = switch (c.lane()) {
            case ALL -> Set.of();
            case NATIONALS -> Set.of(c.authority());
            case FOREIGNERS -> {
                Set<String> others = new TreeSet<>();
                for (String id : networkCountries) if (defs.country(id).isPresent() && !id.equals(c.authority())) others.add(id);
                yield others;
            }
        };
        Checkpoint wanted = new Checkpoint(idFor(equipmentId), f.displayName() + " → " + (t == null ? "any country" : t.displayName()), c.origin(), c.destination(),
                c.authority(), eligible, accessible);
        return defs.checkpoint(wanted.id()).filter(wanted::equals).isPresent() ? defs : defs.withCheckpoint(wanted);
    }

    /** The definitions without this gate's checkpoint; the same instance when it had none. */
    public static Definitions remove(Definitions defs, UUID equipmentId) {
        String id = idFor(equipmentId);
        return defs.checkpoint(id).isPresent() ? defs.withoutCheckpoint(id) : defs;
    }
}
