package io.github.alexpitcher.borderlink.core.territory;

/** Everything the territory increment persists for a world: the map, the equipment identities, who administers what, and the audit trail. */
public record TerritoryState(TerritoryRegistry map, EquipmentRegistry equipment, AuditLog audit, CountryAdmins admins, FacilityRegistry facilities) {
    public TerritoryState() {
        this(new TerritoryRegistry(), new EquipmentRegistry(), new AuditLog(), new CountryAdmins(), new FacilityRegistry());
    }

    public TerritoryState(TerritoryRegistry map, EquipmentRegistry equipment, AuditLog audit, CountryAdmins admins) {
        this(map, equipment, audit, admins, new FacilityRegistry());
    }

    public TerritoryState(TerritoryRegistry map, EquipmentRegistry equipment, AuditLog audit) {
        this(map, equipment, audit, new CountryAdmins());
    }

    /** Strictly increases whenever the map or any equipment record changes; compare it to know whether to re-resolve. */
    public long stamp() {
        return map.revision() + equipment.version();
    }
}
