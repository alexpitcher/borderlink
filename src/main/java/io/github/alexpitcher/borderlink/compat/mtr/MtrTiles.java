package io.github.alexpitcher.borderlink.compat.mtr;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.compat.TileSource;
import io.github.alexpitcher.borderlink.core.dashboard.TileGrid;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Position;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;

/**
 * Distant railway tiles from Minecraft Transit Railway, on the server. It asks MTR's own server operation {@code get_data}
 * (the one MTR's own client uses for the area around a player) for a bounded square, copies the answer into a private
 * {@code ClientData} that exists only for this call, and converts that with {@link MtrNetwork}. No chunk is loaded, and nothing
 * MTR keeps (its server data, or any client's data) is changed; the private copy is dropped afterwards.
 */
public final class MtrTiles implements TileSource {

    @Override
    public void request(MinecraftServer server, ServerLevel level, int cellX, int cellZ, Consumer<TransitMap> done, Runnable failed) {
        String dimension = level.dimension().location().toString();
        try {
            DataRequest request = new DataRequest(UUID.randomUUID(), new Position(TileGrid.centre(cellX), 0, TileGrid.centre(cellZ)), TileGrid.RADIUS);
            org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(server), new org.mtr.mapping.holder.World(level), request,
                    (DataResponse response) -> {
                        try {
                            ClientData copy = new ClientData();
                            new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(response)), copy).write();
                            copy.sync();
                            done.accept(MtrNetwork.build(copy, dimension, 0));
                        } catch (RuntimeException e) {
                            Init.LOGGER.warn("Could not read MTR's answer for distant map tile {},{}", cellX, cellZ, e);
                            failed.run();
                        }
                    }, DataResponse.class);
        } catch (RuntimeException e) {
            Init.LOGGER.warn("Could not ask MTR for distant map tile {},{}", cellX, cellZ, e);
            failed.run();
        }
    }
}
