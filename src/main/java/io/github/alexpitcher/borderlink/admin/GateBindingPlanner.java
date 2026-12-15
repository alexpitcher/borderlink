package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.DirectionInheritance;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Decides what a gate controller should be bound to, from the territory map. Pure with respect to the world: it only
 * reads the registry and (when a gate becomes or stops being a border) edits the generated checkpoint definitions.
 *
 * <p>A gate an operator bound by hand (the {@code /borderlink bind} command, or a datapack checkpoint) is never touched:
 * manual wins, so existing worlds and deliberate setups keep working exactly as before.
 */
public final class GateBindingPlanner {

    /** @param checkpointId what the reader should be bound to; empty means unbound (safely disabled) */
    public record Plan(Assignment assignment, String checkpointId, boolean auto) {}

    private GateBindingPlanner() {}

    public static Plan plan(BorderLinkData data, Equipment gate, int width, String currentCheckpoint, boolean currentlyAuto) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), gate, id -> data.definitions().country(id).isPresent());
        if (!currentCheckpoint.isEmpty() && !currentlyAuto) {
            return new Plan(a, currentCheckpoint, false);        // manual binding wins; so does a manual facility (the territory system does not group a hand-bound gate)
        }
        if (a instanceof Assignment.Unassigned u && u.reason() == Assignment.Reason.NEEDS_DIRECTION && !gate.setting().isSet()) {
            Equipment inherited = inheritDirection(data, gate, u.location());
            if (inherited != null) {
                gate = inherited;
                a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), gate, id -> data.definitions().country(id).isPresent());
            }
        }
        FacilityAssigner.assign(data, gate, a);
        if (a instanceof Assignment.Crossing c) {
            var pool = data.passportsAcrossDimensions() ? data.definitions().countries().keySet() : NetworkScope.countriesIn(data, gate.dimension());
            var defs = AutoCheckpoints.ensure(data.definitions(), pool, gate.id(), c, width > 1);
            if (defs != data.definitions()) data.setDefinitions(defs);
            return new Plan(a, AutoCheckpoints.idFor(gate.id()), true);
        }
        var defs = AutoCheckpoints.remove(data.definitions(), gate.id());
        if (defs != data.definitions()) data.setDefinitions(defs);
        return new Plan(a, "", false);
    }

    /**
     * A gate nobody has set up, beside gates that were: take their direction when they all agree ({@link DirectionInheritance}). Returns the
     * gate as now registered, or null when nothing was inherited (no set-up neighbour, they disagree, or what they say is not valid here).
     */
    private static Equipment inheritDirection(BorderLinkData data, Equipment gate, String location) {
        var map = data.territory().map();
        List<DirectionInheritance.Neighbour> near = new ArrayList<>();
        for (Equipment e : data.territory().equipment().ofType(BuiltinEquipmentTypes.GATE)) {
            if (e.id().equals(gate.id())) continue;
            near.add(new DirectionInheritance.Neighbour(e.dimension(), e.x(), e.y(), e.z(), BuiltinEquipmentTypes.locationOf(map, e).orElse(""), e.setting()));
        }
        var chosen = DirectionInheritance.choose(location, gate.dimension(), gate.x(), gate.y(), gate.z(), near);
        if (chosen.isEmpty()) return null;
        Equipment candidate = gate.withSetting(chosen.get());
        if (!(BorderLinkServices.equipmentTypes().assign(map, candidate, id -> data.definitions().country(id).isPresent()) instanceof Assignment.Crossing)) return null;
        data.territory().equipment().update(candidate);
        var g = chosen.get();
        data.territory().audit().add(System.currentTimeMillis(), SYSTEM, "BorderLink (automatic)", "gate " + gate.id().toString().substring(0, 8) + " at " + gate.x() + ","
                + gate.y() + "," + gate.z() + " took its direction from the gates beside it: " + (g.direction() == Direction.ARRIVAL ? "arrivals from " : "departures to ") + g.foreign(),
                List.of(location));
        return candidate;
    }

    private static final UUID SYSTEM = new UUID(0L, 0L);
}
