package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.compat.TimetableSource;
import io.github.alexpitcher.borderlink.compat.TimetableSources;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import io.github.alexpitcher.borderlink.core.timetable.ServiceRow;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Reads the railway timetable for the dashboard and keeps the cancellation book honest. Read-only towards MTR.
 *
 * <p>Time: the source reports times on its own clock; the difference to the wall clock is remembered from the latest answer ({@link #sourceNow}) so that expiry,
 * which has no answer in hand, still compares like with like. Until a first answer has arrived after a restart, nothing is expired.
 */
public final class TimetableService {

    /** Per platform, how many services the dashboard asks for (MTR's own displays ask for 10). */
    public static final int PER_PLATFORM = 40;
    public static final int RADIUS = 3000;
    public static final int MAX_PLATFORMS = 400;
    /** Reconcile pass interval, ticks. */
    public static final int RECONCILE_TICKS = 200;

    private static volatile long offsetMs;
    private static volatile boolean haveOffset;

    private TimetableService() {}

    public static boolean available() { return TimetableSources.get().isPresent(); }

    static void learn(long sourceNowMs) { offsetMs = sourceNowMs - System.currentTimeMillis(); haveOffset = true; }

    /** "Now" on the timetable source's clock, or -1 when no answer has been seen yet. */
    public static long sourceNow() { return haveOffset ? System.currentTimeMillis() + offsetMs : -1; }

    /** Turns a fetch into rows, naming the platform's station and country. */
    static List<ServiceRow> rowsOf(BorderLinkData data, String dimension, TimetableSource.Fetched f) {
        Map<Long, TimetableSource.Platform> byId = new HashMap<>();
        for (var p : f.platforms()) byId.put(p.id(), p);
        List<ServiceRow> out = new ArrayList<>();
        for (var r : f.rows()) {
            var p = byId.get(r.platformId());
            String country = p == null ? "" : data.territory().map().countryAt(dimension, p.x(), p.z()).orElse("");
            out.add(new ServiceRow(new ServiceKey(r.platformId(), r.routeId(), r.scheduled()), r.expected(), r.departure(), r.deviation(), r.realtime(), r.terminating(),
                    r.destination(), r.routeName(), r.routeNumber(), r.routeColour(), p == null ? "" : p.name(), p == null ? "" : p.station(), country));
        }
        out.sort(java.util.Comparator.comparingLong(ServiceRow::scheduledMs));
        return out;
    }

    /** The rows around a player's position; {@code done} is called on the server thread, or never if the source never answers. */
    public record Read(List<ServiceRow> rows, long nowMs, Set<Long> platformIds) {}

    /** Every platform this read covers (those the source named plus any a row names): the scope for cancelled entries MTR no longer lists. */
    static Set<Long> platformsOf(TimetableSource.Fetched f) {
        Set<Long> ids = new HashSet<>();
        for (var p : f.platforms()) ids.add(p.id());
        for (var r : f.rows()) ids.add(r.platformId());
        return ids;
    }

    public static void fetchAround(ServerLevel level, int x, int z, Consumer<Read> done) {
        var src = TimetableSources.get();
        if (src.isEmpty()) { done.accept(new Read(List.of(), System.currentTimeMillis(), Set.of())); return; }
        BorderLinkData data = BorderLinkData.get(level.getServer());
        String dimension = EquipmentSync.dimensionOf(level);
        src.get().fetchAround(level, x, z, RADIUS, PER_PLATFORM, f -> {
            learn(f.currentTime());
            done.accept(new Read(rowsOf(data, dimension, f), f.currentTime(), platformsOf(f)));
        });
    }

    // ------------------------------------------------------------------ keeping the book honest

    /** Called from the server tick. Cheap when there is nothing cancelled: it returns before touching the timetable source. */
    public static void tick(MinecraftServer server) {
        BorderLinkData data = BorderLinkData.get(server);
        CancellationBook book = data.cancellations();
        if (book.size() == 0) return;
        book.setHoldMs(BorderLinkConfig.cancelledHoldMs());
        long now = sourceNow();
        if (now >= 0 && book.expire(now)) BorderLinkData.flush(server);
        var src = TimetableSources.get();
        if (src.isEmpty()) return;
        int tick = server.getTickCount();
        // MTR records when each depot finishes regenerating. A change is the event: once the new timetable has settled, reconcile at once and
        // treat a missing service as gone. Without a stamp (or without MTR) only the guarded, repeated reconciliation below applies.
        if (tick % DEPOT_POLL_TICKS == 0 && server.overworld() != null)
            src.get().fetchDepotGeneration(server.overworld(), stamp -> {
                if (stamp < 0) return;
                if (lastGeneration >= 0 && stamp != lastGeneration) {
                    settleAt = server.getTickCount() + SETTLE_TICKS; regenerationsDetected++; confirmTries = 0; confirmRepeats = CONFIRM_REPEATS;
                    io.github.alexpitcher.borderlink.Init.LOGGER.info("[BorderLink] depot regeneration detected; cancellations are reconciled once the new timetable has settled");
                }
                lastGeneration = stamp;
            });
        boolean confirmed = settleAt >= 0 && tick >= settleAt;
        if (confirmed) {   // MTR's depot stamp changes before its arrival listing switches to the new timetable: judge again a few times, the checks are the same
            settleAt = -1;
            if (confirmRepeats > 0) { confirmRepeats--; settleAt = tick + RECONCILE_TICKS; }
        }
        if (!confirmed && tick % RECONCILE_TICKS != 0) return;
        Set<Long> platforms = new HashSet<>();
        for (var c : book.all()) platforms.add(c.key().platformId());
        final boolean sure = confirmed;
        for (ServerLevel level : server.getAllLevels())
            src.get().fetchPlatforms(level, platforms, PER_PLATFORM, f -> reconcile(server, f, sure));
    }

    public static final int DEPOT_POLL_TICKS = 100, SETTLE_TICKS = 200;
    /** Diagnostics for the dev showcase and the logs: regenerations seen and records removed because their service no longer exists. */
    public static volatile int regenerationsDetected, obsoleteRemoved;
    private static long lastGeneration = -1;
    private static int settleAt = -1;

    /**
     * Compares one answer with the book. A platform is only judged when the answer shows services of the very route a record names (see
     * {@link CancellationBook#reconcile}); an empty answer, another dimension's answer or a regeneration in progress changes nothing.
     */
    static void reconcile(MinecraftServer server, TimetableSource.Fetched f) { reconcile(server, f, false); }

    /** A confirmed pass that got an empty answer (MTR is still regenerating) is tried again shortly, this many times at most. */
    public static final int CONFIRM_RETRY_TICKS = 100, CONFIRM_MAX_TRIES = 12;
    private static int confirmTries;
    /** After a regeneration the confirmed pass is repeated this many times, {@link #RECONCILE_TICKS} apart. */
    public static final int CONFIRM_REPEATS = 8;
    private static int confirmRepeats;

    static void reconcile(MinecraftServer server, TimetableSource.Fetched f, boolean confirmed) {
        learn(f.currentTime());
        if (confirmed && f.rows().isEmpty() && confirmTries < CONFIRM_MAX_TRIES) { confirmTries++; settleAt = server.getTickCount() + CONFIRM_RETRY_TICKS; return; }
        if (confirmed && !f.rows().isEmpty()) confirmTries = CONFIRM_MAX_TRIES;   // judged on a real answer: no more retries for this regeneration   // not settled yet: an empty answer proves nothing, keep the confirmation pending
        var book = BorderLinkData.get(server).cancellations();
        int before = book.size();
        if (confirmed && io.github.alexpitcher.borderlink.Init.LOGGER.isDebugEnabled() || confirmed && Boolean.getBoolean("borderlink.debug.reconcile")) {
            for (var c : book.all()) {
                StringBuilder sb = new StringBuilder();
                for (var r : f.rows()) if (r.platformId() == c.key().platformId() && r.routeId() == c.key().routeId()) sb.append(r.expected() - r.deviation()).append(' ');
                io.github.alexpitcher.borderlink.Init.LOGGER.info("[BorderLink] reconcile: record scheduled {} (platform {}, route {}); MTR lists: {}", c.key().scheduledMs(), c.key().platformId(), c.key().routeId(), sb);
            }
        }
        if (reconcile(book, f, confirmed)) BorderLinkData.flush(server);
        if (confirmed && book.size() != before) obsoleteRemoved += before - book.size();
        if (confirmed && book.size() != before) io.github.alexpitcher.borderlink.Init.LOGGER.info("[BorderLink] reconciled after a depot regeneration: {} cancellation record(s) of services that no longer exist removed", before - book.size());
    }

    /** The pure part: what one answer proves about the book. @return whether the book changed */
    static boolean reconcile(CancellationBook book, TimetableSource.Fetched f) { return reconcile(book, f, false); }

    static boolean reconcile(CancellationBook book, TimetableSource.Fetched f, boolean confirmed) {
        Map<Long, List<ServiceKey>> byPlatform = new HashMap<>();
        Map<Long, Long> lastScheduled = new HashMap<>();
        for (var r : f.rows()) {
            byPlatform.computeIfAbsent(r.platformId(), k -> new ArrayList<>()).add(new ServiceKey(r.platformId(), r.routeId(), r.scheduled()));
            lastScheduled.merge(r.platformId(), r.scheduled(), Math::max);
        }
        boolean changed = false;
        for (var e : byPlatform.entrySet()) {
            List<ServiceKey> keys = e.getValue();
            // MTR returned exactly the number we asked for: it may have cut the list off, so only what is earlier than its last row is proven.
            long coveredUntil = keys.size() >= f.perPlatform() ? lastScheduled.get(e.getKey()) : Long.MAX_VALUE;
            changed |= book.reconcile(e.getKey(), keys, coveredUntil, f.currentTime(), confirmed);
        }
        return changed;
    }
}
