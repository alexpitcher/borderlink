package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

/** World-facing helpers that keep the equipment registry in step with the blocks standing in the world. */
public final class EquipmentSync {

    private EquipmentSync() {}

    public static String dimensionOf(ServerLevel level) {
        return level.dimension().location().toString();
    }

    /** Idempotent. A copied block (same remembered id as another position) is given a fresh identity. */
    public static Equipment register(ServerLevel level, UUID remembered, String type, BlockPos pos) {
        BorderLinkData data = BorderLinkData.get(level.getServer());
        return data.territory().equipment().register(remembered, type, dimensionOf(level), pos.getX(), pos.getY(), pos.getZ(), UUID::randomUUID);
    }

    /** The block was removed: forget its identity and the checkpoint generated for it. */
    public static void unregisterAt(ServerLevel level, BlockPos pos) {
        BorderLinkData data = BorderLinkData.get(level.getServer());
        data.territory().equipment().at(dimensionOf(level), pos.getX(), pos.getY(), pos.getZ()).ifPresent(e -> {
            data.territory().equipment().unregister(e.id());
            data.territory().facilities().leave(e.id());
            data.bms().forget(e.id());
            var defs = AutoCheckpoints.remove(data.definitions(), e.id());
            if (defs != data.definitions()) data.setDefinitions(defs);
        });
    }

    /** Drop one machine from the registry and the checkpoint generated for it. */
    public static void forget(BorderLinkData data, java.util.UUID id) {
        data.territory().equipment().unregister(id);
        data.territory().facilities().leave(id);
        data.bms().forget(id);
        var defs = AutoCheckpoints.remove(data.definitions(), id);
        if (defs != data.definitions()) data.setDefinitions(defs);
    }
}
