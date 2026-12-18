package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import io.github.alexpitcher.borderlink.core.timetable.ServiceRow;
import io.github.alexpitcher.borderlink.core.timetable.ServiceStatus;
import io.github.alexpitcher.borderlink.core.timetable.TimetableFilter;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The Railway Services / Timetable section of the Country Administration dashboard, free of networking so it can be tested directly.
 *
 * <p><b>Cancelling here cancels a passenger-information entry only.</b> It changes what passenger displays show; it never stops, holds or
 * alters any train in Minecraft Transit Railway. Nothing in this class touches MTR.
 *
 * <p>The rows come from the server's own fetch of MTR's timetable, never from the client; the client names a service only by its
 * (platform, route, scheduled time) and the server must find it in the fresh rows. Authority is the platform's country: country administrators
 * manage services at platforms inside their territory, operators manage all.
 */
public final class TimetableApi {

    public static final int MAX_ROWS = 300;
    public static final int MAX_AUDIT = 12;
    public static final String AUDIT_PREFIX = "Timetable: ";

    private TimetableApi() {}

    /**
     * @param rows the server's fresh read of MTR's timetable for the platforms in view
     * @param platformIds the platforms that read covers, all of the player's current dimension: a cancelled entry is only shown or changed through
     *                    this screen if its platform is one of them (another dimension's, or one outside the read, is out of scope)
     */
    public record Ctx(BorderLinkData data, TerritoryService.Actor actor, long nowMs, List<ServiceRow> rows, boolean mtrAvailable, Set<Long> platformIds) {
        public Ctx(BorderLinkData data, TerritoryService.Actor actor, long nowMs, List<ServiceRow> rows, boolean mtrAvailable) {
            this(data, actor, nowMs, rows, mtrAvailable, rows.stream().map(r -> r.key().platformId()).collect(java.util.stream.Collectors.toSet()));
        }
        boolean covers(long platformId) { return platformIds.contains(platformId); }
    }

    public static boolean mayManage(TerritoryService.Actor actor, String country) {
        if (actor.authorized()) return true;
        return !country.isEmpty() && actor.canAdminister(country);
    }

    private static List<ServiceKey> rowKeys(Ctx c) {
        List<ServiceKey> keys = new ArrayList<>(c.rows().size());
        for (ServiceRow r : c.rows()) keys.add(r.key());
        return keys;
    }

    private static ServiceKey keyOf(CompoundTag a) { return new ServiceKey(a.getLong("pl"), a.getLong("rt"), a.getLong("sched")); }

    /** The list the screen shows: MTR's services (filtered), merged with the cancelled records, soonest first, and the recent timetable changes this admin may see. */
    public static CompoundTag view(Ctx c, TimetableFilter f) {
        CancellationBook book = c.data().cancellations();
        book.setHoldMs(io.github.alexpitcher.borderlink.config.BorderLinkConfig.cancelledHoldMs());
        List<CompoundTag> out = new ArrayList<>();
        // each record belongs to at most one listed row and each row to at most one record, nearest first (ServiceKey.assign, the same rule
        // the book and the passenger displays use); the scheduled time can move a few seconds when MTR goes live
        Cancellation[] owner = new Cancellation[c.rows().size()];
        List<Cancellation> ghosts = new ArrayList<>();
        List<Cancellation> all = book.all();
        List<ServiceKey> recKeys = new ArrayList<>();
        for (Cancellation cx : all) recKeys.add(cx.key());
        int[] own = ServiceKey.assign(recKeys, rowKeys(c));
        for (int i = 0; i < all.size(); i++) {
            Cancellation cx = all.get(i);
            if (own[i] >= 0) owner[own[i]] = cx; else if (c.covers(cx.key().platformId())) ghosts.add(cx);   // other dimensions' and out-of-read platforms are out of scope; MTR no longer lists it (departed, or gone after a regeneration): kept visible for the hold
        }
        for (int i = 0; i < c.rows().size(); i++) {
            ServiceRow r = c.rows().get(i);
            if (f.matches(r)) out.add(entry(c, r, owner[i]));
        }
        for (Cancellation cx : ghosts) {
            var in = cx.info();
            ServiceRow ghost = new ServiceRow(cx.key(), cx.key().scheduledMs(), cx.key().scheduledMs(), 0, false, in.terminating(), cx.destination(), in.routeName(), in.routeNumber(), in.colour(), in.platformName(), "", countryOfPlatform(c, cx.key().platformId()));
            if (f.equals(TimetableFilter.ANY) || f.matches(ghost)) out.add(entry(c, ghost, cx));
        }
        out.sort(Comparator.comparingLong(t -> t.getLong("sched")));
        CompoundTag body = new CompoundTag();
        ListTag list = new ListTag();
        int n = 0;
        for (CompoundTag t : out) { if (n++ >= MAX_ROWS) break; list.add(t); }
        body.put("services", list);
        body.putBoolean("truncated", out.size() > MAX_ROWS);
        body.putBoolean("mtr", c.mtrAvailable());
        body.putLong("now", c.nowMs());
        body.putLong("hold_min", book.holdMs() / 60_000);
        ListTag audit = new ListTag();
        for (var a : c.data().territory().audit().latestVisibleTo(200, c.actor().authorized(), c.actor().countries())) {
            if (!a.summary().startsWith(AUDIT_PREFIX)) continue;
            CompoundTag t = new CompoundTag();
            t.putLong("at", a.epochMillisUtc());
            t.putString("by", a.actorName());
            t.putString("what", a.summary().substring(AUDIT_PREFIX.length()));
            audit.add(t);
            if (audit.size() >= MAX_AUDIT) break;
        }
        body.put("audit", audit);
        return body;
    }

