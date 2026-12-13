package io.github.alexpitcher.borderlink.compat;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Something on the <em>server</em> that can describe the railway inside one map cell, wherever the cell is (loaded chunks or
 * not). Names no railway-mod type, so the standalone mod never needs one on its class path.
 */
public interface TileSource {

    /**
     * Asks for the cell's railway. Exactly one of the two callbacks is called, on the server thread (possibly after a
     * delay); neither is called if the railway mod never answers (the caller times out).
     */
    void request(MinecraftServer server, ServerLevel level, int cellX, int cellZ, Consumer<TransitMap> done, Runnable failed);
}
