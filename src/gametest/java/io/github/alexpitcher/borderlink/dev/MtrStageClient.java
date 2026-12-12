package io.github.alexpitcher.borderlink.dev;

import org.mtr.mod.client.MinecraftClientData;

/** DEV ONLY. What the client has received from MTR so far. */
final class MtrStageClient {
    private MtrStageClient() {}
    static int stationsSeen() { return MinecraftClientData.getInstance().stations.size(); }
    static int railsSeen() { return MinecraftClientData.getInstance().rails.size(); }
    static int routesSeen() { return MinecraftClientData.getInstance().simplifiedRoutes.size(); }
    static String summary() { return MtrStage.clientSummary(); }
}
