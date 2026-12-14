package io.github.alexpitcher.borderlink.core.gate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The game clock and the daily window: Minecraft tick 0 is 06:00, and a window may run past midnight. */
class GateScheduleTest {

    @Test
    void theGameClockStartsAtSixInTheMorning() {
        assertEquals(6 * 60, GateSchedule.clockMinute(0));
        assertEquals(12 * 60, GateSchedule.clockMinute(6000));
        assertEquals(18 * 60, GateSchedule.clockMinute(12000));
        assertEquals(0, GateSchedule.clockMinute(18000));
        assertEquals(6 * 60, GateSchedule.clockMinute(24000), "a new day");
        assertEquals(GateSchedule.clockMinute(5000), GateSchedule.clockMinute(5000 + 24000 * 7), "any later day");
        assertEquals(GateSchedule.clockMinute(23999), GateSchedule.clockMinute(-1), "negative times wrap");
    }

    @Test
    void aDaytimeWindowIsOpenFromOpenUpToButNotIncludingClose() {
        var s = GateSchedule.of("08:00", "20:00").orElseThrow();
        assertFalse(s.isOpenAtMinute(7 * 60 + 59));
        assertTrue(s.isOpenAtMinute(8 * 60));
        assertTrue(s.isOpenAtMinute(19 * 60 + 59));
        assertFalse(s.isOpenAtMinute(20 * 60));
        assertTrue(s.isOpen(6000), "noon");
        assertFalse(s.isOpen(18000), "midnight");
    }

    @Test
    void aWindowMayRunPastMidnight() {
        var s = GateSchedule.of("20:00", "06:00").orElseThrow();
        assertTrue(s.isOpenAtMinute(23 * 60));
        assertTrue(s.isOpenAtMinute(0));
        assertTrue(s.isOpenAtMinute(5 * 60 + 59));
        assertFalse(s.isOpenAtMinute(6 * 60));
        assertFalse(s.isOpenAtMinute(12 * 60));
        assertTrue(s.isOpen(18000), "midnight");
        assertFalse(s.isOpen(6000), "noon");
    }

    @Test
    void timesAreParsedStrictly() {
        assertEquals(java.util.Optional.of(8 * 60 + 5), GateSchedule.parseClock("08:05"));
        assertEquals(java.util.Optional.of(23 * 60 + 59), GateSchedule.parseClock(" 23:59 "));
        for (String bad : new String[]{"", "8", "24:00", "12:60", "ab:cd", "-1:00", "12:00:00", null}) assertTrue(GateSchedule.parseClock(bad).isEmpty(), "rejects " + bad);
        assertTrue(GateSchedule.of("08:00", "08:00").isEmpty(), "open and close must differ");
        assertThrows(IllegalArgumentException.class, () -> new GateSchedule(5, 5));
        assertEquals("08:00-20:30", GateSchedule.of("8:00", "20:30").orElseThrow().text());
    }
}
