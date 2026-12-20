package io.github.alexpitcher.borderlink.api;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdvisoriesTest {

    private static final Map<String, String> NAMES = Map.of("fr", "France", "uk", "United Kingdom");

    private static ApiControlPoint point(UUID id) {
        return new ApiControlPoint(id.toString(), "minecraft:overworld", 1, 64, 1, "fr", "fr", "uk", "uk", true);
    }

    @Test
    void onlyClosedAndMaintenanceCrossingsAreAdvisories() {
        UUID open = UUID.randomUUID(), closed = UUID.randomUUID(), maint = UUID.randomUUID();
        var overrides = Map.of(closed, new BmsState.Override(BmsState.Ops.CLOSED, "Admin", 1000L), maint, new BmsState.Override(BmsState.Ops.MAINTENANCE, "Admin", 2000L));
        var list = Advisories.of(List.of(point(open), point(closed), point(maint)), id -> Optional.ofNullable(overrides.get(id)), NAMES::get);
        assertEquals(2, list.size());
        ApiAdvisory c = list.stream().filter(a -> a.kind() == ApiAdvisory.Kind.CROSSING_CLOSED).findFirst().orElseThrow();
        assertEquals(closed + ":CROSSING_CLOSED", c.id());
        assertEquals("borderlink.advisory.crossing_closed", c.messageKey());
        assertEquals(List.of("France", "United Kingdom"), c.messageArgs());
        assertEquals(1000L, c.startedMillisUtc());
        assertEquals("uk", c.authorityCountryId());
        assertEquals("borderlink.advisory.crossing_maintenance",
                list.stream().filter(a -> a.kind() == ApiAdvisory.Kind.CROSSING_MAINTENANCE).findFirst().orElseThrow().messageKey());
    }

    @Test
    void noOverridesMeansNoAdvisories() {
        assertEquals(List.of(), Advisories.of(List.of(point(UUID.randomUUID())), id -> Optional.empty(), NAMES::get));
    }
}
