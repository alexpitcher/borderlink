package io.github.alexpitcher.borderlink.core.board;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech.Kind;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech.Line;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech.Settings;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech.Station;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BoardSpeechTest {
    private static final long NOW = 14 * 3_600_000L + 30 * 60_000L, S = 1000, MIN = 60_000;

    private static BoardRow row(long in, long lateMs, boolean live, boolean cancelled) {
        long sched = NOW + in, exp = sched + lateMs;
        return new BoardRow(sched, exp, exp, exp + 20 * S, live, cancelled, "Lyon Part-Dieu|Lyon", "6231", "", 0, "Voie 4", List.of("Lyon Part-Dieu|Lyon"));
    }

    private static BoardContent content(BoardRow... rows) { return new BoardContent(BoardContent.State.OK, "Paris", "4", 15_000, List.of(rows)); }

    private static Line say(BoardContent c, Settings s, Station st, long now) { return BoardSpeech.next(BoardStyle.SNCF_PLATFORM, c, s, st, now); }

    @Test
    void theNextTrainIsAnnouncedOnceThenAgainWhenItStands() {
        Station st = new Station();
        BoardContent c = content(row(60 * S, 0, true, false));
        assertEquals(Kind.NEXT_TRAIN, say(c, Settings.DEFAULT, st, NOW).kind());
        assertNull(say(c, Settings.DEFAULT, st, NOW + S), "still speaking");
        assertNull(say(c, Settings.DEFAULT, st, NOW + 30 * S), "said already");
        assertNull(say(content(row(63 * S, 0, true, false)), Settings.DEFAULT, st, NOW + 31 * S), "the same train, its time moved by seconds");
        assertEquals(Kind.AT_PLATFORM, say(c, Settings.DEFAULT, st, NOW + 65 * S).kind());
    }

    @Test
    void nothingIsClaimedWithoutLiveDataOrAStation() {
        assertNull(say(content(row(60 * S, 0, false, false)), Settings.DEFAULT, new Station(), NOW));
        for (BoardContent.State s : BoardContent.State.values()) if (s != BoardContent.State.OK) assertNull(say(BoardContent.of(s), Settings.DEFAULT, new Station(), NOW), s.name());
    }

    @Test
    void delaysAndCancellationsAreAnnouncedAhead() {
        Line late = say(content(row(3 * MIN, 5 * MIN, true, false)), Settings.DEFAULT, new Station(), NOW);
        assertEquals(Kind.DELAYED, late.kind());
        assertEquals(5, late.lateMinutes());
        assertEquals(Kind.CANCELLED, say(content(row(3 * MIN, 0, false, true)), Settings.DEFAULT, new Station(), NOW).kind());
        assertNull(say(content(row(40 * MIN, 0, false, true)), Settings.DEFAULT, new Station(), NOW), "too far ahead");
    }

    @Test
    void anEmptyPlatformSaysSoNowAndThen() {
        Station st = new Station();
        Settings five = Settings.DEFAULT;
        assertEquals(Kind.NO_TRAINS, say(content(), five, st, NOW).kind());
        assertNull(say(content(), five, st, NOW + 4 * MIN));
        assertEquals(Kind.NO_TRAINS, say(content(), five, st, NOW + 5 * MIN).kind());
        assertNull(BoardSpeech.next(BoardStyle.SNCF_DEPARTURES, content(), five, new Station(), NOW), "a whole station's board does not speak for one platform");
    }

    @Test
    void whatIsSwitchedOffIsNotSaid() {
        BoardContent c = content(row(60 * S, 0, true, false));
        assertNull(say(c, new Settings(false, EnumSet.allOf(Kind.class), 100, 5), new Station(), NOW));
        assertNull(say(c, new Settings(true, EnumSet.allOf(Kind.class), 0, 5), new Station(), NOW));
        assertNull(say(c, new Settings(true, EnumSet.of(Kind.DELAYED), 100, 5), new Station(), NOW));
        assertNull(say(content(), new Settings(true, EnumSet.of(Kind.NEXT_TRAIN), 100, 5), new Station(), NOW));
    }

    @Test
    void twoBoardsOfOneStationNeverRepeatEachOther() {
        Station st = new Station();
        BoardContent c = content(row(60 * S, 0, true, false));
        assertNotNull(say(c, Settings.DEFAULT, st, NOW));
        assertNull(BoardSpeech.next(BoardStyle.SNCF_DEPARTURES, c, Settings.DEFAULT, st, NOW + 20 * S));
        assertNotNull(BoardSpeech.next(BoardStyle.UK_LED, c, Settings.DEFAULT, st, NOW + 20 * S), "another language is another announcement");
    }

    @Test
    void boardsWhoseClocksDifferSlightlyStillTakeTurns() {
        Station st = new Station();
        BoardContent c = content(row(60 * S, 0, true, false));
        assertNotNull(BoardSpeech.next(BoardStyle.UK_LED, c, Settings.DEFAULT, st, NOW));
        assertNull(BoardSpeech.next(BoardStyle.DB_DEPARTURES, c, Settings.DEFAULT, st, NOW - 3), "it must wait for the English one to finish");
        assertNotNull(BoardSpeech.next(BoardStyle.DB_DEPARTURES, c, Settings.DEFAULT, st, NOW + 15 * S));
    }

    @Test
    void anArrivalsBoardDoesNotRepeatTheDeparturesBoard() {
        Station st = new Station();
        assertNotNull(BoardSpeech.next(BoardStyle.SNCF_DEPARTURES, content(row(60 * S, 0, true, false)), Settings.DEFAULT, st, NOW));
        BoardRow r = row(50 * S, 0, true, false);
        BoardRow arriving = new BoardRow(r.scheduled(), r.expected(), r.arrival(), r.departure(), true, false, "Nice", "6231", "", 0, "Voie 4", List.of("Nice"));
        assertNull(BoardSpeech.next(BoardStyle.SNCF_ARRIVALS, content(arriving), Settings.DEFAULT, st, NOW + 15 * S));
    }

    private static Map<String, String> phrases(String l) throws Exception {
        return new Gson().fromJson(Files.readString(Path.of("src/main/resources/assets/borderlink/pa/" + l + ".json")), new TypeToken<Map<String, String>>() {}.getType());
    }

    @Test
    void captionsReadWellInEveryLanguage() throws Exception {
        long t = 14 * 3_600_000L + 36 * MIN;
        String[][] want = {
                {"en", "The next train to arrive at platform 4 will be the 14:36 service to Lyon.", "There are currently no departures from platform 4.", "We are sorry to announce that the 14:36 service to Lyon is delayed. (about 5 min)"},
                {"fr", "Le prochain train à entrer en gare, voie 4 est le train de 14:36 à destination de Lyon.", "Il n'y a actuellement aucun départ, voie 4.", "Votre attention, s'il vous plaît. Le train de 14:36 à destination de Lyon est retardé. (5 min)"},
                {"de", "Nächster Zug auf Gleis 4. Planmäßige Abfahrt 14:36 nach Lyon.", "Zurzeit gibt es keine Abfahrten von Gleis 4.", "Information zum Zug um 14:36 nach Lyon. Dieser Zug verspätet sich. (etwa 5 min)"}};
        for (String[] w : want) {
            var p = phrases(w[0]);
            assertEquals(w[1], BoardPhrases.caption(new Line(Kind.NEXT_TRAIN, w[0], "Platform 4", "Lyon|Lyons", false, t, 0), p, ZoneOffset.UTC));
            assertEquals(w[2], BoardPhrases.caption(new Line(Kind.NO_TRAINS, w[0], "4", "", false, 0, 0), p, ZoneOffset.UTC));
            assertEquals(w[3], BoardPhrases.caption(new Line(Kind.DELAYED, w[0], "4", "Lyon", false, t, 5), p, ZoneOffset.UTC));
        }
    }

    @Test
    void recordingsAreChosenInOrderAndUnknownNamesAreLeftToTheCaption() {
        long t = 14 * 3_600_000L + 5 * MIN;
        Line l = new Line(Kind.NEXT_TRAIN, "en", "12B", "Köln Hbf|Cologne", false, t, 0);
        assertEquals(List.of("next_a", "n12", "letter_b", "next_b", "h14", "m5"), BoardPhrases.clips(l, c -> !c.startsWith("place_"), ZoneOffset.UTC));
        assertEquals(List.of("next_a", "n12", "letter_b", "next_b", "h14", "m5", "to", "place_cologne"), BoardPhrases.clips(l, c -> !c.startsWith("place_") || c.equals("place_cologne"), ZoneOffset.UTC));
        assertTrue(BoardPhrases.clips(new Line(Kind.NO_TRAINS, "en", "Kiss and ride", "", false, 0, 0), c -> true, ZoneOffset.UTC).isEmpty());
        assertTrue(BoardPhrases.clips(l, Set.of("next_a")::contains, ZoneOffset.UTC).isEmpty(), "never half a sentence");
        assertEquals("koln_hbf", BoardPhrases.slug("Köln Hbf"));
    }
}
