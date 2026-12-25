package io.github.alexpitcher.borderlink.core.board;

import java.util.List;

/**
 * One train on a board. Every time is on the timetable source's clock. {@code place} is the destination, or on an arrivals board the origin; {@code stops} are
 * the stations it calls at after this one (last = destination), or on an arrivals board those it has called at (first = origin). Only what the source
 * reports: nothing here is invented when it is missing. {@code held}: the operator is keeping it back and nobody knows until when, so it has no expected time.
 */
public record BoardRow(long scheduled, long expected, long arrival, long departure, boolean realtime, boolean cancelled,
                       String place, String number, String route, int colour, String platform, List<String> stops, boolean held) {

    public static final long GET_READY_MS = 120_000;

    public BoardRow(long scheduled, long expected, long arrival, long departure, boolean realtime, boolean cancelled,
                    String place, String number, String route, int colour, String platform, List<String> stops) {
        this(scheduled, expected, arrival, departure, realtime, cancelled, place, number, route, colour, platform, stops, false);
    }

    public BoardRow {
        place = place == null ? "" : place;
        number = number == null ? "" : number;
        route = route == null ? "" : route;
        platform = platform == null ? "" : platform;
        stops = List.copyOf(stops);
    }

    /** Claimed only from a live prediction at least {@code thresholdMs} later than the timetable. */
    public boolean delayed(long thresholdMs) { return !cancelled && realtime && expected - scheduled >= Math.max(1, thresholdMs); }

    public boolean atPlatform(long now) { return !cancelled && realtime && arrival <= now && now < departure; }

    public boolean soon(long now) { return !cancelled && realtime && expected - now <= GET_READY_MS; }

    public long due() { return realtime ? expected : scheduled; }

    public int minutes(long now) { return (int) Math.max(0, Math.ceil((due() - now) / 60_000.0)); }

    /** A train that has gone is no longer listed; a cancelled or held one stays as long as the server keeps it. */
    public boolean listed(long now) { return cancelled || held || departure > now; }
}
