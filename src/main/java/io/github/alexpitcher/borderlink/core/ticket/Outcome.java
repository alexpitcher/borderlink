package io.github.alexpitcher.borderlink.core.ticket;

/** What happened to one validation attempt. Only {@link #ACCEPTED} moves a ticket; everything else leaves it exactly as it was. */
public enum Outcome {
    ACCEPTED,
    /** No such ticket. */
    UNKNOWN_TICKET,
    /** The ticket belongs to someone else. */
    NOT_HOLDER,
    /** The ticket is for another network (dimension). */
    WRONG_NETWORK,
    /** Used up, lapsed or voided. */
    CONSUMED,
    /** Unused and past its validity. */
    EXPIRED,
    /** Entry at a station that is not the ticket's origin. */
    WRONG_ORIGIN,
    /** Entry with a ticket that has already been used to enter. */
    ALREADY_ENTERED,
    /** Exit with a ticket that was never used to enter. */
    NOT_ENTERED,
    /** Exit at a station that is not the ticket's destination. */
    WRONG_DESTINATION
}
