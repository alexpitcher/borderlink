package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import net.minecraft.network.chat.Component;

/**
 * The short messages an administrator sees when equipment they place is registered, or when something needs them.
 * Ordinary assigned equipment gets a one-line confirmation; only genuinely unresolved cases explain what to do.
 */
public final class EquipmentHints {

    private EquipmentHints() {}

    public static Component forGate(Assignment a, Definitions defs) {
        if (a instanceof Assignment.Border b) {
            return Component.translatable("borderlink.hint.gate_registered", name(defs, b.from()), name(defs, b.to()));
        }
        if (a instanceof Assignment.Home h) {
            return Component.translatable("borderlink.hint.kiosk_registered", name(defs, h.country()));
        }
        Assignment.Unassigned u = (Assignment.Unassigned) a;
        return switch (u.reason()) {
            case NOT_A_BORDER -> Component.translatable("borderlink.hint.not_border", name(defs, u.knownCountry()));
            case NEEDS_DIRECTION -> Component.translatable("borderlink.hint.needs_direction", name(defs, u.knownCountry()));
            case OUTSIDE_ANY_COUNTRY, UNKNOWN_TYPE -> Component.translatable("borderlink.hint.outside");
        };
    }

    public static Component forKiosk(Assignment a, Definitions defs) {
        return forGate(a, defs);   // same wording rules: Home -> registered for X, Unassigned -> where to go
    }

    private static String name(Definitions defs, String countryId) {
        return defs.country(countryId).map(Country::displayName).orElse(countryId);
    }
}
