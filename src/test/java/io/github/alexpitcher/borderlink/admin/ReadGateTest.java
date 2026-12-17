package io.github.alexpitcher.borderlink.admin;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReadGateTest {
    @Test void anAnswerIsAcceptedOnceWhileItsReadIsPending() {
        ReadGate g = new ReadGate();
        long t = g.begin(0);
        assertTrue(g.busy());
        assertTrue(g.accept(t));
        assertFalse(g.busy());
        assertFalse(g.accept(t), "one answer per read");
    }

    @Test void aLateAnswerAfterTheTimeoutIsDropped() {
        ReadGate g = new ReadGate();
        long t = g.begin(100);
        assertFalse(g.timeOut(150, TimetableSessions.TIMEOUT_TICKS), "not yet");
        assertTrue(g.timeOut(100 + TimetableSessions.TIMEOUT_TICKS, TimetableSessions.TIMEOUT_TICKS));
        assertFalse(g.accept(t), "the player was told nothing changed, so the late answer must not change anything");
    }

    @Test void aLateAnswerAfterANewRequestCannotActOrOverwriteTheNewOne() {
        ReadGate g = new ReadGate();
        long first = g.begin(0);
        g.timeOut(TimetableSessions.TIMEOUT_TICKS, TimetableSessions.TIMEOUT_TICKS);
        long second = g.begin(TimetableSessions.TIMEOUT_TICKS + 1);
        assertFalse(g.accept(first), "the stale read is not the pending one");
        assertTrue(g.busy(), "and it did not release the newer read");
        assertTrue(g.accept(second));
    }

    @Test void aSupersededReadIsDroppedEvenWithoutATimeout() {
        ReadGate g = new ReadGate();
        long first = g.begin(0);
        long second = g.begin(1);
        assertFalse(g.accept(first));
        assertTrue(g.accept(second));
    }

    @Test void closingTheSessionInvalidatesTheRead() {
        ReadGate g = new ReadGate();
        long t = g.begin(0);
        g.invalidate();
        assertFalse(g.accept(t));
    }

    @Test void thePlayerMovingAwayChangingDimensionOrLosingTheBlockEndsTheSessionBeforeAnyChange() {
        double near = 5 * 5, far = (TimetableSessions.MAX_DISTANCE + 1) * (TimetableSessions.MAX_DISTANCE + 1);
        assertNull(TimetableSessions.check(true, true, near, true));
        assertEquals("borderlink.timetable.err.too_far", TimetableSessions.check(true, true, far, true));
        assertEquals("borderlink.timetable.err.too_far", TimetableSessions.check(true, false, near, true), "other dimension");
        assertEquals("borderlink.timetable.err.block_gone", TimetableSessions.check(true, true, near, false));
        assertEquals("borderlink.timetable.err.unauthorized", TimetableSessions.check(false, true, near, true));
    }
}
