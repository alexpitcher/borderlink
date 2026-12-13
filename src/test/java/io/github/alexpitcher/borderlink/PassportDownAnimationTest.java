package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.client.PassportDownAnimation;
import io.github.alexpitcher.borderlink.client.ReaderDisplay;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PassportDownAnimationTest {
    @Test
    void sweepRequiresBothVerificationAndThisReadersRestingPassport() {
        String checking = "borderlink.status.checking";
        var sweep = ReaderDisplay.DeckMode.SWEEP;
        assertEquals(sweep, ReaderDisplay.deck(checking, "PROCESSING", 7F).mode());
        assertNotEquals(sweep, ReaderDisplay.deck(checking, "PROCESSING", -1F).mode());
        assertNotEquals(sweep, ReaderDisplay.deck(checking, "PROCESSING", 6.9F).mode());
        assertNotEquals(sweep, ReaderDisplay.deck(checking, "PROCESSING", 25F).mode());
        assertNotEquals(sweep, ReaderDisplay.deck(checking, "EMERGENCY", 12F).mode());
        assertNotEquals(sweep, ReaderDisplay.deck("borderlink.denial.expired", "OPENING_RETURN", 12F).mode());
    }

    @Test
    void itDescendsRestsOnThePadAndIsLiftedAway() {
        assertEquals(PassportDownAnimation.START_HEIGHT, PassportDownAnimation.height(0F), 1e-4);
        float prev = Float.MAX_VALUE;
        for (float a = 0; a <= PassportDownAnimation.DESCEND; a += 0.5F) { float h = PassportDownAnimation.height(a); assertTrue(h <= prev + 1e-6, "monotone descent"); prev = h; }
        assertEquals(0F, PassportDownAnimation.height(PassportDownAnimation.DESCEND), 1e-4, "flat on the pad");
        assertEquals(0F, PassportDownAnimation.height(PassportDownAnimation.DESCEND + PassportDownAnimation.REST / 2), 1e-6, "rests");
        assertEquals(0F, PassportDownAnimation.tilt(PassportDownAnimation.DESCEND), 1e-4);
        assertEquals(PassportDownAnimation.START_HEIGHT, PassportDownAnimation.height(PassportDownAnimation.TOTAL), 1e-4, "lifted away at the end");
        assertEquals(0F, PassportDownAnimation.slide(PassportDownAnimation.DESCEND + 2F), 1e-6, "no slide before the lift");
        assertEquals(PassportDownAnimation.SLIDE, PassportDownAnimation.slide(PassportDownAnimation.TOTAL), 1e-4);
        assertTrue(PassportDownAnimation.active(1F)); assertFalse(PassportDownAnimation.active(-1F)); assertFalse(PassportDownAnimation.active(PassportDownAnimation.TOTAL + 1F));
    }
}
