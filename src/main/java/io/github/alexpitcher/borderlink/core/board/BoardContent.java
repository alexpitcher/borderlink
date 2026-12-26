package io.github.alexpitcher.borderlink.core.board;

import java.util.List;

/** Everything a board shows, as synchronised to clients. {@code delayMs} is the server's threshold for calling a train delayed. */
public record BoardContent(State state, String station, String platform, long delayMs, List<BoardRow> rows) {

    /** NO_LIVE_DATA: no timetable source, or it has not answered for too long. */
    public enum State { WAITING, NO_STATION, NO_LIVE_DATA, OK }

    public static final BoardContent WAITING = new BoardContent(State.WAITING, "", "", 0, List.of());

    public BoardContent {
        station = station == null ? "" : station;
        platform = platform == null ? "" : platform;
        rows = List.copyOf(rows);
    }

    public static BoardContent of(State state) { return new BoardContent(state, "", "", 0, List.of()); }
}
