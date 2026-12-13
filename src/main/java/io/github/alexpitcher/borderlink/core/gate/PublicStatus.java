package io.github.alexpitcher.borderlink.core.gate;

import java.util.List;

/**
 * What a reader tells every nearby client. A refusal's reason and arguments (which can carry an administrator's free-text
 * restriction note, a country name or document details) are for the passenger and authorised records only: the broadcast says just
 * that the passenger was not cleared. The real reason still reaches the passenger through {@link Effect.Notify} and the ledger.
 */
public final class PublicStatus {

    private PublicStatus() {}

    /** Public replacement for every {@code borderlink.denial.*} key. */
    public static final String GENERIC_DENIAL = "borderlink.denial.generic";

    public static boolean isDenial(String key) { return key != null && key.startsWith("borderlink.denial."); }

    public static String key(String statusKey) { return isDenial(statusKey) ? GENERIC_DENIAL : statusKey; }

    public static List<String> args(String statusKey, List<String> statusArgs) { return isDenial(statusKey) ? List.of() : statusArgs; }
}
