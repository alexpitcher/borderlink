package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * A server-side filter plus a page window. Every field is optional. Text filters are case-insensitive substrings. The window is
 * clamped on construction so a hostile client cannot ask for the whole register in one go.
 *
 * <p>When a time bound is set, events without a known time never match (they are not guessed into a range).
 */
public record EventQuery(Set<Outcome> outcomes, Clearance clearance, long fromMillis, long toMillis, String country,
                         String player, String passport, String checkpoint, int offset, int limit) {

    public static final int MAX_LIMIT = 50;
    public static final int MAX_TEXT = 40;
    public static final long NO_BOUND = -1L;

    public EventQuery {
        outcomes = outcomes == null || outcomes.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(outcomes));
        country = clean(country);
        player = clean(player);
        passport = clean(passport);
        checkpoint = clean(checkpoint);
        offset = Math.max(0, offset);
        limit = Math.min(MAX_LIMIT, Math.max(1, limit));
    }

    private static String clean(String s) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }

    public static EventQuery all(int offset, int limit) { return new EventQuery(Set.of(), null, NO_BOUND, NO_BOUND, "", "", "", "", offset, limit); }

    public EventQuery withOutcomes(Set<Outcome> o) { return new EventQuery(o, clearance, fromMillis, toMillis, country, player, passport, checkpoint, offset, limit); }

    public EventQuery withClearance(Clearance c) { return new EventQuery(outcomes, c, fromMillis, toMillis, country, player, passport, checkpoint, offset, limit); }

    public EventQuery withWindow(int offset, int limit) { return new EventQuery(outcomes, clearance, fromMillis, toMillis, country, player, passport, checkpoint, offset, limit); }

    public EventQuery withTime(long from, long to) { return new EventQuery(outcomes, clearance, from, to, country, player, passport, checkpoint, offset, limit); }

    public EventQuery withCountry(String c) { return new EventQuery(outcomes, clearance, fromMillis, toMillis, c, player, passport, checkpoint, offset, limit); }

    public EventQuery withPlayer(String p) { return new EventQuery(outcomes, clearance, fromMillis, toMillis, country, p, passport, checkpoint, offset, limit); }

    public EventQuery withPassport(String p) { return new EventQuery(outcomes, clearance, fromMillis, toMillis, country, player, p, checkpoint, offset, limit); }

    public EventQuery withCheckpoint(String c) { return new EventQuery(outcomes, clearance, fromMillis, toMillis, country, player, passport, c, offset, limit); }

    public boolean matches(BorderEvent e) {
        if (!outcomes.isEmpty() && !outcomes.contains(e.outcome())) return false;
        if (clearance != null && (!e.directionKnown() || e.clearance() != clearance)) return false;
        if (fromMillis != NO_BOUND && (!e.hasTime() || e.epochMillisUtc() < fromMillis)) return false;
        if (toMillis != NO_BOUND && (!e.hasTime() || e.epochMillisUtc() > toMillis)) return false;
        if (!country.isEmpty() && !(e.authorityCountryId().equals(country) || e.fromCountryId().equals(country)
                || e.toCountryId().equals(country) || e.passportCountryId().equals(country))) return false;
        if (!player.isEmpty() && !has(e.playerName(), player) && !e.playerId().toString().startsWith(player.toLowerCase(Locale.ROOT))) return false;
        if (!passport.isEmpty() && !has(e.passportSerial(), passport) && !(e.passportId() != null && e.passportId().toString().startsWith(passport.toLowerCase(Locale.ROOT)))) return false;
        if (!checkpoint.isEmpty() && !e.checkpointId().equals(checkpoint) && !has(e.checkpointName(), checkpoint)) return false;
        return true;
    }

    private static boolean has(String hay, String needle) { return hay.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)); }
}
