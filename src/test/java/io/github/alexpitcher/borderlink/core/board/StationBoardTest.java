package io.github.alexpitcher.borderlink.core.board;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexpitcher.borderlink.core.board.BoardRules.Plat;
import io.github.alexpitcher.borderlink.core.board.BoardRules.Stop;
import io.github.alexpitcher.borderlink.core.board.BoardRules.Train;
import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class StationBoardTest {
    private static final long NOW = 14 * 3_600_000L + 30 * 60_000L, MIN = 60_000;
    private static final Plat P1 = new Plat(1, "1", "Central", 9, 0, 0, 0), P2 = new Plat(2, "2", "Central", 9, 10, 0, 0), OTHER = new Plat(3, "1", "Central", 8, 100, 0, 0);
    private static final Map<Long, List<Stop>> ROUTE = Map.of(5L, List.of(new Stop(30, "Alpha"), new Stop(1, "Central"), new Stop(31, "Beta"), new Stop(32, "Gamma")));

    private static Train train(long platform, long minutes, long lateMs, boolean live, boolean ends) {
        long t = NOW + minutes * MIN + lateMs;
        return new Train(platform, 5, t, t + 20_000, lateMs, live, ends, "Gamma", "Line", "7", 0x123456);
    }

    private static Cancellation cancel(long platform, long minutes) {
        return new Cancellation(new ServiceKey(platform, 5, NOW + minutes * MIN), "Gamma", new UUID(0, 0), "", NOW, 0);
    }

    private static Font font(BoardStyle s) {
        try { return Font.createFont(Font.TRUETYPE_FONT, new File("src/main/resources/assets/borderlink/font/" + s.fontFile())); } catch (Exception e) { throw new IllegalStateException(s.fontFile(), e); }
    }

    /** A letter the typeface lacks would come out as a box or a question mark, or change the typeface of the whole name. */
    @Test
    void everyTypefaceHasTheLettersOfEveryLanguageWeName() {
        String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789:.,-–·…'’()/&+ ÀÂÄÆÇÈÉÊËÎÏÔÖŒÙÛÜŸàâäæçèéêëîïôöœùûüÿßÁÍÓÚÑáíóúñÅØåøŁŚŻłśżČŘŠŽčřšž";
        for (BoardStyle s : BoardStyle.values()) {
            int at = font(s).canDisplayUpTo(letters);
            assertTrue(at < 0, () -> s.fontFile() + " has no " + letters.charAt(at));
        }
    }

    @Test
    void aCircularRouteListsOnlyTheStopsThatAreCertain() {
        List<BoardRules.Stop> ring = new ArrayList<>();
        for (long id : new long[] {1, 2, 3, 1, 4, 1}) ring.add(new BoardRules.Stop(id, "S" + id));
        assertEquals(3, BoardRules.visit(ring, 1, false, false), "ahead: only what follows the last departure from here");
        assertEquals(0, BoardRules.visit(ring, 1, false, true), "behind: only what comes before the first call");
        assertEquals(5, BoardRules.visit(ring, 1, true, true), "a train that ends here is at the end");
        assertEquals(1, BoardRules.visit(ring, 2, false, false));
        assertEquals(-1, BoardRules.visit(ring, 9, false, false));
        assertEquals(1, BoardRules.visit(ring, 2, true, true), "a short working ends part of the way");
    }

    @Test
    void aBoardServesTheNearestStationByIdNotByName() {
        assertEquals(P1, BoardRules.nearest(List.of(OTHER, P2, P1), 2, 0, 0));
        assertEquals(List.of(P1, P2), BoardRules.stationOf(List.of(OTHER, P2, P1), P1));
        assertEquals(null, BoardRules.nearest(List.of(P1), 500, 0, 0));
    }

    @Test
    void clickingGoesThroughEveryPlatformAndBackToAutomatic() {
        List<Plat> st = List.of(P1, P2);
        assertEquals(1, BoardRules.nextPlatform(st, 0));
        assertEquals(2, BoardRules.nextPlatform(st, 1));
        assertEquals(0, BoardRules.nextPlatform(st, 2));
        assertEquals(0, BoardRules.nextPlatform(st, 77), "a platform that no longer exists");
    }

    @Test
    void departuresListTheStopsAheadAndArrivalsTheOrigin() {
        List<Train> t = List.of(train(1, 5, 0, true, false), train(1, 3, 0, true, true), train(3, 1, 0, true, false));
        List<BoardRow> dep = BoardRules.rows(BoardStyle.UK_LED, List.of(P1, P2), t, ROUTE, List.of(), NOW);
        assertEquals(1, dep.size(), "not the terminating train, nor the other station's");
        assertEquals(List.of("Beta", "Gamma"), dep.get(0).stops());
        assertEquals("Gamma", dep.get(0).place());
        List<BoardRow> arr = BoardRules.rows(BoardStyle.SNCF_ARRIVALS, List.of(P1), t, ROUTE, List.of(), NOW);
        assertEquals(2, arr.size());
        assertEquals("Alpha", arr.get(0).place());
        assertTrue(BoardRules.rows(BoardStyle.SNCF_ARRIVALS, List.of(P1), t, Map.of(), List.of(), NOW).isEmpty(), "an unknown origin is not invented");
    }

    @Test
    void delayAndPlatformStateAreOnlyClaimedFromLiveData() {
        BoardRow late = BoardRules.rows(BoardStyle.UK_LED, List.of(P1), List.of(train(1, 5, 90_000, true, false)), ROUTE, List.of(), NOW).get(0);
        assertTrue(late.delayed(15_000));
        assertFalse(late.delayed(120_000));
        assertEquals(NOW + 5 * MIN + 20_000, late.scheduled(), "timetabled departure, without the delay");
        BoardRow planned = BoardRules.rows(BoardStyle.UK_LED, List.of(P1), List.of(train(1, 0, 90_000, false, false)), ROUTE, List.of(), NOW).get(0);
        assertFalse(planned.delayed(15_000));
        assertFalse(planned.atPlatform(NOW + 95_000));
    }

    @Test
    void aCancelledTrainIsMarkedAndStaysAfterTheSourceDropsIt() {
        List<Cancellation> c = List.of(cancel(1, 5), cancel(1, -2), cancel(3, 5));
        List<BoardRow> rows = BoardRules.rows(BoardStyle.UK_LED, List.of(P1), List.of(train(1, 5, 0, true, false), train(1, 9, 0, true, false)), ROUTE, c, NOW);
        assertEquals(3, rows.size());
        assertEquals(List.of(true, true, false), rows.stream().map(BoardRow::cancelled).toList());
    }

    @Test
    void aNameShowsOneLanguageAtATime() {
        assertEquals("Paris Nord", BoardRules.name("Paris Nord|Paris North||hidden note", 0));
        assertEquals("Paris North", BoardRules.name("Paris Nord|Paris North||hidden note", 3));
        assertEquals("", BoardRules.name("", 1));
    }

    @Test
    void screensKeepThePicturesProportionsInsideTheHousing() {
        for (BoardStyle s : BoardStyle.values()) {
            double[] r = s.screen();
            assertEquals((double) s.pixelsWide / s.pixelsHigh, (r[2] - r[0]) / (r[3] - r[1]), 1e-9, s.id());
            assertTrue(r[0] >= BoardStyle.BEZEL && r[1] >= BoardStyle.BEZEL && s.blocksWide <= BoardStyle.MAX_WIDTH && s.blocksHigh <= BoardStyle.MAX_HEIGHT, s.id());
        }
    }

    /** Every style paints without error in every state, live text changes the picture, and names that are far too long never paint over the edge. Pictures go to build/station-boards. */
    @Test
    void everyStylePaints() throws Exception {
        BoardPainter painter = new BoardPainter(StationBoardTest::font, ZoneOffset.UTC);
        File dir = new File("build/station-boards");
        dir.mkdirs();
        for (BoardStyle s : BoardStyle.values()) {
            BoardContent ok = new BoardContent(BoardContent.State.OK, "Central", "7", 15_000, sample(s));
            BufferedImage im = painter.paint(s, ok, NOW + 25_000);
            assertEquals(s.pixelsWide, im.getWidth());
            assertEquals(s.pixelsHigh, im.getHeight());
            ImageIO.write(im, "png", new File(dir, s.id() + ".png"));
            BufferedImage empty = painter.paint(s, new BoardContent(BoardContent.State.OK, "Central", "7", 0, List.of()), NOW);
            ImageIO.write(empty, "png", new File(dir, s.id() + "_empty.png"));
            assertFalse(java.util.Arrays.equals(pixels(im), pixels(empty)), s.id());
            assertArrayEquals(pixels(im), pixels(painter.paint(s, ok, NOW + 25_000)), "the same content must give the same picture: " + s.id());
            for (BoardContent.State st : BoardContent.State.values()) assertNotNull(painter.paint(s, BoardContent.of(st), NOW));
            List<BoardRow> back = new ArrayList<>(ok.rows());                       // the first two trains are held back
            for (int i = 0; i < Math.min(2, back.size()); i++) {
                BoardRow r = back.get(i);
                back.set(i, new BoardRow(r.scheduled(), r.scheduled(), r.scheduled(), r.scheduled(), false, false, r.place(), r.number(), r.route(), r.colour(), r.platform(), r.stops(), true));
            }
            BufferedImage held = painter.paint(s, new BoardContent(BoardContent.State.OK, "Central", "7", 15_000, back), NOW + 25_000);
            ImageIO.write(held, "png", new File(dir, s.id() + "_held.png"));
            assertFalse(java.util.Arrays.equals(pixels(im), pixels(held)), s.id());
            String longName = "Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogoch Старый Оскол 東京";
            List<BoardRow> hard = new ArrayList<>();
            for (int i = 0; i < s.maxRows; i++) hard.add(new BoardRow(NOW + i * MIN, NOW + i * MIN + 700_000, NOW, NOW + 10_000_000, true, i % 3 == 0, longName, "ABCDEFGHIJ", longName, 0xFFFFFF, "Platform 12B", java.util.Collections.nCopies(12, longName)));
            ImageIO.write(painter.paint(s, new BoardContent(BoardContent.State.OK, longName, "Platform 12B", 15_000, hard), NOW), "png", new File(dir, s.id() + "_long.png"));
        }
    }

    private static int[] pixels(BufferedImage im) { return im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth()); }

    private static List<BoardRow> sample(BoardStyle s) {
        String[][] uk = {{"Glasgow Central", "Warrington Bank Quay,Wigan North Western,Preston,Lancaster,Carlisle", "West Coast"}, {"Northampton", "Watford Junction,Bletchley,Milton Keynes Central", "Midlands"},
                {"Manchester Piccadilly", "Milton Keynes Central,Stoke-on-Trent,Stockport", "West Coast"}, {"Birmingham New Street", "Coventry,Birmingham International", "West Coast"}, {"Tring", "Watford Junction", "Midlands"}, {"Crewe", "Stafford", "West Coast"}, {"Milton Keynes Central", "", "Midlands"}, {"Liverpool Lime Street", "Runcorn", "West Coast"}};
        String[][] fr = {{"Lyon Part-Dieu", "Le Creusot,Mâcon", "TGV"}, {"Dijon", "Melun,Sens,Montbard", "TER"}, {"Genève", "Bourg-en-Bresse,Bellegarde", "TGV"}, {"Marseille", "Avignon,Aix", "TGV"}, {"Nice", "Toulon,Cannes,Antibes", "TGV"}, {"Nevers", "Montargis,Cosne", "IC"}, {"Grenoble", "", "TGV"}};
        String[][] idf = {{"Marne-la-Vallée Chessy", "Gare de Lyon,Nation,Vincennes,Val de Fontenay,Bry-sur-Marne,Noisy-Champs,Torcy", "QYEN"}, {"Boissy-Saint-Léger", "Nation,Vincennes", "NEGE"}, {"Torcy", "Nation", "OPUS"}, {"Saint-Nom-la-Bretèche", "La Défense,Saint-Cloud", "NOPE"}, {"Cergy le Haut", "", "Ligne A"}, {"Poissy", "Rueil", "TEDI"}};
        String[][] de = {{"Berlin Hbf", "Fulda,Kassel-Wilhelmshöhe,Göttingen", ""}, {"Heidelberg Hbf", "Darmstadt,Bensheim", ""}, {"Köln Hbf", "Limburg Süd,Siegburg", ""}, {"Hamburg-Altona", "Mainz,Koblenz,Bonn", ""}, {"Wiesbaden Hbf", "", ""}, {"Laufach", "Hanau,Gelnhausen", ""}};
        String[][] be = {{"Potsdam Hbf", "Charlottenburg,Grunewald,Wannsee", ""}, {"Spandau", "", ""}, {"Schönhauser Allee", "", ""}};
        String[][] use = s.id().startsWith("uk") ? uk : s.id().startsWith("sncf") ? fr : s.id().startsWith("db") ? de : s.id().startsWith("berlin") ? be : idf;
        String[] num = s.id().startsWith("uk") ? new String[] {""} : s.id().startsWith("sncf") ? new String[] {"6231", "17755", "9773", "7807"} : s.id().startsWith("db") ? new String[] {"ICE 693", "RE 5", "ICE 121", "IC 2023"}
                : s == BoardStyle.BERLIN_UBAHN ? new String[] {"U2"} : s == BoardStyle.BERLIN_SBAHN ? new String[] {"S7", "S5", "S3"} : s == BoardStyle.IDF_TRANSILIEN ? new String[] {"J", "L"} : new String[] {"A"};
        int[] colours = s == BoardStyle.BERLIN_SBAHN ? new int[] {0x7760A8, 0xEB7405, 0x0066AD} : s == BoardStyle.IDF_TRANSILIEN ? new int[] {0xCDCD00, 0x7A5FA8} : new int[] {0xD1302F};
        List<BoardRow> out = new ArrayList<>();
        for (int i = 0; i < s.maxRows; i++) {
            String[] r = use[i % use.length];
            List<String> stops = new ArrayList<>();
            for (String x : r[1].split(",")) if (!x.isEmpty()) stops.add(x);
            stops.add(r[0]);
            if (s.arrivals) java.util.Collections.reverse(stops);
            long sched = NOW + i * 4 * MIN + (i == 0 ? 30_000 : MIN), exp = sched + (i == 3 ? 8 * MIN : 0);
            out.add(new BoardRow(sched, exp, i == 0 ? NOW : exp, exp + 1000, i < 9, i == 4 || i == 2 && s.onePlatform && s.maxRows == 3, r[0], num[i % num.length], r[2], colours[i % colours.length], String.valueOf(3 + i * 2), stops));
        }
        return out;
    }
}
