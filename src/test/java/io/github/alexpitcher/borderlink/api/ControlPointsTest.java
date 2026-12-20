package io.github.alexpitcher.borderlink.api;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ControlPointsTest {

    private static final String OW = "minecraft:overworld";

    private static Equipment gate(int x) { return new Equipment(UUID.randomUUID(), "borderlink:gate", OW, x, 64, 0); }

    private static Assignment crossing(Equipment e) {
        return e.x() == 99 ? new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, "fr")
                : new Assignment.Crossing("fr", "uk", io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY, "fr", "uk", LaneMode.ALL, Assignment.Basis.ADMIN_SETTING);
    }

    @Test
    void onlyResolvedCrossingsAreControlPointsAndAreOrderedByPosition() {
        Equipment a = gate(20), b = gate(10), unset = gate(99);
        var list = ControlPoints.of(List.of(a, b, unset), ControlPointsTest::crossing, id -> BmsState.Ops.NORMAL);
        assertEquals(List.of(b.id().toString(), a.id().toString()), list.stream().map(ApiControlPoint::id).toList());
        ApiControlPoint first = list.get(0);
        assertEquals("fr", first.locationCountryId());
        assertEquals("fr", first.originCountryId());
        assertEquals("uk", first.destinationCountryId());
        assertEquals("uk", first.authorityCountryId());
        assertTrue(first.active());
    }

    @Test
    void closedOrMaintenanceGatesAreInactiveButStillListed() {
        Equipment a = gate(1), b = gate(2), c = gate(3);
        var list = ControlPoints.of(List.of(a, b, c), ControlPointsTest::crossing,
                id -> id.equals(a.id()) ? BmsState.Ops.CLOSED : id.equals(b.id()) ? BmsState.Ops.MAINTENANCE : BmsState.Ops.NORMAL);
        assertEquals(List.of(false, false, true), list.stream().map(ApiControlPoint::active).toList());
    }
}
