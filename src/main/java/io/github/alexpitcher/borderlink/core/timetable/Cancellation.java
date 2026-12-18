package io.github.alexpitcher.borderlink.core.timetable;

import java.util.UUID;

/**
 * An operator's decision that one passenger-information entry is shown as cancelled. This is <b>information only</b>: it does not
 * cancel, hold or alter any train in Minecraft Transit Railway.
 *
 * @param destination what the entry said when it was cancelled, kept so the dashboard can still name it after MTR has dropped the row
 * @param reason      optional free text from the operator (shown on the dashboard and in the audit log, never trusted as markup)
 * @param orphanedAt  0 while the service is still found in MTR's timetable, else when it was first found to be gone (a regenerated depot)
 * @param matchToleranceMs the tightest observed identity window, kept after a neighbour vanishes
 */
public record Cancellation(ServiceKey key, String destination, UUID by, String byName, long cancelledAt, long orphanedAt, String reason, Info info, long matchToleranceMs) {

    /**
     * What a board needs to draw the row when MTR no longer lists it (it drops a row at its expected departure) or has never been asked, e.g. a board
     * loaded after that: kept from the moment of cancelling.
     */
    public record Info(String routeName, String routeNumber, int colour, String platformName, boolean terminating) {
        public static final Info NONE = new Info("", "", 0xFFFFFF, "", false);

        public Info {
            routeName = routeName == null ? "" : routeName;
            routeNumber = routeNumber == null ? "" : routeNumber;
            platformName = platformName == null ? "" : platformName;
        }
    }

    public static final int MAX_REASON = 80;

    public Cancellation {
        destination = destination == null ? "" : destination;
        byName = byName == null ? "" : byName;
        info = info == null ? Info.NONE : info;
        matchToleranceMs = Math.max(1_000, Math.min(ServiceKey.TOLERANCE_MS, matchToleranceMs));
        reason = reason == null ? "" : reason.strip().length() > MAX_REASON ? reason.strip().substring(0, MAX_REASON) : reason.strip();
    }

    public Cancellation(ServiceKey key, String destination, UUID by, String byName, long cancelledAt, long orphanedAt, String reason, Info info) {
        this(key, destination, by, byName, cancelledAt, orphanedAt, reason, info, ServiceKey.TOLERANCE_MS);
    }

    public Cancellation(ServiceKey key, String destination, UUID by, String byName, long cancelledAt, long orphanedAt, String reason) {
        this(key, destination, by, byName, cancelledAt, orphanedAt, reason, Info.NONE);
    }

    public Cancellation(ServiceKey key, String destination, UUID by, String byName, long cancelledAt, long orphanedAt) {
        this(key, destination, by, byName, cancelledAt, orphanedAt, "", Info.NONE);
    }

    public boolean orphaned() { return orphanedAt != 0; }

    Cancellation withKey(ServiceKey k) { return new Cancellation(k, destination, by, byName, cancelledAt, orphanedAt, reason, info, matchToleranceMs); }

    Cancellation withMatchTolerance(long tolerance) { return tolerance >= matchToleranceMs ? this : new Cancellation(key, destination, by, byName, cancelledAt, orphanedAt, reason, info, tolerance); }

    Cancellation withOrphanedAt(long t) { return new Cancellation(key, destination, by, byName, cancelledAt, t, reason, info, matchToleranceMs); }
}
