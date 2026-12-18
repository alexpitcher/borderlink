package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** NBT form of the cancelled passenger-information entries. Reads defensively: a damaged record is skipped and reported, never fatal. Worlds without the key load none. */
public final class CancellationNbt {

    public static final String KEY = "service_cancellations";

    private CancellationNbt() {}

    public static CompoundTag write(CancellationBook book) {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (Cancellation c : book.all()) {
            CompoundTag t = new CompoundTag();
            t.putLong("platform", c.key().platformId());
            t.putLong("route", c.key().routeId());
            t.putLong("scheduled", c.key().scheduledMs());
            t.putLong("match_tolerance", c.matchToleranceMs());
            t.putString("destination", c.destination());
            t.putUUID("by", c.by());
            t.putString("by_name", c.byName());
            t.putLong("cancelled_at", c.cancelledAt());
            t.putLong("orphaned_at", c.orphanedAt());
            if (!c.reason().isEmpty()) t.putString("reason", c.reason());
            t.putString("route_name", c.info().routeName());
            t.putString("route_number", c.info().routeNumber());
            t.putInt("colour", c.info().colour());
            t.putString("platform_name", c.info().platformName());
            t.putBoolean("terminating", c.info().terminating());
            list.add(t);
        }
        root.put("records", list);
        return root;
    }

    public static List<String> read(CompoundTag root, CancellationBook book) {
        List<String> problems = new ArrayList<>();
        List<Cancellation> out = new ArrayList<>();
        if (root != null) {
            ListTag list = root.getList("records", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                try {
                    CompoundTag t = list.getCompound(i);
                    if (!t.contains("platform") || !t.contains("route") || !t.contains("scheduled")) throw new IllegalArgumentException("missing identity");
                    out.add(new Cancellation(new ServiceKey(t.getLong("platform"), t.getLong("route"), t.getLong("scheduled")), t.getString("destination"),
                            t.getUUID("by"), t.getString("by_name"), t.getLong("cancelled_at"), t.getLong("orphaned_at"), t.getString("reason"),
                            new Cancellation.Info(t.getString("route_name"), t.getString("route_number"), t.contains("colour") ? t.getInt("colour") : 0xFFFFFF,
                                    t.getString("platform_name"), t.getBoolean("terminating")), t.contains("match_tolerance", Tag.TAG_ANY_NUMERIC) ? t.getLong("match_tolerance") : ServiceKey.TOLERANCE_MS));
                } catch (RuntimeException e) {
                    problems.add("service cancellation #" + i + ": " + e);
                }
            }
        }
        book.restore(out);
        return problems;
    }
}
