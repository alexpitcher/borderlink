package io.github.alexpitcher.borderlink.core.territory;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A new gate takes its direction from the gates beside it only when they unambiguously agree. */
class DirectionInheritanceTest {

    private static final String DIM = "minecraft:overworld";
    private static final GateSetting ARRIVE_FROM_B = new GateSetting(Direction.ARRIVAL, "b", "", LaneMode.ALL);
    private static final GateSetting LEAVE_TO_B = new GateSetting(Direction.DEPARTURE, "b", "", LaneMode.ALL);

    private static DirectionInheritance.Neighbour n(String dim, int x, int y, int z, String location, GateSetting s) {
        return new DirectionInheritance.Neighbour(dim, x, y, z, location, s);
    }

    @Test
    void aNeighbourThatIsSetUpIsInheritedButItsLaneRuleIsNot() {
        var got = DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "a", new GateSetting(Direction.ARRIVAL, "b", "", LaneMode.NATIONALS))));
        assertTrue(got.isPresent());
        assertEquals(Direction.ARRIVAL, got.get().direction());
        assertEquals("b", got.get().foreign());
        assertEquals(LaneMode.ALL, got.get().lane(), "a restricted lane beside it was a deliberate choice, not a default");
    }

    @Test
    void severalNeighboursThatAgreeAreInheritedAndOnesThatDisagreeAreNot() {
        assertTrue(DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "a", ARRIVE_FROM_B), n(DIM, -6, 64, 3, "a", ARRIVE_FROM_B))).isPresent());
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "a", ARRIVE_FROM_B), n(DIM, -6, 64, 3, "a", LEAVE_TO_B))));
    }

    @Test
    void onlySetUpGatesInTheSameCountryDimensionAndReachCount() {
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "a", GateSetting.NONE))), "an unset neighbour says nothing");
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "c", ARRIVE_FROM_B))), "another country's gate");
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n("minecraft:the_nether", 4, 64, 0, "a", ARRIVE_FROM_B))), "another dimension");
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, FacilityPlanner.REACH + 1, 64, 0, "a", ARRIVE_FROM_B))), "out of reach");
        assertEquals(Optional.empty(), DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, 0, 64 + FacilityPlanner.VERTICAL + 1, 0, "a", ARRIVE_FROM_B))), "too far up");
        assertTrue(DirectionInheritance.choose("a", DIM, 0, 64, 0, List.of(n(DIM, FacilityPlanner.REACH, 64, -FacilityPlanner.REACH, "a", ARRIVE_FROM_B))).isPresent(), "just within reach");
        assertEquals(Optional.empty(), DirectionInheritance.choose("", DIM, 0, 64, 0, List.of(n(DIM, 4, 64, 0, "", ARRIVE_FROM_B))), "outside every country there is nothing to inherit for");
    }
}
