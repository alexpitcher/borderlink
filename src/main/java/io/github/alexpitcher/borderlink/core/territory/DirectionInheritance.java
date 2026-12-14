package io.github.alexpitcher.borderlink.core.territory;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * A new gate beside gates that an administrator has already set up should not need setting up again. When every set-up gate within reach
 * of it, in the same country, says the same thing (which way travellers go, which foreign country is at the other end, who runs it), the
 * new gate takes that. When they disagree, or none is set up, nothing is inferred: the gate waits for an administrator as before.
 *
 * <p>Only the direction, foreign country and authority are inherited. The lane rule is not (a citizens-only or accessible lane beside an
 * ordinary one is a deliberate choice, so a new lane starts as an ordinary one). "Within reach" is the same distance that decides whether
 * a lane joins a facility ({@link FacilityPlanner#REACH}).
 */
public final class DirectionInheritance {

    private DirectionInheritance() {}

    /** A gate that is already registered: where it stands, the country it stands in, and what an administrator set on it. */
    public record Neighbour(String dimension, int x, int y, int z, String location, GateSetting setting) {}

    public static Optional<GateSetting> choose(String location, String dimension, int x, int y, int z, Collection<Neighbour> neighbours) {
        if (location == null || location.isEmpty()) return Optional.empty();
        Set<GateSetting> agreed = new LinkedHashSet<>();
        for (Neighbour n : neighbours) {
            if (!n.dimension().equals(dimension) || !n.location().equals(location) || !n.setting().isSet()) continue;
            if (Math.abs(n.x() - x) > FacilityPlanner.REACH || Math.abs(n.z() - z) > FacilityPlanner.REACH || Math.abs(n.y() - y) > FacilityPlanner.VERTICAL) continue;
            agreed.add(new GateSetting(n.setting().direction(), n.setting().foreign(), n.setting().authority(), LaneMode.ALL));
        }
        return agreed.size() == 1 ? Optional.of(agreed.iterator().next()) : Optional.empty();
    }
}
