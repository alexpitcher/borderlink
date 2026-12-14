package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.UUID;

/**
 * Copies of equipment (a structure paste, /clone, a schematic). The registry already gives a copy its own identity; this decides what else
 * of the original a copy may keep. A binding to a country that someone set by hand on the original is the original's privilege: it stays
 * on a copy only where the copy stands in the same country as the original, so copying a gate or kiosk cannot make it work for a country
 * somewhere that country has no say.
 */
public final class EquipmentCopy {

    private EquipmentCopy() {}

    /** The equipment this block remembers being, when that equipment is registered at a different spot: the block is a copy of it. */
    public static Optional<Equipment> originalOf(ServerLevel level, UUID remembered, BlockPos pos) {
        if (remembered == null) return Optional.empty();
        String dim = EquipmentSync.dimensionOf(level);
        return BorderLinkData.get(level.getServer()).territory().equipment().get(remembered)
                .filter(e -> !e.sameSpot(dim, pos.getX(), pos.getY(), pos.getZ()));
    }

    /** True when a hand binding on {@code original} may stay on {@code copy}: both stand in the same country (or both outside every country). */
    public static boolean keepsHandBinding(BorderLinkData data, Equipment original, Equipment copy) {
        return homeOf(data, original).equals(homeOf(data, copy));
    }

    private static String homeOf(BorderLinkData data, Equipment e) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        String home = a instanceof Assignment.Crossing c ? c.location()
                : a instanceof Assignment.Home h ? h.country()
                : a instanceof Assignment.Unassigned u ? u.location() : "";
        return home == null ? "" : home;
    }
}
