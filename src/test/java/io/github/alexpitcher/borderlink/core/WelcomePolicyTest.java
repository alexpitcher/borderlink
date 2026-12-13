package io.github.alexpitcher.borderlink.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.WelcomePolicy;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import org.junit.jupiter.api.Test;

class WelcomePolicyTest {

    @Test
    void onlyAFreshClearedEntryWelcomes() {
        assertTrue(WelcomePolicy.shouldWelcome(Clearance.ENTRY, Outcome.CLEARED, true, true));
    }

    @Test
    void departuresNeverWelcome() {
        assertFalse(WelcomePolicy.shouldWelcome(Clearance.DEPARTURE, Outcome.CLEARED, true, true));
    }

    @Test
    void nothingButClearedWelcomes() {
        for (Outcome o : Outcome.values()) {
            if (o == Outcome.CLEARED) continue;
            assertFalse(WelcomePolicy.shouldWelcome(Clearance.ENTRY, o, true, true), o.name());
        }
    }

    @Test
    void replaysAndDisabledNeverWelcome() {
        assertFalse(WelcomePolicy.shouldWelcome(Clearance.ENTRY, Outcome.CLEARED, false, true), "duplicate commit / replay");
        assertFalse(WelcomePolicy.shouldWelcome(Clearance.ENTRY, Outcome.CLEARED, true, false), "disabled in the config");
    }
}
