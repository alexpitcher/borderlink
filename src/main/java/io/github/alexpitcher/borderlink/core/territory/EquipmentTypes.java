package io.github.alexpitcher.borderlink.core.territory;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** The set of known equipment types. One instance per server; addons add to it through the registration event. */
public final class EquipmentTypes {

    private final Map<String, EquipmentType> types = new LinkedHashMap<>();

    /** A registry holding BorderLink's own types. */
    public static EquipmentTypes withBuiltins() {
        EquipmentTypes t = new EquipmentTypes();
        t.register(BuiltinEquipmentTypes.GATE_TYPE);
        t.register(BuiltinEquipmentTypes.KIOSK_TYPE);
        t.register(BuiltinEquipmentTypes.SECURITY_LIGHT_TYPE);
        t.register(BuiltinEquipmentTypes.SECURITY_SOUNDER_TYPE);
        t.register(BuiltinEquipmentTypes.SECURITY_BEACON_TYPE);
        return t;
    }

    /** @throws IllegalArgumentException for a malformed or already-registered id (two addons must not silently shadow each other) */
    public void register(EquipmentType type) {
        String id = type.id();
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("equipment type id must look like 'namespace:name', got '" + id + "'");
        if (types.putIfAbsent(id, type) != null) throw new IllegalArgumentException("equipment type '" + id + "' is already registered");
    }

    public Optional<EquipmentType> get(String id) { return Optional.ofNullable(types.get(id)); }

    public Collection<EquipmentType> all() { return java.util.List.copyOf(types.values()); }

    /** Assignment for any equipment, including equipment whose type is not installed (reported, never dropped). */
    public Assignment assign(TerritoryRegistry map, Equipment e, Predicate<String> countryExists) {
        EquipmentType t = types.get(e.type());
        if (t == null) return new Assignment.Unassigned(Assignment.Reason.UNKNOWN_TYPE, "");
        return t.assign(map, e, countryExists);
    }
}
