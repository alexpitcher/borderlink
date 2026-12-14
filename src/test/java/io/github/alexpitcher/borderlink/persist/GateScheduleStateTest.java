package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.gate.GateSchedule;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A gate's opening hours are administrative state: kept across a restart, forgotten with the gate, never confused with a closure. */
class GateScheduleStateTest {

    @Test
    void aScheduleSurvivesARoundTripAndIsIndependentOfTheOperatingOverride() {
        var bms = new BmsState();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(bms.setSchedule(a, new GateSchedule(8 * 60, 20 * 60)));
        assertTrue(bms.setSchedule(b, new GateSchedule(22 * 60, 6 * 60)));
        assertFalse(bms.setSchedule(a, new GateSchedule(8 * 60, 20 * 60)), "setting the same hours again changes nothing");
        assertEquals(BmsState.Ops.NORMAL, bms.opsOf(a), "hours are not a closure");

        var back = DataNbt.read(DataNbt.write(new PassportRegistry(), new CrossingLog(), Definitions.EMPTY, new TerritoryState(), new BorderLedger(), bms));
        assertEquals(new GateSchedule(8 * 60, 20 * 60), back.bms().scheduleOf(a).orElseThrow());
        assertEquals(new GateSchedule(22 * 60, 6 * 60), back.bms().scheduleOf(b).orElseThrow());
    }

    @Test
    void clearingAndForgettingAGateDropsItsHours() {
        var bms = new BmsState();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        bms.setSchedule(a, new GateSchedule(60, 120));
        bms.setSchedule(b, new GateSchedule(60, 120));
        long stamp = bms.stamp();
        assertTrue(bms.setSchedule(a, null));
        assertTrue(bms.stamp() > stamp, "gates notice the change");
        assertFalse(bms.setSchedule(a, null), "nothing to clear");
        bms.forget(b);
        assertTrue(bms.scheduleOf(b).isEmpty(), "a removed gate leaves no schedule behind");
        assertTrue(bms.schedules().isEmpty());
    }
}
