package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.FacilityPlanner;
import io.github.alexpitcher.borderlink.core.territory.FacilityRegistry;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Puts a gate in a facility without anyone configuring anything: by where it stands and which country governs it
 * ({@link FacilityPlanner}). A gate that is not a crossing is in no facility; a crossing that changed authority moves to a
 * facility of its new authority; an ambiguous placement is left unassigned and reported (an administrator chooses).
 */
public final class FacilityAssigner {

    public enum Outcome { UNCHANGED, JOINED, CREATED, LEFT, AMBIGUOUS }

    private FacilityAssigner() {}

    public static Outcome assign(BorderLinkData data, Equipment gate, Assignment assignment) {
        FacilityRegistry facilities = data.territory().facilities();
        if (!(assignment instanceof Assignment.Crossing c)) {
            return facilities.leave(gate.id()) ? Outcome.LEFT : Outcome.UNCHANGED;
        }
        var current = facilities.facilityOf(gate.id());
        if (current.isPresent() && current.get().country().equals(c.authority()) && current.get().dimension().equals(gate.dimension())) return Outcome.UNCHANGED;
        if (current.isPresent()) facilities.leave(gate.id());    // it changed hands: it belongs with its new authority's lanes

        List<FacilityPlanner.Member> members = new ArrayList<>();
        for (var f : facilities.all()) {
            for (UUID other : facilities.membersOf(f.id())) {
                if (other.equals(gate.id())) continue;
                data.territory().equipment().get(other).ifPresent(e -> members.add(new FacilityPlanner.Member(f.id(), f.country(), e.dimension(), e.x(), e.y(), e.z())));
            }
        }
        FacilityPlanner.Plan plan = FacilityPlanner.plan(c.authority(), gate.dimension(), gate.x(), gate.y(), gate.z(), members);
        if (plan instanceof FacilityPlanner.Join j) {
            facilities.join(gate.id(), j.facility());
            return Outcome.JOINED;
        }
        if (plan instanceof FacilityPlanner.Create) {
            var f = facilities.create(c.authority(), gate.dimension(), facilities.nextAutoName(c.authority()), true, UUID::randomUUID);
            facilities.join(gate.id(), f.id());
            return Outcome.CREATED;
        }
        return Outcome.AMBIGUOUS;
    }
}
