package io.github.alexpitcher.borderlink.core.territory;

import java.util.function.Predicate;

/**
 * One kind of border equipment (gate, kiosk, a future terminal, an addon's machine). A type contributes the single piece
 * of logic the territory system needs from it: how to read an {@link Assignment} off the map. Everything else (block
 * entities, binding, screens) lives in the adapter layer, so new types need no change to core code or to persistence.
 *
 * <p>Type ids are namespaced strings ({@code borderlink:gate}, {@code mymod:smart_gate}); they are stored in world data, so
 * they must never change once released.
 */
public interface EquipmentType {

    String id();

    /** Pure function of the map and the equipment's recorded position. Must not scan the world. */
    Assignment assign(TerritoryRegistry map, Equipment equipment, Predicate<String> countryExists);
}
