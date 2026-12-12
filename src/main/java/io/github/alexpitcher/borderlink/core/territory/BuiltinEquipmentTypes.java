package io.github.alexpitcher.borderlink.core.territory;

import java.util.Optional;
import java.util.function.Predicate;

/** The equipment types BorderLink ships. They use exactly the public {@link EquipmentType} contract an addon would. */
public final class BuiltinEquipmentTypes {

    public static final String GATE = "borderlink:gate";
    public static final String KIOSK = "borderlink:kiosk";

    private BuiltinEquipmentTypes() {}

    /**
     * A gate belongs to a border when the two ends of its lane are in different countries. The direction of travel is
     * entry side to exit side. An admin override (set only to resolve a one-sided placement) takes precedence.
     */
    public static final EquipmentType GATE_TYPE = new EquipmentType() {
        @Override public String id() { return GATE; }

        @Override
        public Assignment assign(TerritoryRegistry map, Equipment gate, Predicate<String> countryExists) {
            if (gate.hasOverride() && !gate.fromOverride().equals(gate.toOverride())
                    && countryExists.test(gate.fromOverride()) && countryExists.test(gate.toOverride())) {
                return new Assignment.Border(gate.fromOverride(), gate.toOverride(), true);
            }
            Optional<String> in = map.countryAt(gate.dimension(), gate.entryX(), gate.entryZ());
            Optional<String> out = map.countryAt(gate.dimension(), gate.exitX(), gate.exitZ());
            if (in.isPresent() && out.isPresent()) {
                return in.get().equals(out.get())
                        ? new Assignment.Unassigned(Assignment.Reason.NOT_A_BORDER, in.get(), true)
                        : new Assignment.Border(in.get(), out.get(), false);
            }
            if (in.isPresent()) return new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, in.get(), true);
            if (out.isPresent()) return new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, out.get(), false);
            return new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, "", true);
        }
    };

    /** A kiosk issues for the country it stands in. */
    public static final EquipmentType KIOSK_TYPE = new EquipmentType() {
        @Override public String id() { return KIOSK; }

        @Override
        public Assignment assign(TerritoryRegistry map, Equipment kiosk, Predicate<String> countryExists) {
            return map.countryAt(kiosk.dimension(), kiosk.x(), kiosk.z())
                    .<Assignment>map(Assignment.Home::new)
                    .orElseGet(() -> new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, "", true));
        }
    };
}