    private static CompoundTag entry(Ctx c, ServiceRow r, Cancellation cx) {
        boolean cancelled = cx != null && !cx.orphaned();
        CompoundTag t = new CompoundTag();
        t.putLong("pl", r.key().platformId());
        t.putLong("rt", r.key().routeId());
        t.putLong("sched", r.scheduledMs());
        t.putLong("exp", r.expectedMs());
        t.putLong("dev", r.deviationMs());
        t.putBoolean("live", r.realtime());
        t.putBoolean("term", r.terminating());
        t.putString("dest", r.destination());
        t.putString("route", r.routeName());
        t.putString("num", r.routeNumber());
        t.putInt("col", r.routeColour());
        t.putString("plat", r.platformName());
        t.putString("station", r.station());
        t.putString("country", r.country());
        t.putString("status", ServiceStatus.of(r, c.nowMs(), cancelled).name());
        t.putBoolean("cancelled", cancelled);
        t.putBoolean("orphan", cx != null && cx.orphaned());
        if (cx != null) { t.putString("reason", cx.reason()); t.putString("cby", cx.byName()); }
        t.putBoolean("manage", mayManage(c.actor(), r.country()));
        return t;
    }

    /** @return ack body: {ok, key, args[]} */
    public static CompoundTag cancel(Ctx c, CompoundTag args) {
        ServiceKey k = keyOf(args);
        ServiceRow row = find(c, k);
        if (row == null) return ack(false, "borderlink.timetable.err.not_listed");
        if (!mayManage(c.actor(), row.country())) return ack(false, "borderlink.timetable.err.unauthorized");
        CancellationBook book = c.data().cancellations();
        book.setHoldMs(io.github.alexpitcher.borderlink.config.BorderLinkConfig.cancelledHoldMs());
        String reason = args.getString("reason");
        var res = book.cancel(row.key(), row.destination(), c.actor().id(), c.actor().name(), c.nowMs(), reason,
                new Cancellation.Info(row.routeName(), row.routeNumber(), row.routeColour(), row.platformName(), row.terminating()), rowKeys(c));
        switch (res) {
            case CANCELLED -> {
                audit(c, row, "cancelled the passenger information for " + describe(row) + (book.get(row.key()).reason().isEmpty() ? "" : " (" + book.get(row.key()).reason() + ")"));
                return ack(true, "borderlink.timetable.cancelled", describe(row));
            }
            case ALREADY_CANCELLED -> { return ack(false, "borderlink.timetable.err.already", describe(row)); }
            case TOO_LATE -> { return ack(false, "borderlink.timetable.err.too_late", describe(row)); }
            case FULL -> { return ack(false, "borderlink.timetable.err.full"); }
            default -> { return ack(false, "borderlink.timetable.err.unknown"); }
        }
    }

    public static CompoundTag reinstate(Ctx c, CompoundTag args) {
        ServiceKey k = keyOf(args);
        CancellationBook book = c.data().cancellations();
        Cancellation cx = book.ownerOf(k, rowKeys(c));
        if (cx == null || !c.covers(cx.key().platformId())) return ack(false, "borderlink.timetable.err.not_cancelled");
        ServiceRow row = find(c, cx.key());
        String country = row != null ? row.country() : countryOfPlatform(c, cx.key().platformId());
        if (!mayManage(c.actor(), country)) return ack(false, "borderlink.timetable.err.unauthorized");
        String what = row != null ? describe(row) : cx.destination();
        book.reinstate(cx.key());
        audit(c, row, "reinstated the passenger information for " + what);
        return ack(true, "borderlink.timetable.reinstated", what);
    }

    /** A cancelled entry MTR no longer lists has no row; its country is whatever the platform's other services say, else unknown (operators only). */
    private static String countryOfPlatform(Ctx c, long platformId) {
        for (ServiceRow r : c.rows()) if (r.key().platformId() == platformId) return r.country();
        return "";
    }

    private static ServiceRow find(Ctx c, ServiceKey k) {
        List<ServiceKey> keys = rowKeys(c);
        int exact = keys.indexOf(k);
        if (exact >= 0) return c.rows().get(exact);
        int[] at = ServiceKey.assign(List.of(k), keys);
        return at[0] < 0 ? null : c.rows().get(at[0]);
    }

    static String describe(ServiceRow r) {
        return fmt(r.scheduledMs()) + " " + (r.routeName().isEmpty() ? "" : first(r.routeName()) + " ") + "to " + first(r.destination()) + (r.platformName().isEmpty() ? "" : ", platform " + first(r.platformName()));
    }

    /** MTR names carry every language, "A|B"; a sentence names the first. */
    private static String first(String multi) { int i = multi.indexOf('|'); return i < 0 ? multi : multi.substring(0, i); }

    private static String fmt(long ms) {
        var t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    private static void audit(Ctx c, ServiceRow row, String what) {
        Set<String> countries = row == null || row.country().isEmpty() ? Set.of() : Set.of(row.country());
        c.data().territory().audit().add(c.nowMs(), c.actor().id(), c.actor().name(), AUDIT_PREFIX + what, countries);
    }

    static CompoundTag ack(boolean ok, String key, String... args) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("ok", ok);
        t.putString("key", key);
        ListTag a = new ListTag();
        for (String s : args) a.add(StringTag.valueOf(s));
        t.put("args", a);
        return t;
    }
}
