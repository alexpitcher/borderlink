package io.github.alexpitcher.borderlink.core.ticket;

import java.util.UUID;

/**
 * One line of the journey log: a validation attempt at a gate and what came of it. Rejected attempts are logged as such and are never
 * counted as travel. Ticket validation is not immigration clearance and creates no border event.
 *
 * @param attempt  the caller's id for this attempt; replaying the same id returns the first result and changes nothing
 * @param ticket   the ticket presented
 * @param holder   who presented it
 * @param entry    true for a gate entry, false for an exit
 * @param station  the station id of the gate
 * @param at       game time
 * @param outcome  what happened
 */
public record JourneyEvent(UUID attempt, UUID ticket, Holder holder, boolean entry, long station, long at, Outcome outcome) {
}
