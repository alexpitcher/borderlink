package io.github.alexpitcher.borderlink.runtime;

import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.policy.PolicyEngine;

/** Process-wide, server-side holder for the currently loaded datapack definitions. Swapped atomically on reload. */
public final class BorderLinkRuntime {
    private static volatile Definitions definitions = Definitions.EMPTY;
    private static final PolicyEngine POLICY = new PolicyEngine();

    private BorderLinkRuntime() {}

    public static Definitions definitions() { return definitions; }

    public static void setDefinitions(Definitions d) { definitions = d; }

    public static PolicyEngine policy() { return POLICY; }
}
