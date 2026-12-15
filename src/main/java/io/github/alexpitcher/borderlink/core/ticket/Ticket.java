package io.github.alexpitcher.borderlink.core.ticket;

import java.util.UUID;

/**
 * One purchased railway ticket (#176). A server-held record: the item a player carries, if any, only names the id and is never trusted.
 *
 * @param id             the ticket reference
 * @param holder         who it was issued to (a player or a simulated passenger); only the holder may use it
 * @param network        the network it is valid on (a dimension network key), so tickets never cross networks
 * @param origin         station id the journey starts at (the entry gate must be at this station)
 * @param destination    station id the journey ends at (the exit gate must be at this station)
 * @param fare           what was paid, in MTR balance units
 * @param issuedAt       game time of purchase
 * @param validUntil     game time after which an unused ticket can no longer start a journey
 * @param state          where it is in its life
 * @param enteredAt      game time of the accepted entry, -1 before
 * @param exitedAt       game time of the accepted exit, -1 before
 * @param exitStation    station id of the accepted exit, -1 before (always the destination once completed)
 */
public record Ticket(UUID id, Holder holder, String network, long origin, long destination, int fare, long issuedAt, long validUntil,
                     State state, long enteredAt, long exitedAt, long exitStation) {

    public enum State {
        /** Bought, not yet used. */
        ISSUED,
        /** Entry accepted; the passenger is on the network. */
        IN_PROGRESS,
        /** Exit accepted at the destination. Consumed. */
        COMPLETED,
        /** Never used before it lapsed. */
        EXPIRED,
        /** Released by staff, or cancelled. Consumed. */
        VOID;

        public boolean consumed() {
            return this == COMPLETED || this == EXPIRED || this == VOID;
        }
    }

    public Ticket {
        if (origin == destination) throw new IllegalArgumentException("origin and destination must differ");
        if (fare < 0) throw new IllegalArgumentException("fare must not be negative");
    }

    static Ticket issue(UUID id, Holder holder, String network, long origin, long destination, int fare, long now, long validFor) {
        return new Ticket(id, holder, network, origin, destination, fare, now, now + validFor, State.ISSUED, -1, -1, -1);
    }

    Ticket with(State s) {
        return new Ticket(id, holder, network, origin, destination, fare, issuedAt, validUntil, s, enteredAt, exitedAt, exitStation);
    }

    Ticket entered(long at) {
        return new Ticket(id, holder, network, origin, destination, fare, issuedAt, validUntil, State.IN_PROGRESS, at, exitedAt, exitStation);
    }

    Ticket exited(long at, long station) {
        return new Ticket(id, holder, network, origin, destination, fare, issuedAt, validUntil, State.COMPLETED, enteredAt, at, station);
    }
}
