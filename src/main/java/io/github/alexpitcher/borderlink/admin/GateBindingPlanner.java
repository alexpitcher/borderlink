package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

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
        FacilityAssigner.assign(data, gate, a);
        if (a instanceof Assignment.Crossing c) {
            var defs = AutoCheckpoints.ensure(data.definitions(), gate.id(), c, width > 1);
            if (defs != data.definitions()) data.setDefinitions(defs);
            return new Plan(a, AutoCheckpoints.idFor(gate.id()), true);
        }
        var defs = AutoCheckpoints.remove(data.definitions(), gate.id());
        if (defs != data.definitions()) data.setDefinitions(defs);
        return new Plan(a, "", false);
    }
}
