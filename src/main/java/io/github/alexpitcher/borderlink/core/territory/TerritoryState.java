package io.github.alexpitcher.borderlink.core.territory;

/** Everything the territory increment persists for a world: the map, the equipment identities and the audit trail. */
public record TerritoryState(TerritoryRegistry map, EquipmentRegistry equipment, AuditLog audit) {
    public TerritoryState() {
        this(new TerritoryRegistry(), new EquipmentRegistry(), new AuditLog());
    }

    /** Strictly increases whenever the map or any equipment record changes; compare it to know whether to re-resolve. */
    public long stamp() {
        return map.revision() + equipment.version();
    }
}
