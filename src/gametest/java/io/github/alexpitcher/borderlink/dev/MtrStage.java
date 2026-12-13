package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;

/**
 * DEV ONLY. Builds a small railway in the world through MTR's own server operation ({@code update_data}, the same one its
 * dashboard and rail connector use) so the BorderLink map is verified against what MTR really syncs to a client, not
 * against hand-made objects. Three stations on one line, platforms 40 blocks long, joined by straight track, one route
 * calling at all three.
 */
final class MtrStage {

    static final int Z = 10, Y = -60;
    /** Station name (MTR style: languages joined by |), x range, platform x range. */
    record Stop(String name, int minX, int maxX, int platMin, int platMax, int colour) {}

    static final List<Stop> STOPS = List.of(
            new Stop("Londres Central|London Central", -130, -70, -120, -80, 0x2255CC),
            new Stop("Paris Nord|Paris North", 70, 130, 80, 120, 0xE5484D),
            new Stop("Berlin Hbf|Berlin Central", 270, 330, 280, 320, 0xF5A524));

    private MtrStage() {}

    private static void send(MinecraftServer server, ServerLevel level, UpdateDataRequest request) { send(server, level, request, true); }

    /** {@code push} false: MTR keeps the data on the server only, as for a railway nobody has been near (it is not sent to clients). */
    private static void send(MinecraftServer server, ServerLevel level, UpdateDataRequest request, boolean push) {
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(server), new org.mtr.mapping.holder.World(level), request,
                (UpdateDataResponse response) -> { if (push) PacketUpdateData.sendDirectlyToClientDepotUpdate(new ServerWorld(level), response); }, UpdateDataResponse.class);
    }

    private static Rail track(int x1, int x2, boolean platform) {
        Position a = new Position(x1, Y, Z), b = new Position(x2, Y, Z);
        ObjectArrayList<String> styles = new ObjectArrayList<>();
        return platform
                ? Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN)
                : Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, 80, 80, false, false, true, true, false, TransportMode.TRAIN);
    }

    /** Stations, platforms and the track between them. Call on the server thread. */
    static void buildNetwork(MinecraftServer server) { buildNetwork(server, 0); }

    /** The same network shifted {@code dx} blocks east (a railway far from the player). */
    static void buildNetwork(MinecraftServer server, int dx) {
        ServerLevel level = server.overworld();
        ClientData scratch = new ClientData();
        UpdateDataRequest request = new UpdateDataRequest(scratch);
        for (Stop s : STOPS) {
            Station st = new Station(scratch);
            st.setName(s.name());
            st.setColor(s.colour());
            st.setCorners(new Position(s.minX() + dx, Y - 2, Z - 25), new Position(s.maxX() + dx, Y + 6, Z + 25));
            request.addStation(st);
            request.addRail(track(s.platMin() + dx, s.platMax() + dx, true));
        }
        for (int i = 0; i + 1 < STOPS.size(); i++) {
            int from = STOPS.get(i).platMax() + dx, to = STOPS.get(i + 1).platMin() + dx, mid = (from + to) / 2;
            request.addRail(track(from, mid, false));
            request.addRail(track(mid, to, false));
        }
        send(server, level, request, dx == 0);
        Init.LOGGER.info("[Showcase] MTR network sent through update_data");
    }

    /** One route calling at every platform, created once MTR has made the platforms. Returns false while they are missing. */
    static boolean buildRoute(MinecraftServer server) {
        MinecraftClientData data = MinecraftClientData.getInstance();
        List<Platform> platforms = new ArrayList<>(data.platforms);
        if (platforms.size() < STOPS.size()) return false;
        platforms.sort((a, b) -> Long.compare(a.getMidPosition().getX(), b.getMidPosition().getX()));
        ClientData scratch = new ClientData();
        Route route = new Route(TransportMode.TRAIN, scratch);
        route.setName("Channel Line|Ligne Manche");
        route.setColor(0x30A46C);
        for (Platform p : platforms) route.getRoutePlatforms().add(new RoutePlatformData(p.getId()));
        send(server, server.overworld(), new UpdateDataRequest(scratch).addRoute(route));
        Init.LOGGER.info("[Showcase] MTR route sent through update_data ({} platforms)", platforms.size());
        return true;
    }

    /** A route calling at the given platforms (ids learned from the server, for a railway the client does not have). */
    static void buildRouteAt(MinecraftServer server, String name, int colour, List<Platform> platforms) {
        ClientData scratch = new ClientData();
        Route route = new Route(TransportMode.TRAIN, scratch);
        route.setName(name);
        route.setColor(colour);
        for (Platform p : platforms) route.getRoutePlatforms().add(new RoutePlatformData(p.getId()));
        send(server, server.overworld(), new UpdateDataRequest(scratch).addRoute(route), false);
    }

    /** What the client has received from MTR, for the log. */
    static String clientSummary() {
        MinecraftClientData d = MinecraftClientData.getInstance();
        return d.stations.size() + " stations, " + d.platforms.size() + " platforms, " + d.rails.size() + " rails, " + d.routes.size() + " routes, " + d.simplifiedRoutes.size() + " simplified";
    }
}
