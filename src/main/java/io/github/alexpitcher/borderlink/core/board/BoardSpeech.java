package io.github.alexpitcher.borderlink.core.board;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What a board says and when. Decided on the server from the rows the board shows, so it never announces a train the board does not list. */
public final class BoardSpeech {

    public enum Kind {
        /** The next train, about a minute before it arrives. */
        NEXT_TRAIN,
        /** The train standing at the platform. */
        AT_PLATFORM, DELAYED, CANCELLED,
        /** Now and then, while a single-platform board has nothing to list. */
        NO_TRAINS
    }

    /** What an installer has chosen for one board. {@code quietMinutes} is the pause between two NO_TRAINS announcements. */
    public record Settings(boolean on, Set<Kind> kinds, int volume, int quietMinutes) {
        public static final Settings DEFAULT = new Settings(true, EnumSet.allOf(Kind.class), 100, 5);

        public Settings {
            kinds = Set.copyOf(kinds);
            volume = Math.max(0, Math.min(100, volume));
            quietMinutes = Math.max(1, Math.min(60, quietMinutes));
        }

        public boolean says(Kind k) { return on && volume > 0 && kinds.contains(k); }
    }

    /** One announcement: {@code place} is where the train goes to, or with {@code from} where it comes from; {@code lateMinutes} 0 when under a minute. */
    public record Line(Kind kind, String language, String platform, String place, boolean from, long scheduled, int lateMinutes) {}

    public static final long NEXT_MS = 75_000, NEXT_LEAST_MS = 10_000, SPEAK_AHEAD_MS = 15 * 60_000;
    /** A held or cancelled train is still announced this long after its time (the operator's confirmation comes when it should have left its depot). */
    static final long JUST_MS = 5 * 60_000;
    /** About how long one announcement takes; boards of one station wait for each other. */
    static final long TURN_MS = 14_000;
    private static final long REMEMBER_MS = 60 * 60_000;

    /** One announcement already made: everything that names it but the timetable time, which drifts by a few seconds between answers. */
    private record Said(Kind kind, String language, boolean from, String platform, String place, long scheduled) {}

    /** What a station has already said, shared by all its boards so that two boards never talk over or repeat each other. */
    public static final class Station {
        private final Map<Said, Long> said = new HashMap<>();
        private long busyUntil, touched;

        public long touched() { return touched; }
    }

    private BoardSpeech() {}

    /** The next thing to say, or null. Marks it as said. */
    public static Line next(BoardStyle style, BoardContent c, Settings s, Station st, long now) {
        st.touched = now;
        if (now < st.busyUntil - TURN_MS - 60_000) st.busyUntil = 0;               // the source's clock went back (two boards' clocks may differ a little)
        if (!s.on() || c.state() != BoardContent.State.OK || now < st.busyUntil) return null;
        st.said.values().removeIf(t -> now - t > REMEMBER_MS || t > now + REMEMBER_MS);
        List<BoardRow> rows = c.rows().stream().filter(r -> r.listed(now)).toList();
        for (Kind k : new Kind[] {Kind.AT_PLATFORM, Kind.NEXT_TRAIN, Kind.CANCELLED, Kind.DELAYED}) {
            if (!s.says(k)) continue;
            for (BoardRow r : rows) {
                if (!due(k, r, c, now) || !say(st, new Said(k, style.language(), style.arrivals, r.platform(), r.place(), r.scheduled()), now)) continue;
                int late = k == Kind.DELAYED && !r.held() ? (int) Math.round((r.expected() - r.scheduled()) / 60_000.0) : 0;
                return new Line(k, style.language(), r.platform(), r.place(), style.arrivals, r.scheduled(), late);
            }
        }
        if (rows.isEmpty() && style.onePlatform && s.says(Kind.NO_TRAINS)) {
            Said key = new Said(Kind.NO_TRAINS, style.language(), false, c.platform(), "", 0);
            Long last = st.said.get(key);
            if (last == null || now - last >= s.quietMinutes() * 60_000L) {
                st.said.put(key, now);
                st.busyUntil = now + TURN_MS;
                return new Line(Kind.NO_TRAINS, style.language(), c.platform(), "", false, 0, 0);
            }
        }
        return null;
    }

    private static boolean due(Kind k, BoardRow r, BoardContent c, long now) {
        return switch (k) {
            case AT_PLATFORM -> r.atPlatform(now);
            case NEXT_TRAIN -> !r.cancelled() && r.realtime() && r.arrival() - now <= NEXT_MS && r.arrival() - now >= NEXT_LEAST_MS;
            case CANCELLED -> r.cancelled() && r.scheduled() > now - JUST_MS && r.scheduled() - now <= SPEAK_AHEAD_MS;
            case DELAYED -> r.held() ? r.scheduled() > now - JUST_MS && r.scheduled() - now <= SPEAK_AHEAD_MS : r.delayed(c.delayMs()) && !r.atPlatform(now) && r.expected() - now > NEXT_MS && r.expected() - now <= SPEAK_AHEAD_MS;
            case NO_TRAINS -> false;
        };
    }

    private static boolean say(Station st, Said s, long now) {
        for (Said o : st.said.keySet()) {
            if (o.kind != s.kind || !o.language.equals(s.language) || !o.platform.equals(s.platform)) continue;
            long apart = Math.abs(o.scheduled - s.scheduled);
            // the same train on an arrivals and on a departures board: other end of the line, and its arrival instead of its departure time
            if (o.from == s.from ? o.place.equals(s.place) && apart < 20_000 : apart < 60_000) return false;
        }
        st.said.put(s, now);
        st.busyUntil = now + TURN_MS;
        return true;
    }
}
