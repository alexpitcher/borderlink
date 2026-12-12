package io.github.alexpitcher.borderlink.api.event;

import io.github.alexpitcher.borderlink.core.territory.EquipmentType;
import io.github.alexpitcher.borderlink.core.territory.EquipmentTypes;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted once when a server starts so addon mods can register their own kinds of border equipment. Registered types
 * take part in territory assignment, the dashboard's equipment list and persistence exactly like BorderLink's own gate
 * and kiosk. Register your block entity with {@code TerritoryApi} to get an identity and an assignment.
 */
public class RegisterEquipmentTypesEvent extends Event {

    private final EquipmentTypes types;

    public RegisterEquipmentTypesEvent(EquipmentTypes types) { this.types = types; }

    /** @throws IllegalArgumentException if the id is malformed or already taken */
    public void register(EquipmentType type) { types.register(type); }
}
