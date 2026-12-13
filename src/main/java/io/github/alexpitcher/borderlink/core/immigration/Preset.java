package io.github.alexpitcher.borderlink.core.immigration;

/**
 * Starting points for a country's immigration policy. Choosing one fills in a complete, working policy; editing it afterwards is
 * optional and the policy then reads "customised". Passport Control is the default for every new country.
 */
public enum Preset {
    /** Entry permitted for everyone; documents are not required (a presented valid document is only logged). */
    OPEN_BORDERS,
    /** A valid in-game passport is the only requirement. No visa or ETA. */
    PASSPORT_CONTROL,
    /** Free movement for a configurable group of countries; everyone else needs a valid passport (external rules configurable). */
    REGIONAL_UNION,
    /** Visa required by default; nationality and group rules can relax or tighten it; applicants are issued visas automatically. */
    CONTROLLED_IMMIGRATION,
    /** A policy that was edited away from any preset, or one that predates presets (legacy entry rules). */
    CUSTOM;

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
