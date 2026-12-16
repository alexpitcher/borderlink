package io.github.alexpitcher.borderlink.core.timetable;

/**
 * The running status the dashboard shows, from the same rules as the passenger boards ({@code board.js}): a status is only claimed when MTR's data supports it.
 * Cancelled is never inferred: it is only ever an operator's passenger-information decision.
 */
public enum ServiceStatus {
    SCHEDULED, AWAITING_LIVE, ON_TIME, DELAYED, EARLY, AT_PLATFORM, CANCELLED;

    public static final long DELAY_MS = 60_000, AWAITING_MS = 3 * 60_000;

    public static ServiceStatus of(ServiceRow r, long now, boolean cancelled) {
        if (cancelled) return CANCELLED;
        if (!r.realtime()) return r.scheduledMs() - now <= AWAITING_MS ? AWAITING_LIVE : SCHEDULED;
        if (r.expectedMs() <= now && now < r.departureMs()) return AT_PLATFORM;
        if (r.deviationMs() >= DELAY_MS) return DELAYED;
        if (r.deviationMs() <= -DELAY_MS) return EARLY;
        return ON_TIME;
    }
}
