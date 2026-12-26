package io.github.alexpitcher.borderlink.core.board;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.board.BoardRules.Confirmed;
import io.github.alexpitcher.borderlink.core.board.BoardRules.Plat;
import io.github.alexpitcher.borderlink.core.board.BoardRules.Train;
import io.github.alexpitcher.borderlink.core.board.ConfirmedServices.Change;
import io.github.alexpitcher.borderlink.core.board.ConfirmedServices.Key;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfirmedServicesTest {

    private static final long NOW = 1_800_000_000_000L, MIN = 60_000;
    private static final Key K = new Key("minecraft/overworld", -7, 3);
    private static final Plat P = new Plat(1, "4", "Central", 9, 0, 0, 0);

    private static Train train(long in, boolean live, long late) { return new Train(1, 5, NOW + in + late, NOW + in + late + 20_000, late, live, false, "Gamma", "Line", "7", 0); }

    private static List<Confirmed> at(ConfirmedServices s, long now) { return s.at(id -> id == 1, now, 15 * MIN); }

    private static ConfirmedServices with(Change c) {
        ConfirmedServices s = new ConfirmedServices();
        s.calls(K, s.confirm(K, c, "depot:1", NOW), List.of(train(MIN, false, 0)));
        return s;
    }

    @Test
    void aHeldTrainStaysUntilItRunsIsCancelledOrIsForgotten() {
        ConfirmedServices s = with(Change.HELD);
        assertTrue(at(s, NOW + 30 * MIN).get(0).held());
        assertNull(s.confirm(K, Change.CANCELLED, "depot:1", NOW + 31 * MIN), "the same run: no second lookup, which could find the next day's");
        assertFalse(at(s, NOW + 32 * MIN).get(0).held());
        s = with(Change.HELD);
        s.confirm(K, Change.RUNNING, "depot:1", NOW);
        var back = at(s, NOW + 1000);
        assertEquals(1, BoardRules.rows(BoardStyle.UK_LED, List.of(P), List.of(), Map.of(), List.of(), back, NOW).size(), "still listed until the timetable has it again");
        var both = BoardRules.rows(BoardStyle.UK_LED, List.of(P), List.of(train(MIN, true, 45_000)), Map.of(), List.of(), back, NOW);
        assertTrue(both.size() == 1 && both.get(0).realtime() && !both.get(0).held(), "then the live prediction counts");
        assertTrue(at(s, NOW + ConfirmedServices.RETURN_MS + 1).isEmpty());
        assertTrue(at(with(Change.HELD), NOW + 61 * MIN).isEmpty());
        s = with(Change.HELD);
        s.depotChanged("depot:2");
        assertEquals(1, at(s, NOW).size());
        s.depotChanged("depot:1");
        assertTrue(at(s, NOW).isEmpty());
    }

    @Test
    void aCancelledTrainStaysAWhileAndCannotStartRunningAfterwards() {
        ConfirmedServices s = with(Change.CANCELLED);
        s.confirm(K, Change.RUNNING, "depot:1", NOW);
        s.depotChanged("depot:1");
        assertEquals(1, at(s, NOW + 10 * MIN).size());
        assertTrue(at(s, NOW + 17 * MIN).isEmpty());
        assertEquals(0, s.size(), "forgotten, not only hidden");
    }

    @Test
    void aLateAnswerNeverRevivesWhatHasEndedAndTheCacheIsBounded() {
        ConfirmedServices s = new ConfirmedServices();
        var e = s.confirm(K, Change.HELD, "depot:1", NOW);
        s.confirm(K, Change.RUNNING, "depot:1", NOW);
        s.calls(K, e, List.of(train(MIN, false, 0)));
        assertTrue(at(s, NOW + ConfirmedServices.RETURN_MS + 1).isEmpty());
        for (int i = 0; i < 1000; i++) s.confirm(new Key("d", i, 0), Change.HELD, "depot:1", NOW);
        assertEquals(ConfirmedServices.MAX, s.size());
    }

    @Test
    void theOperatorsWordReplacesOnlyThatServiceAndInventsNoTime() {
        List<Train> listed = List.of(train(MIN, false, 0), train(2 * MIN, true, 0));
        var rows = BoardRules.rows(BoardStyle.UK_LED, List.of(P), listed, Map.of(), List.of(), List.of(new Confirmed(train(MIN, false, 0), true)), NOW + 5 * MIN - 3 * MIN);
        assertEquals(2, rows.size());
        BoardRow held = rows.get(0);
        assertTrue(held.held() && !held.cancelled() && !held.realtime() && !held.delayed(1) && !held.atPlatform(NOW + MIN));
        assertEquals("4", held.platform());
        assertFalse(rows.get(1).held());
    }

    @Test
    void aFullBoardMakesRoomForRunningTrains() {
        List<Train> listed = new ArrayList<>(List.of(train(10 * MIN, true, 0)));
        var held = List.of(new Confirmed(train(MIN, false, 0), true));
        assertTrue(BoardRules.rows(BoardStyle.SNCF_PLATFORM, List.of(P), listed, Map.of(), List.of(), held, NOW + 2 * MIN).get(0).held(), "just missed: say why");
        assertFalse(BoardRules.rows(BoardStyle.SNCF_PLATFORM, List.of(P), listed, Map.of(), List.of(), held, NOW + 4 * MIN).get(0).held(), "then the next train matters more");
        assertTrue(BoardRules.rows(BoardStyle.SNCF_PLATFORM, List.of(P), List.of(), Map.of(), List.of(), held, NOW + 4 * MIN).get(0).held());
    }

    @Test
    void aHeldTrainIsAnnouncedAsDelayedWithoutMinutes() {
        BoardRow r = new BoardRow(NOW, NOW, NOW, NOW, false, false, "Gamma", "7", "Line", 0, "4", List.of("Gamma"), true);
        var c = new BoardContent(BoardContent.State.OK, "Central", "", 60_000, List.of(r));
        var line = BoardSpeech.next(BoardStyle.UK_LED, c, BoardSpeech.Settings.DEFAULT, new BoardSpeech.Station(), NOW + 1000);
        assertEquals(BoardSpeech.Kind.DELAYED, line.kind());
        assertEquals(0, line.lateMinutes());
    }
}
