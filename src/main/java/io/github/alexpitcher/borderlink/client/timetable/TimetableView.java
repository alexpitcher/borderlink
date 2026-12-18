package io.github.alexpitcher.borderlink.client.timetable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** What the server last sent for the Railway Services screen. Nothing here is believed by the server when it comes back. */
record TimetableView(List<Row> rows, List<Change> changes, boolean truncated, boolean mtr, long holdMinutes, long shift) {

    /** Times arrive on the timetable source's clock; {@code shift} turns them into this machine's wall clock (wall at send minus source now). */
    record Row(long platformId, long routeId, long scheduled, long expected, long deviation, boolean live, boolean terminating, String destination,
               String route, String routeNumber, int colour, String platform, String station, String status, boolean cancelled, boolean orphan,
               String reason, String cancelledBy, boolean manage) {
        String key() { return platformId + ":" + routeId + ":" + scheduled; }
    }

    record Change(long at, String by, String what) {}

    static TimetableView parse(CompoundTag b) {
        List<Row> rows = new ArrayList<>();
        for (Tag tag : b.getList("services", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) tag;
            rows.add(new Row(t.getLong("pl"), t.getLong("rt"), t.getLong("sched"), t.getLong("exp"), t.getLong("dev"), t.getBoolean("live"), t.getBoolean("term"),
                    t.getString("dest"), t.getString("route"), t.getString("num"), t.getInt("col"), t.getString("plat"), t.getString("station"), t.getString("status"),
                    t.getBoolean("cancelled"), t.getBoolean("orphan"), t.getString("reason"), t.getString("cby"), t.getBoolean("manage")));
        }
        List<Change> changes = new ArrayList<>();
        for (Tag tag : b.getList("audit", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) tag;
            changes.add(new Change(t.getLong("at"), t.getString("by"), t.getString("what")));
        }
        long wall = b.getLong("wall");
        return new TimetableView(rows, changes, b.getBoolean("truncated"), b.getBoolean("mtr"), b.getLong("hold_min"), wall == 0 ? 0 : wall - b.getLong("now"));
    }
}
