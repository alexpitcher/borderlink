package io.github.alexpitcher.borderlink.core;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;

import java.util.Map;
import java.util.Set;

/** Shared test world: Aurelia (open to Borealis nationals) and Borealis (closed to everyone but its own). */
public final class Fixtures {
    public static final String AUR = "test:aurelia";
    public static final String BOR = "test:borealis";
    public static final String CP_BOR_TO_AUR = "test:bor_to_aur";
    public static final String CP_AUR_TO_BOR = "test:aur_to_bor";

    public static final Country AURELIA = new Country(AUR, "Republic of Aurelia", "Aurelian", "AUR", 30, true,
            new EntryPolicy(EntryPolicy.Mode.AGREEMENTS, Set.of(BOR), true, 0));
    public static final Country BOREALIS = new Country(BOR, "Borealis", "Borealan", "BOR", 10, true,
            new EntryPolicy(EntryPolicy.Mode.NATIONALS_ONLY, Set.of(), true, 0));

    public static Definitions defs() {
        return new Definitions(
                Map.of(AUR, AURELIA, BOR, BOREALIS),
                Map.of(CP_BOR_TO_AUR, new Checkpoint(CP_BOR_TO_AUR, "Aurelia Arrivals", BOR, AUR),
                        CP_AUR_TO_BOR, new Checkpoint(CP_AUR_TO_BOR, "Borealis Arrivals", AUR, BOR)));
    }

    private Fixtures() {}
}
