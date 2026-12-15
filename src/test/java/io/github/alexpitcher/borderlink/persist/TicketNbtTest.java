package io.github.alexpitcher.borderlink.persist;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.ticket.Holder;
import io.github.alexpitcher.borderlink.core.ticket.Outcome;
import io.github.alexpitcher.borderlink.core.ticket.Ticket;
import io.github.alexpitcher.borderlink.core.ticket.TicketBook;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class TicketNbtTest {

    private static UUID u() {
        return UUID.randomUUID();
    }

    @Test
    void aBookSurvivesASaveAndLoadWithItsStatesAndLog() {
        TicketBook book = new TicketBook();
        Holder alice = Holder.player(u());
        Holder agent = Holder.simulated(u());
        UUID done = u(), moving = u(), fresh = u();
        book.issue(done, alice, "overworld", 1, 2, 4, 100, 1000);
        book.enter(u(), done, alice, "overworld", 1, 110);
        book.exit(u(), done, alice, "overworld", 2, 200);
        book.issue(moving, agent, "overworld", 3, 4, 5, 100, 1000);
        book.enter(u(), moving, agent, "overworld", 3, 150);
        book.issue(fresh, alice, "the_nether", 5, 6, 2, 100, 1000);
        book.enter(u(), fresh, alice, "the_nether", 9, 160);

        TicketBook loaded = new TicketBook();
        assertTrue(TicketNbt.read(TicketNbt.write(book), loaded).isEmpty());

        assertEquals(book.tickets(), loaded.tickets());
        assertEquals(book.logOldestFirst(), loaded.logOldestFirst());
        assertEquals(Ticket.State.COMPLETED, loaded.get(done).state());
        assertEquals(Ticket.State.IN_PROGRESS, loaded.get(moving).state());
        assertEquals(1, loaded.completedJourneys().size());
        assertEquals(1, loaded.log(e -> e.outcome() == Outcome.WRONG_ORIGIN).size());
    }

    @Test
    void aReplayAfterARestartStillChangesNothing() {
        TicketBook book = new TicketBook();
        Holder alice = Holder.player(u());
        UUID id = u(), attempt = u();
        book.issue(id, alice, "overworld", 1, 2, 4, 100, 1000);
        book.enter(attempt, id, alice, "overworld", 1, 110);

        TicketBook loaded = new TicketBook();
        TicketNbt.read(TicketNbt.write(book), loaded);
        assertEquals(Outcome.ACCEPTED, loaded.enter(attempt, id, alice, "overworld", 1, 999).outcome());
        assertEquals(110, loaded.get(id).enteredAt());
    }

    @Test
    void aDamagedRecordIsSkippedAndReportedWithoutLosingTheRest() {
        TicketBook book = new TicketBook();
        Holder alice = Holder.player(u());
        UUID good = u();
        book.issue(good, alice, "overworld", 1, 2, 4, 100, 1000);
        book.issue(u(), alice, "overworld", 3, 4, 4, 100, 1000);
        CompoundTag root = TicketNbt.write(book);
        ((CompoundTag) ((ListTag) root.get("tickets")).get(1)).putString("state", "NOT_A_STATE");

        TicketBook loaded = new TicketBook();
        var problems = TicketNbt.read(root, loaded);
        assertEquals(1, problems.size());
        assertEquals(1, loaded.tickets().size());
        assertNotNull(loaded.get(good));
    }

    @Test
    void aWorldWithoutTheKeyLoadsAnEmptyBook() {
        TicketBook loaded = new TicketBook();
        assertTrue(TicketNbt.read(null, loaded).isEmpty());
        assertTrue(loaded.tickets().isEmpty());
    }

    @Test
    void theWorldDataCarriesTheBookThroughSaveAndLoad() {
        io.github.alexpitcher.borderlink.persist.BorderLinkData data = new io.github.alexpitcher.borderlink.persist.BorderLinkData();
        Holder alice = Holder.player(u());
        UUID id = u();
        data.tickets().issue(id, alice, "overworld", 1, 2, 4, 100, 1000);
        data.tickets().enter(u(), id, alice, "overworld", 1, 110);
        assertTrue(data.isDirty());

        io.github.alexpitcher.borderlink.persist.BorderLinkData back = io.github.alexpitcher.borderlink.persist.BorderLinkData.load(data.save(new CompoundTag()));
        assertEquals(Ticket.State.IN_PROGRESS, back.tickets().get(id).state());
        assertEquals(data.tickets().logOldestFirst(), back.tickets().logOldestFirst());
        assertTrue(io.github.alexpitcher.borderlink.persist.BorderLinkData.load(new io.github.alexpitcher.borderlink.persist.BorderLinkData().save(new CompoundTag())).tickets().tickets().isEmpty());
    }

    @Test
    void changesNotifyTheListenerButLoadingAndReplaysDoNot() {
        int[] n = {0};
        TicketBook book = new TicketBook();
        book.setChangeListener(() -> n[0]++);
        Holder alice = Holder.player(u());
        UUID id = u(), attempt = u();
        book.issue(id, alice, "overworld", 1, 2, 4, 100, 1000);
        book.enter(attempt, id, alice, "overworld", 1, 110);
        int afterFirst = n[0];
        assertTrue(afterFirst >= 2);
        book.enter(attempt, id, alice, "overworld", 1, 120);
        assertEquals(afterFirst, n[0]);
        TicketNbt.read(TicketNbt.write(book), book);
        assertEquals(afterFirst, n[0]);
    }
}
