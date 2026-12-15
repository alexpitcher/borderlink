package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.ticket.Holder;
import io.github.alexpitcher.borderlink.core.ticket.JourneyEvent;
import io.github.alexpitcher.borderlink.core.ticket.Outcome;
import io.github.alexpitcher.borderlink.core.ticket.Ticket;
import io.github.alexpitcher.borderlink.core.ticket.TicketBook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * NBT form of the ticket book (#176), stored under one key beside the rest of the world data. Like the other stores it reads defensively:
 * a damaged record is skipped and reported, never fatal. Older worlds without the key load an empty book; no schema bump is needed.
 */
public final class TicketNbt {

    public static final String KEY = "tickets";

    private TicketNbt() {}

    public static CompoundTag write(TicketBook book) {
        CompoundTag root = new CompoundTag();
        ListTag tickets = new ListTag();
        for (Ticket t : book.tickets()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", t.id());
            putHolder(c, t.holder());
            c.putString("network", t.network());
            c.putLong("origin", t.origin());
            c.putLong("destination", t.destination());
            c.putInt("fare", t.fare());
            c.putLong("issued_at", t.issuedAt());
            c.putLong("valid_until", t.validUntil());
            c.putString("state", t.state().name());
            c.putLong("entered_at", t.enteredAt());
            c.putLong("exited_at", t.exitedAt());
            c.putLong("exit_station", t.exitStation());
            tickets.add(c);
        }
        root.put("tickets", tickets);
        ListTag log = new ListTag();
        for (JourneyEvent e : book.logOldestFirst()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("attempt", e.attempt());
            c.putUUID("ticket", e.ticket());
            putHolder(c, e.holder());
            c.putBoolean("entry", e.entry());
            c.putLong("station", e.station());
            c.putLong("at", e.at());
            c.putString("outcome", e.outcome().name());
            log.add(c);
        }
        root.put("log", log);
        return root;
    }

    /** Loads into {@code book}; every unreadable record is described in the returned list and skipped. */
    public static List<String> read(CompoundTag root, TicketBook book) {
        List<String> problems = new ArrayList<>();
        List<Ticket> tickets = new ArrayList<>();
        List<JourneyEvent> log = new ArrayList<>();
        if (root != null) {
            ListTag ts = root.getList("tickets", Tag.TAG_COMPOUND);
            for (int i = 0; i < ts.size(); i++) {
                try {
                    CompoundTag c = ts.getCompound(i);
                    tickets.add(new Ticket(c.getUUID("id"), holder(c), c.getString("network"), c.getLong("origin"), c.getLong("destination"),
                            c.getInt("fare"), c.getLong("issued_at"), c.getLong("valid_until"), Ticket.State.valueOf(c.getString("state")),
                            c.getLong("entered_at"), c.getLong("exited_at"), c.getLong("exit_station")));
                } catch (RuntimeException e) {
                    problems.add("ticket #" + i + ": " + e);
                }
            }
            ListTag ls = root.getList("log", Tag.TAG_COMPOUND);
            for (int i = 0; i < ls.size(); i++) {
                try {
                    CompoundTag c = ls.getCompound(i);
                    log.add(new JourneyEvent(c.getUUID("attempt"), c.getUUID("ticket"), holder(c), c.getBoolean("entry"), c.getLong("station"),
                            c.getLong("at"), Outcome.valueOf(c.getString("outcome"))));
                } catch (RuntimeException e) {
                    problems.add("journey event #" + i + ": " + e);
                }
            }
        }
        book.restore(tickets, log);
        return problems;
    }

    private static void putHolder(CompoundTag c, Holder h) {
        c.putString("holder_kind", h.kind().name());
        c.putUUID("holder", h.id());
    }

    private static Holder holder(CompoundTag c) {
        return new Holder(Holder.Kind.valueOf(c.getString("holder_kind")), c.getUUID("holder"));
    }
}
