package io.github.alexpitcher.borderlink.api;

/**
 * One country's approval of an international railway service (ADR 0016, #234).
 *
 * @param serviceId   the opaque service id the requesting mod supplied
 * @param countryId   the country answering
 * @param state       where the approval stands; see {@link State}
 * @param requestedBy who asked (a name, or empty)
 * @param requestedAt when it was last asked, epoch milliseconds
 * @param decidedBy   the administrator who answered, or empty while {@link State#REQUESTED}
 * @param decidedAt   when they answered, epoch milliseconds, or 0 while requested
 * @param reason      their short note, or empty
 */
public record ApiApproval(String serviceId, String countryId, State state, String requestedBy, long requestedAt, String decidedBy, long decidedAt, String reason) {

    public enum State {
        /** Asked, not yet answered. The service is not cleared. */
        REQUESTED,
        /** The country allows the service. */
        APPROVED,
        /** The country refused it. */
        DENIED,
        /** The country first approved, then took the approval back. A running service may be halted at the next station where passengers can leave. */
        WITHDRAWN
    }
}
