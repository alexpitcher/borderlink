package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

/**
 * When a national arrival welcome may be shown: only for a <em>newly committed</em> ENTRY clearance that actually cleared.
 * Departures, refusals, interrupted attempts, replayed/duplicate commits (a restart, a resend) and a disabled setting never
 * welcome anyone. Pure, so the rule is unit-tested without Minecraft.
 */
public final class WelcomePolicy {

    private WelcomePolicy() {}

    public static boolean shouldWelcome(Clearance clearance, Outcome outcome, boolean freshlyCommitted, boolean welcomeEnabled) {
        return welcomeEnabled && freshlyCommitted && clearance == Clearance.ENTRY && outcome == Outcome.CLEARED;
    }
}
