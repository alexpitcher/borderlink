package io.github.alexpitcher.borderlink.core.ticket;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TicketBookTest {

    private static final String NET = "overworld";
    private static final long A = 1, B = 2, C = 3;
    private final Holder alice = Holder.player(UUID.randomUUID());
    private final Holder bob = Holder.player(UUID.randomUUID());
    private final TicketBook book = new TicketBook();
    private final UUID id = UUID.randomUUID();

    private Ticket buy(Holder h) {
        return book.issue(id, h, NET, A, B, 4, 100, 1000);
    }

    private static UUID u() {
        return UUID.randomUUID();
    }

    @Test
    void aJourneyIsEnteredAtTheOriginAndExitedAtTheDestinationOnce() {
        buy(alice);
        assertEquals(Outcome.ACCEPTED, book.enter(u(), id, alice, NET, A, 110).outcome());
        assertEquals(Ticket.State.IN_PROGRESS, book.get(id).state());
        assertEquals(Outcome.ACCEPTED, book.exit(u(), id, alice, NET, B, 200).outcome());
        assertEquals(Ticket.State.COMPLETED, book.get(id).state());
        assertEquals(1, book.completedJourneys().size());
        assertEquals(Outcome.CONSUMED, book.enter(u(), id, alice, NET, A, 210).outcome());
        assertEquals(Outcome.CONSUMED, book.exit(u(), id, alice, NET, B, 220).outcome());
    }

    @Test
    void aWrongStationIsRefusedAndDoesNotBurnTheTicket() {
        buy(alice);
        assertEquals(Outcome.WRONG_ORIGIN, book.enter(u(), id, alice, NET, C, 110).outcome());
        assertEquals(Ticket.State.ISSUED, book.get(id).state());
        assertEquals(Outcome.ACCEPTED, book.enter(u(), id, alice, NET, A, 120).outcome());
        assertEquals(Outcome.WRONG_DESTINATION, book.exit(u(), id, alice, NET, C, 130).outcome());
        assertEquals(Ticket.State.IN_PROGRESS, book.get(id).state());
        assertEquals(Outcome.ACCEPTED, book.exit(u(), id, alice, NET, B, 140).outcome());
    }

    @Test
    void youCannotExitWithoutEnteringOrEnterTwice() {
        buy(alice);
        assertEquals(Outcome.NOT_ENTERED, book.exit(u(), id, alice, NET, B, 110).outcome());
        book.enter(u(), id, alice, NET, A, 120);
        assertEquals(Outcome.ALREADY_ENTERED, book.enter(u(), id, alice, NET, A, 130).outcome());
    }

    @Test
    void onlyTheHolderOnTheRightNetworkCanUseATicket() {
        buy(alice);
        assertEquals(Outcome.NOT_HOLDER, book.enter(u(), id, bob, NET, A, 110).outcome());
        assertEquals(Outcome.WRONG_NETWORK, book.enter(u(), id, alice, "the_nether", A, 110).outcome());
        assertEquals(Outcome.UNKNOWN_TICKET, book.enter(u(), u(), alice, NET, A, 110).outcome());
        assertEquals(Ticket.State.ISSUED, book.get(id).state());
    }

    @Test
    void aRetryWithTheSameAttemptIdChangesNothingAndReturnsTheFirstAnswer() {
        buy(alice);
        UUID attempt = u();
        JourneyEvent first = book.enter(attempt, id, alice, NET, A, 110);
        JourneyEvent again = book.enter(attempt, id, alice, NET, A, 115);
        assertSame(first, again);
        assertEquals(1, book.log(e -> true).size());
        assertEquals(110, book.get(id).enteredAt());
        assertEquals(Outcome.ALREADY_ENTERED, book.enter(u(), id, alice, NET, A, 120).outcome());
    }

    @Test
    void anUnusedTicketExpiresButOneInProgressDoesNot() {
        buy(alice);
        assertEquals(Outcome.EXPIRED, book.enter(u(), id, alice, NET, A, 1101).outcome());
        UUID second = u();
        book.issue(second, alice, NET, A, B, 4, 100, 1000);
        book.enter(u(), second, alice, NET, A, 500);
        assertEquals(1, book.expire(5000));
        assertEquals(Ticket.State.IN_PROGRESS, book.get(second).state());
        assertEquals(Outcome.ACCEPTED, book.exit(u(), second, alice, NET, B, 6000).outcome());
    }

    @Test
    void staffCanReleaseAStuckPassengerAndTheTicketIsThenVoid() {
        buy(alice);
        book.enter(u(), id, alice, NET, A, 110);
        assertTrue(book.staffRelease(id));
        assertEquals(Ticket.State.VOID, book.get(id).state());
        assertFalse(book.staffRelease(id));
        assertEquals(Outcome.CONSUMED, book.exit(u(), id, alice, NET, B, 120).outcome());
        assertEquals(0, book.completedJourneys().size());
    }

    @Test
    void rejectedAttemptsAreLoggedButNeverCountAsTravel() {
        buy(alice);
        book.enter(u(), id, alice, NET, C, 110);
        book.enter(u(), id, bob, NET, A, 111);
        assertEquals(2, book.log(e -> e.outcome() != Outcome.ACCEPTED).size());
        assertEquals(0, book.completedJourneys().size());
        assertEquals(bob, book.log(e -> e.holder().equals(bob)).get(0).holder());
    }

    @Test
    void simulatedPassengersFollowTheSameRules() {
        Holder agent = Holder.simulated(UUID.randomUUID());
        book.issue(id, agent, NET, A, B, 4, 100, 1000);
        assertEquals(Outcome.ACCEPTED, book.enter(u(), id, agent, NET, A, 110).outcome());
        assertEquals(Outcome.WRONG_DESTINATION, book.exit(u(), id, agent, NET, A, 120).outcome());
        assertEquals(Outcome.ACCEPTED, book.exit(u(), id, agent, NET, B, 130).outcome());
    }

    @Test
    void theLogIsBoundedAndKeepsTheNewest() {
        TicketBook small = new TicketBook(3);
        UUID t = u();
        small.issue(t, alice, NET, A, B, 4, 0, 1000);
        for (int i = 0; i < 5; i++) small.enter(u(), t, alice, NET, C, i);
        assertEquals(3, small.log(e -> true).size());
        assertEquals(4, small.log(e -> true).get(0).at());
    }

    @Test
    void aTicketCannotStartAndEndAtTheSameStation() {
        assertThrows(IllegalArgumentException.class, () -> book.issue(id, alice, NET, A, A, 4, 0, 10));
    }
}
