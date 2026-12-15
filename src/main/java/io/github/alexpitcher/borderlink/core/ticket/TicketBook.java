package io.github.alexpitcher.borderlink.core.ticket;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The server's ticket book and journey log (#176): pure rules, no game types, so players and simulated passengers (#89) share them.
 *
 * <p>A ticket is issued for one origin and one destination, entered once at the origin and exited once at the destination. A gate that
 * rejects a ticket leaves it untouched, so a wrong turn does not burn it. Every attempt carries an id: asking again with the same id after a
 * lost packet returns the first answer and changes nothing, so a retry never consumes or charges twice. The log is bounded; the oldest
 * events fall off first (and with them their replay protection, which only has to cover a lost packet, not a month).
 */
public final class TicketBook {

    public static final int DEFAULT_LOG_LIMIT = 5000;

    private final Map<UUID, Ticket> tickets = new LinkedHashMap<>();
    private final Map<UUID, JourneyEvent> attempts = new LinkedHashMap<>();
    private final int logLimit;
    private Runnable onChange = () -> {};

    public TicketBook() {
        this(DEFAULT_LOG_LIMIT);
    }

    public TicketBook(int logLimit) {
        if (logLimit < 1) throw new IllegalArgumentException("logLimit");
        this.logLimit = logLimit;
    }

    /** Called after every change worth saving; the world data uses it to mark itself dirty. */
    public void setChangeListener(Runnable r) {
        onChange = r == null ? () -> {} : r;
    }

    /** Loads saved state, replacing what is there, without notifying (a load is not a change). */
    public void restore(Collection<Ticket> savedTickets, Collection<JourneyEvent> savedLog) {
        tickets.clear();
        attempts.clear();
        for (Ticket t : savedTickets) tickets.put(t.id(), t);
        for (JourneyEvent e : savedLog) attempts.put(e.attempt(), e);
        while (attempts.size() > logLimit) attempts.remove(attempts.keySet().iterator().next());
    }

    /** The journey log oldest first, as it should be saved. */
    public List<JourneyEvent> logOldestFirst() {
        return List.copyOf(attempts.values());
    }

    /** Issues a ticket. The caller has already taken the payment; this only records what was bought. Issuing an existing id returns it unchanged. */
    public Ticket issue(UUID id, Holder holder, String network, long origin, long destination, int fare, long now, long validFor) {
        Ticket existing = tickets.get(id);
        if (existing != null) return existing;
        Ticket t = Ticket.issue(id, holder, network, origin, destination, fare, now, validFor);
        tickets.put(id, t);
        onChange.run();
        return t;
    }

    public Ticket get(UUID id) {
        return tickets.get(id);
    }

    /** A gate at {@code station} on {@code network} asks to let {@code holder} onto the network with {@code ticket}. */
    public JourneyEvent enter(UUID attempt, UUID ticket, Holder holder, String network, long station, long now) {
        JourneyEvent replay = attempts.get(attempt);
        if (replay != null) return replay;
        Ticket t = tickets.get(ticket);
        Outcome o = check(t, holder, network, now);
        if (o == Outcome.ACCEPTED) {
            if (t.state() == Ticket.State.IN_PROGRESS) o = Outcome.ALREADY_ENTERED;
            else if (station != t.origin()) o = Outcome.WRONG_ORIGIN;
        }
        if (o == Outcome.ACCEPTED) tickets.put(ticket, t.entered(now));
        return record(attempt, ticket, holder, true, station, now, o);
    }

    /** A gate at {@code station} on {@code network} asks to let {@code holder} off the network with {@code ticket}. */
    public JourneyEvent exit(UUID attempt, UUID ticket, Holder holder, String network, long station, long now) {
        JourneyEvent replay = attempts.get(attempt);
        if (replay != null) return replay;
        Ticket t = tickets.get(ticket);
        Outcome o = check(t, holder, network, now);
        if (o == Outcome.ACCEPTED) {
            if (t.state() == Ticket.State.ISSUED) o = Outcome.NOT_ENTERED;
            else if (station != t.destination()) o = Outcome.WRONG_DESTINATION;
        }
        if (o == Outcome.ACCEPTED) tickets.put(ticket, t.exited(now, station));
        return record(attempt, ticket, holder, false, station, now, o);
    }

    /**
     * The staff exception path: a passenger stuck with a rejected or lost ticket is let out, and the ticket is voided so it cannot be used
     * again. Returns false when there is no such ticket or it was already consumed.
     */
    public boolean staffRelease(UUID ticket) {
        Ticket t = tickets.get(ticket);
        if (t == null || t.state().consumed()) return false;
        tickets.put(ticket, t.with(Ticket.State.VOID));
        onChange.run();
        return true;
    }

    /** Marks unused tickets past their validity as expired. A ticket already in progress is left alone: the passenger is on the network. */
    public int expire(long now) {
        int n = 0;
        for (Map.Entry<UUID, Ticket> e : tickets.entrySet()) {
            Ticket t = e.getValue();
            if (t.state() == Ticket.State.ISSUED && now > t.validUntil()) {
                e.setValue(t.with(Ticket.State.EXPIRED));
                n++;
            }
        }
        if (n > 0) onChange.run();
        return n;
    }

    /** The journey log, newest first, only the events the filter keeps. */
    public List<JourneyEvent> log(Predicate<JourneyEvent> filter) {
        List<JourneyEvent> out = new ArrayList<>();
        for (JourneyEvent e : attempts.values()) if (filter.test(e)) out.add(e);
        Collections.reverse(out);
        return out;
    }

    /** Completed journeys only: tickets entered and then exited at the destination, oldest first. A rejected attempt never appears here. */
    public List<Ticket> completedJourneys() {
        List<Ticket> out = new ArrayList<>();
        for (Ticket t : tickets.values()) if (t.state() == Ticket.State.COMPLETED) out.add(t);
        return out;
    }

    public Collection<Ticket> tickets() {
        return List.copyOf(tickets.values());
    }

    private Outcome check(Ticket t, Holder holder, String network, long now) {
        if (t == null) return Outcome.UNKNOWN_TICKET;
        if (!t.holder().equals(holder)) return Outcome.NOT_HOLDER;
        if (!t.network().equals(network)) return Outcome.WRONG_NETWORK;
        if (t.state() == Ticket.State.EXPIRED) return Outcome.EXPIRED;
        if (t.state().consumed()) return Outcome.CONSUMED;
        if (t.state() == Ticket.State.ISSUED && now > t.validUntil()) return Outcome.EXPIRED;
        return Outcome.ACCEPTED;
    }

    private JourneyEvent record(UUID attempt, UUID ticket, Holder holder, boolean entry, long station, long now, Outcome o) {
        JourneyEvent e = new JourneyEvent(attempt, ticket, holder, entry, station, now, o);
        attempts.put(attempt, e);
        while (attempts.size() > logLimit) {
            UUID oldest = attempts.keySet().iterator().next();
            attempts.remove(oldest);
        }
        onChange.run();
        return e;
    }
}
