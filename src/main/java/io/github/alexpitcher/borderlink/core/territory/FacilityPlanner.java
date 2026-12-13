package io.github.alexpitcher.borderlink.core.territory;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Which facility a new lane belongs to, decided from where it stands. Nothing to configure in the unambiguous cases:
 * <ul>
 *   <li>no facility of the governing country has a lane within reach: a new facility is created;</li>
 *   <li>exactly one has: the lane joins it;</li>
 *   <li>two or more have: the lane is left out ({@link Ambiguous}) until an administrator chooses; the planner never picks one.</li>
 * </ul>
 * "Within reach" is {@value #REACH} blocks horizontally (either axis) and {@value #VERTICAL} vertically, in the same dimension,
 * and only lanes of the same governing country count (a foreign-run checkpoint on shared soil is its own facility).
 */
public final class FacilityPlanner {

    public static final int REACH = 24;
    public static final int VERTICAL = 12;

    private FacilityPlanner() {}

    /** One lane already in a facility. */
    public record Member(UUID facility, String country, String dimension, int x, int y, int z) {}

    public sealed interface Plan {}
    public record Join(UUID facility) implements Plan {}
    public record Create() implements Plan {}
    public record Ambiguous(Set<UUID> facilities) implements Plan {}

    public static Plan plan(String country, String dimension, int x, int y, int z, Collection<Member> members) {
        Set<UUID> near = new LinkedHashSet<>();
        for (Member m : members) {
            if (!m.country().equals(country) || !m.dimension().equals(dimension)) continue;
            if (Math.abs(m.x() - x) <= REACH && Math.abs(m.z() - z) <= REACH && Math.abs(m.y() - y) <= VERTICAL) near.add(m.facility());
        }
        if (near.isEmpty()) return new Create();
        if (near.size() == 1) return new Join(near.iterator().next());
        return new Ambiguous(near);
    }
}
