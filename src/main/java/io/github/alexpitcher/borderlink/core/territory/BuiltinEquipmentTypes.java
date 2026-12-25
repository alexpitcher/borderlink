package io.github.alexpitcher.borderlink.core.territory;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.Optional;
import java.util.function.Predicate;

/** The equipment types BorderLink ships. They use exactly the public {@link EquipmentType} contract an addon would. */
public final class BuiltinEquipmentTypes {

    public static final String GATE = "borderlink:gate";
    public static final String KIOSK = "borderlink:kiosk";
    public static final String SECURITY_LIGHT = "borderlink:security_light";
    public static final String SECURITY_SOUNDER = "borderlink:security_sounder";
    public static final String SECURITY_BEACON = "borderlink:security_beacon";

    private BuiltinEquipmentTypes() {}

    /** The country a gate stands in: the one at the gate block, else at either end of its lane. */
    public static Optional<String> locationOf(TerritoryRegistry map, Equipment gate) {
        Optional<String> here = map.countryAt(gate.dimension(), gate.x(), gate.z());
        if (here.isPresent()) return here;
        Optional<String> in = map.countryAt(gate.dimension(), gate.entryX(), gate.entryZ());
        return in.isPresent() ? in : map.countryAt(gate.dimension(), gate.exitX(), gate.exitZ());
    }

    /**
     * A gate inherits its jurisdiction from where it stands: the country at the gate is its <em>location</em> and, unless an
     * admin says a foreign authority runs it, its authority too. The admin only chooses the direction of travel and the
     * foreign country at the other end. There is no border line through the building: a gate that stands wholly inside
     * one country is the normal case.
     *
     * <p>The one inference the map can make alone is a lane whose two ends the admin has drawn into two different
     * countries; then the crossing is exactly that, with the destination's entry control.
     */
    public static final EquipmentType GATE_TYPE = new EquipmentType() {
        @Override public String id() { return GATE; }

        @Override
        public Assignment assign(TerritoryRegistry map, Equipment gate, Predicate<String> countryExists) {
            Optional<String> in = map.countryAt(gate.dimension(), gate.entryX(), gate.entryZ());
            Optional<String> out = map.countryAt(gate.dimension(), gate.exitX(), gate.exitZ());
            Optional<String> here = map.countryAt(gate.dimension(), gate.x(), gate.z());
            GateSetting s = gate.setting();

            if (s.isSet()) {
                String location = locationOf(map, gate).orElse("");
                if (location.isEmpty()) return new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, "");
                String authority = s.authority().isEmpty() ? location : s.authority();
                // A departure to any country (#258) has no destination country, so it is valid only when this country runs it.
                boolean any = s.anyCountry();
                boolean valid = any ? authority.equals(location)
                        : countryExists.test(s.foreign()) && !s.foreign().equals(location) && countryExists.test(authority);
                String origin = s.direction() == Direction.ARRIVAL ? s.foreign() : location;
                String destination = any ? GateSetting.ANY_COUNTRY : s.direction() == Direction.ARRIVAL ? location : s.foreign();
                if (!valid || !(authority.equals(origin) || authority.equals(destination))) {
                    return new Assignment.Unassigned(Assignment.Reason.INVALID_SETTING, location);
                }
                Clearance clearance = authority.equals(destination) ? Clearance.ENTRY : Clearance.DEPARTURE;
                return new Assignment.Crossing(location, authority, clearance, origin, destination, s.lane(), Assignment.Basis.ADMIN_SETTING);
            }
            if (in.isPresent() && out.isPresent() && !in.get().equals(out.get())) {
                return new Assignment.Crossing(in.get(), out.get(), Clearance.ENTRY, in.get(), out.get(), s.lane(), Assignment.Basis.STRADDLES_BOUNDARY);
            }
            Optional<String> location = locationOf(map, gate);
            if (location.isPresent()) return new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, location.get());
            return new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, "");
        }
    };

    /** A kiosk issues for the country it stands in. */
    public static final EquipmentType KIOSK_TYPE = new EquipmentType() {
        @Override public String id() { return KIOSK; }

        @Override
        public Assignment assign(TerritoryRegistry map, Equipment kiosk, Predicate<String> countryExists) {
            return map.countryAt(kiosk.dimension(), kiosk.x(), kiosk.z())
                    .<Assignment>map(Assignment.Home::new)
                    .orElseGet(() -> new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ""));
        }
    };

    /** A security light or sounder (#65) stands in a country like a kiosk; what it listens to is its own explicit binding, not its location. */
    public static final EquipmentType SECURITY_LIGHT_TYPE = securityDevice(SECURITY_LIGHT);
    public static final EquipmentType SECURITY_SOUNDER_TYPE = securityDevice(SECURITY_SOUNDER);
    public static final EquipmentType SECURITY_BEACON_TYPE = securityDevice(SECURITY_BEACON);

    private static EquipmentType securityDevice(String id) {
        return new EquipmentType() {
            @Override public String id() { return id; }

            @Override
            public Assignment assign(TerritoryRegistry map, Equipment device, Predicate<String> countryExists) {
                return map.countryAt(device.dimension(), device.x(), device.z())
                        .<Assignment>map(Assignment.Home::new)
                        .orElseGet(() -> new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ""));
            }
        };
    }
}
