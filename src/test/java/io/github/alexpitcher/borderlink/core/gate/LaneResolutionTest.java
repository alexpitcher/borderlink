package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.gate.LaneResolution.Choice;
import io.github.alexpitcher.borderlink.core.gate.LaneResolution.Kind;
import io.github.alexpitcher.borderlink.core.gate.LaneResolution.Owner;
import io.github.alexpitcher.borderlink.core.gate.LaneResolution.Verdict;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaneResolutionTest {

    private static Choice c(boolean ev, boolean cv, boolean ef, boolean cf, GateFlow remembered, boolean legacy) {
        return LaneResolution.chooseLayout(ev, cv, ef, cf, remembered, legacy);
    }

    @Test
    void aFreeStandingLaneHasOneReadingAndNeedsNoDecision() {
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.ENTRY_SCAN), c(true, false, true, true, null, false));
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.CHAMBER_SCAN), c(false, true, true, true, null, false));
    }

    @Test
    void noCompleteReadingIsInvalidNotBlocked() {
        assertEquals(Kind.INVALID, c(false, false, true, true, GateFlow.ENTRY_SCAN, true).kind());
    }

    @Test
    void aReadingWhoseDoorsBelongToAnotherLaneIsNotAvailable() {
        // the chamber reader beside its exit door also "sees" the next lane's entry ahead: that reading's doors are held by the next lane
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.CHAMBER_SCAN), c(true, true, false, true, null, false));
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.ENTRY_SCAN), c(true, true, true, false, null, false));
    }

    @Test
    void whenEveryReadingIsHeldElsewhereTheLaneIsBlocked() {
        assertEquals(Kind.BLOCKED, c(true, true, false, false, GateFlow.ENTRY_SCAN, true).kind());
        assertEquals(Kind.BLOCKED, c(true, false, false, true, null, false).kind());
    }

    @Test
    void twoPossibleReadingsAreAmbiguousForANewReader() {
        assertEquals(Kind.AMBIGUOUS, c(true, true, true, true, null, false).kind());
    }

    @Test
    void aReaderKeepsTheLayoutItAlreadyServes() {
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.CHAMBER_SCAN), c(true, true, true, true, GateFlow.CHAMBER_SCAN, false));
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.ENTRY_SCAN), c(true, true, true, true, GateFlow.ENTRY_SCAN, false));
    }

    @Test
    void aReaderFromBeforeLayoutsWereRememberedKeepsTheOriginalReading() {
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.ENTRY_SCAN), c(true, true, true, true, null, true));
    }

    @Test
    void aRememberedLayoutNeverOverridesTheOnlyAvailableReading() {
        // the build changed: the old layout is no longer complete, the other one is
        assertEquals(new Choice(Kind.LAYOUT, GateFlow.CHAMBER_SCAN), c(false, true, true, true, GateFlow.ENTRY_SCAN, false));
    }

    @Test
    void ownershipVerdicts() {
        assertEquals(Verdict.KEEP, LaneResolution.verdict(Owner.ME));
        assertEquals(Verdict.CLAIM, LaneResolution.verdict(Owner.NONE));
        assertEquals(Verdict.CLAIM, LaneResolution.verdict(Owner.STALE));
        assertEquals(Verdict.REJECT, LaneResolution.verdict(Owner.OTHER_LIVE));
        assertEquals(Verdict.WAIT, LaneResolution.verdict(Owner.UNKNOWN));
    }

    @Test
    void aLaneIsUsableOnlyWhenEveryDoorIs() {
        assertTrue(LaneResolution.usable(List.of(Owner.ME, Owner.NONE, Owner.STALE)));
        assertFalse(LaneResolution.usable(List.of(Owner.ME, Owner.OTHER_LIVE)));
        assertFalse(LaneResolution.usable(List.of(Owner.NONE, Owner.UNKNOWN)));
        assertTrue(LaneResolution.usable(List.of()));
    }
}
