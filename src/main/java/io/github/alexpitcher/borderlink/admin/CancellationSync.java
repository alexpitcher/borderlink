package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.CancelSyncMessage;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Keeps every client's copy of the cancelled passenger-information entries equal to the server's book. The whole set is sent (it is small:
 * at most {@value #MAX} entries) whenever it differs from what was last sent, and to each player who joins; nothing is sent while it is unchanged.
 * A client that loses its connection simply keeps its last copy, which each entry ends by itself at {@code until}, so a lost message can neither
 * cancel nor reinstate anything wrongly for longer than the hold.
 */
public final class CancellationSync {

    public static final int MAX = io.github.alexpitcher.borderlink.core.timetable.CancellationBook.MAX_RECORDS;

    private static int lastHash = Integer.MIN_VALUE;

    private CancellationSync() {}

    /** The set as sent: orphaned records (judged gone from the timetable) are not shown. Pure. */
    public static CompoundTag body(java.util.List<Cancellation> records, long holdMs) {
        ListTag list = new ListTag();
        for (Cancellation c : records) {
            if (c.orphaned() || list.size() >= MAX) continue;
            CompoundTag t = new CompoundTag();
            t.putLong("pl", c.key().platformId());
            t.putLong("rt", c.key().routeId());
            t.putLong("s", c.key().scheduledMs());
            t.putLong("tol", c.matchToleranceMs());
            t.putLong("until", c.key().scheduledMs() + holdMs);
            t.putString("d", c.destination());
            t.putString("n", c.info().routeName());
            t.putString("u", c.info().routeNumber());
            t.putInt("c", c.info().colour());
            t.putString("p", c.info().platformName());
            t.putBoolean("t", c.info().terminating());
            list.add(t);
        }
        CompoundTag root = new CompoundTag();
        root.put("c", list);
        root.put("cfg", displayConfig());
        return root;
    }

    /** The display settings every board follows (server configuration, so all clients agree): delay threshold, seconds countdown, staleness. */
    static CompoundTag displayConfig() {
        CompoundTag t = new CompoundTag();
        t.putInt("delay_s", BorderLinkConfig.delayThresholdSeconds());
        t.putBoolean("secs", BorderLinkConfig.secondsCountdown());
        t.putInt("stale_s", BorderLinkConfig.staleAfterSeconds());
        return t;
    }

    private static CompoundTag current(MinecraftServer server) {
        var book = BorderLinkData.get(server).cancellations();
        return body(book.all(), BorderLinkConfig.cancelledHoldMs());
    }

    /** Called every second from the server tick. */
    public static void tick(MinecraftServer server) {
        CompoundTag b = current(server);
        int h = b.hashCode();
        if (h == lastHash) return;
        lastHash = h;
        CancelSyncMessage m = new CancelSyncMessage(b);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) BorderLinkNet.send(p, m);
    }

    public static void sendTo(ServerPlayer p) { BorderLinkNet.send(p, new CancelSyncMessage(current(p.getServer()))); }

    /** A new server start must resend to whoever is there. */
    public static void reset() { lastHash = Integer.MIN_VALUE; }
}
