package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.territory.GateSetting;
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
        if (a instanceof Assignment.Crossing c) {
            return Component.translatable("borderlink.hint.gate_registered." + c.clearance().name().toLowerCase(java.util.Locale.ROOT),
                    name(defs, c.origin()), name(defs, c.destination()), name(defs, c.authority()));
        }
        if (a instanceof Assignment.Home h) {
            return Component.translatable("borderlink.hint.kiosk_registered", name(defs, h.country()));
        }
        Assignment.Unassigned u = (Assignment.Unassigned) a;
        return switch (u.reason()) {
            case NEEDS_DIRECTION -> Component.translatable("borderlink.hint.needs_direction", name(defs, u.location()));
            case INVALID_SETTING -> Component.translatable("borderlink.hint.invalid_setting", name(defs, u.location()));
            case OUTSIDE_ANY_COUNTRY, UNKNOWN_TYPE -> Component.translatable("borderlink.hint.outside");
        };
    }

    public static Component forKiosk(Assignment a, Definitions defs) {
        return forGate(a, defs);   // same wording rules: Home -> registered for X, Unassigned -> where to go
    }

    private static Object name(Definitions defs, String countryId) {
        return GateSetting.ANY_COUNTRY.equals(countryId) ? Component.translatable("borderlink.dash.gate.any_country") : defs.country(countryId).map(Country::displayName).orElse(countryId);
    }
}
