package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.EquipmentTypes;

/**
 * The server-wide registries that are rebuilt from data and addon registrations rather than saved in the world: the
 * country presets on offer and the known equipment types. Forge builds the server's data before a {@code MinecraftServer}
 * object exists, so these cannot hang off the server; instead the holder has an explicit lifecycle ({@link #startServer},
 * {@link #stopServer}) and safe defaults, and one JVM runs one server at a time.
 */
public final class BorderLinkServices {

    private static volatile PresetCatalog presets = PresetCatalog.EMPTY;
    private static volatile EquipmentTypes equipmentTypes = EquipmentTypes.withBuiltins();

    private BorderLinkServices() {}

    public static PresetCatalog presets() { return presets; }

    public static EquipmentTypes equipmentTypes() { return equipmentTypes; }

    /** Called by the data reload listener with the freshly merged catalog. */
    public static void setPresets(PresetCatalog catalog) { presets = catalog; }

    /** Called when a server is about to start, with its freshly built equipment-type registry. */
    public static void startServer(EquipmentTypes types) { equipmentTypes = types; }

    /** Forget everything so a following server (single-player world switch) starts clean. */
    public static void stopServer() {
        presets = PresetCatalog.EMPTY;
        equipmentTypes = EquipmentTypes.withBuiltins();
    }
}
