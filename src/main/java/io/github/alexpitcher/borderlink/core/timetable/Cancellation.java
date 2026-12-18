package io.github.alexpitcher.borderlink.core.timetable;

import java.util.UUID;

/**
 * An operator's decision that one passenger-information entry is shown as cancelled. This is <b>information only</b>: it does not
 * cancel, hold or alter any train in Minecraft Transit Railway.
 *
 * @param destination what the entry said when it was cancelled, kept so the dashboard can still name it after MTR has dropped the row
 * @param orphanedAt  0 while the service is still found in MTR's timetable, else when it was first found to be gone (a regenerated depot)
 */
public record Cancellation(ServiceKey key, String destination, UUID by, String byName, long cancelledAt, long orphanedAt) {

    public Cancellation {
        destination = destination == null ? "" : destination;
        byName = byName == null ? "" : byName;
    }

    public boolean orphaned() { return orphanedAt != 0; }

    Cancellation withOrphanedAt(long t) { return new Cancellation(key, destination, by, byName, cancelledAt, t); }
}
