package io.github.alexpitcher.borderlink;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.client.OverheadFace;
import io.github.alexpitcher.borderlink.client.OverheadGeometry;
import io.github.alexpitcher.borderlink.core.gate.OverheadLink;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The overhead sign's design contract: contrast, one type size for every state, language policy, and the two-block placement rule. */
class OverheadFaceTest {

    private static Map<String, String> lang(String code) throws Exception {
        try (var in = OverheadFaceTest.class.getResourceAsStream("/assets/borderlink/lang/" + code + ".json")) {
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> m = new java.util.HashMap<>();
            o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
            return m;
        }
    }

    @Test
    void glyphOnTileAndTextOnPanelMeetWcagAa() {
        for (OverheadState s : OverheadState.values()) {
            OverheadFace.Tile t = OverheadFace.tile(s);
            assertTrue(OverheadFace.contrast(t.glyph(), t.tile()) >= 4.5, s + " glyph/tile contrast " + OverheadFace.contrast(t.glyph(), t.tile()));
        }
        for (int panel : new int[] {OverheadFace.NAVY, OverheadFace.FRENCH, OverheadFace.GERMAN, OverheadFace.GB_PANEL, OverheadFace.AT_PANEL, OverheadFace.BE_PANEL, OverheadFace.IE_PANEL, OverheadFace.LU_PANEL, OverheadFace.RU_PANEL}) {
            assertTrue(OverheadFace.contrast(OverheadFace.PRIMARY_TEXT, panel) >= 7.0);
            assertTrue(OverheadFace.contrast(OverheadFace.SECONDARY_TEXT, panel) >= 7.0, "secondary " + OverheadFace.contrast(OverheadFace.SECONDARY_TEXT, panel));
        }
    }

    @Test
    void statusColoursKeepTheirMeaning() {
        // green stays green, red stays red, amber stays amber (hue families), whatever contrast tuning does
        int g = OverheadFace.tile(OverheadState.AVAILABLE).tile(), r = OverheadFace.tile(OverheadState.CLOSED).tile(), a = OverheadFace.tile(OverheadState.IN_USE).tile();
        assertTrue((g >> 8 & 255) > (g >> 16 & 255) * 1.5 && (g >> 8 & 255) > (g & 255) * 1.5, "green");
        assertTrue((r >> 16 & 255) > (r >> 8 & 255) * 3 && (r >> 16 & 255) > (r & 255) * 3, "red");
        assertTrue((a >> 16 & 255) > 200 && (a >> 8 & 255) > 140 && (a & 255) < 80, "amber");
        assertEquals(OverheadFace.tile(OverheadState.UNLINKED), OverheadFace.tile(OverheadState.AMBIGUOUS));
        assertNotEquals(OverheadFace.tile(OverheadState.UNLINKED).tile(), OverheadFace.tile(OverheadState.CLOSED).tile());
    }

    @Test
    void panelFollowsTheCountryFamily() {
        assertEquals(OverheadFace.FRENCH, OverheadFace.panel("fr"));
        assertEquals(OverheadFace.GERMAN, OverheadFace.panel("DE"));
        assertEquals(OverheadFace.NAVY, OverheadFace.panel(null));
        assertEquals(OverheadFace.GB_PANEL, OverheadFace.panel("GB"));
        // the bundled presets use alpha-3 codes; they must reach the same palette as alpha-2 (a silent mismatch once left every preset neutral)
        assertEquals(OverheadFace.FRENCH, OverheadFace.panel("FRA"));
        assertEquals(OverheadFace.GERMAN, OverheadFace.panel("DEU"));
        assertEquals(OverheadFace.GB_PANEL, OverheadFace.panel("GBR"));
        assertEquals(OverheadFace.AT_PANEL, OverheadFace.panel("AUT"));
        assertEquals(OverheadFace.BE_PANEL, OverheadFace.panel("BEL"));
        assertEquals(OverheadFace.IE_PANEL, OverheadFace.panel("IRL"));
        assertEquals(OverheadFace.LU_PANEL, OverheadFace.panel("LUX"));
        assertEquals(OverheadFace.RU_PANEL, OverheadFace.panel("RUS"));
        assertEquals(OverheadFace.NAVY, OverheadFace.panel("XXX"));
    }

    private static Font barlow() throws Exception {
        try (var in = OverheadFaceTest.class.getResourceAsStream("/assets/borderlink/font/barlow_semibold.ttf")) {
            return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(11F);
        }
    }

    @Test
    void oneTypeSizePerSignAndEveryWordFitsEveryLanguageCombination() throws Exception {
        Font f = barlow();
        FontRenderContext ctx = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        java.util.function.Function<String, Float> width = s -> (float) f.getStringBounds(s, ctx).getWidth();
        float W = OverheadGeometry.WIDTH_PX, H = OverheadGeometry.HEIGHT_PX, lw = OverheadFace.labelWidth(W, H);
        List<List<String>> combos = List.of(List.of("fr_fr", "en_us"), List.of("de_de", "en_us"), List.of("en_us"), List.of("fr_fr", "en_us", "de_de"), List.of("en_us", "fr_fr"));
        for (List<String> langs : combos) {
            List<String> primary = OverheadFace.words(k -> { try { return lang(langs.get(0)).get(k); } catch (Exception e) { throw new RuntimeException(e); } });
            List<String> secondary = new java.util.ArrayList<>();
            for (int i = 1; i < langs.size(); i++) { String code = langs.get(i); secondary.addAll(OverheadFace.words(k -> { try { return lang(code).get(k); } catch (Exception e) { throw new RuntimeException(e); } })); }
            OverheadFace.Sizes sz = OverheadFace.sizes(width, primary, secondary, lw, H);
            assertTrue(sz.primary() > 1.6F, langs + " primary scale " + sz.primary());
            for (String w : primary) assertTrue(width.apply(w) * sz.primary() <= lw + 0.01F, langs + " '" + w + "' too wide");
            for (String w : secondary) assertTrue(width.apply(w) * sz.secondary() <= lw + 0.01F, langs + " secondary '" + w + "' too wide");
            float total = secondary.isEmpty() ? sz.primary() * OverheadFace.LINE : sz.primary() * OverheadFace.LINE + OverheadFace.GAP + sz.secondary() * OverheadFace.LINE;
            assertTrue(total <= H - 2 * OverheadFace.MARGIN + 0.01F, langs + " height " + total);
            if (!secondary.isEmpty()) {
                assertTrue(sz.secondary() <= sz.primary() * OverheadFace.SECONDARY_RATIO + 1e-4F);
                assertTrue(sz.secondary() >= 1.2F, langs + " secondary scale " + sz.secondary() + " must stay readable");
            }
        }
    }

    @Test
    void threeOrMoreLanguagesKeepThePrimaryAndCycleTheRest() {
        assertEquals(-1, OverheadFace.secondaryIndex(1, 12345, 3500));
        assertEquals(1, OverheadFace.secondaryIndex(2, 12345, 3500));
        Set<Integer> seen = new HashSet<>();
        for (long t = 0; t < 3500L * 20; t += 100) { int i = OverheadFace.secondaryIndex(4, t, 3500); assertTrue(i >= 1 && i <= 3); seen.add(i); }
        assertEquals(Set.of(1, 2, 3), seen, "every further language gets a turn");
    }

    @Test
    void publicWordsExistInEveryBundledLanguageAndAreShort() throws Exception {
        for (String code : List.of("en_us", "fr_fr", "de_de")) {
            Map<String, String> l = lang(code);
            for (String w : OverheadFace.words(l::get)) { assertNotNull(w, code); assertTrue(w.length() <= 10 && w.split(" ").length <= 2, code + " " + w); }
        }
        assertEquals("Wait", lang("en_us").get("borderlink.overhead.in_use"));
    }

    @Test
    void panelsTwoColumnsApartClearEachOtherOneColumnApartOverlap() {
        // travel along +x (screens face -x): the panel spans z
        assertTrue(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 10, 68, 21, 1, 0));
        assertTrue(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 10, 68, 19, 1, 0));
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 10, 68, 22, 1, 0), "two columns apart: 2 units clear");
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 12, 68, 21, 1, 0), "different row");
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 10, 69, 21, 1, 0), "different height");
        // travel along z: the panel spans x
        assertTrue(OverheadLink.panelsOverlap(10, 68, 20, 0, 1, 11, 68, 20, 0, 1));
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 0, 1, 12, 68, 20, 0, -1));
    }

    @Test
    void thePlacementRuleNeverChangesWhichLaneASignLinksTo() {
        // link semantics are untouched: a sign links to the lane below its anchor block only, whatever hangs beside it
        var lane = new OverheadLink.Candidate("a", 64, 1, 0, List.of(new OverheadLink.Column(10, 20)));
        var next = new OverheadLink.Candidate("b", 64, 1, 0, List.of(new OverheadLink.Column(10, 22)));
        assertEquals("a", OverheadLink.resolve(10, 67, 20, -1, 0, List.of(lane, next)).id());
        assertEquals(OverheadLink.Kind.UNLINKED, OverheadLink.resolve(10, 67, 21, -1, 0, List.of(lane, next)).kind(), "the overhanging wing links to nothing");
    }

    @Test
    void panelWidthsMatchTheLaneAndPlacementUsesTheirRealWidth() {
        assertEquals(14, 2 * OverheadLink.halfWidthUnits(1));
        assertEquals(30, 2 * OverheadLink.halfWidthUnits(2));
        assertEquals(46, 2 * OverheadLink.halfWidthUnits(3));
        // a three-column panel needs three columns to its neighbour (46 units half-widths 23 + 15 = 38 > 32), two columns of a one-column one
        assertTrue(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 3, 10, 68, 22, 1, 0, 2));
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 3, 10, 68, 23, 1, 0, 2));
        assertTrue(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 1, 10, 68, 21, 1, 0, 2));
        assertFalse(OverheadLink.panelsOverlap(10, 68, 20, 1, 0, 1, 10, 68, 22, 1, 0, 2));
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_X0, io.github.alexpitcher.borderlink.client.OverheadGeometry.glassX0(2), 1e-4);
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_X1, io.github.alexpitcher.borderlink.client.OverheadGeometry.glassX1(2), 1e-4);
        assertEquals(2, io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay.spanForLane(1));
        assertEquals(3, io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay.spanForLane(2));
    }

    // ---- category + lane number plan

    private static final java.util.function.Function<String, Float> SIX_PX = t -> 6F * t.length();

    @Test
    void aCategoryLineIsOnlyShownWhereItIsLegibleAndDropsLaneThenIconThenCategory() {
        float H = OverheadGeometry.HEIGHT_PX;
        List<String> titles = List.of("UK passports", "Passeports UK");
        // three columns: everything fits
        var wide = OverheadFace.plan(OverheadGeometry.widthPx(3), H, true, true, true, SIX_PX, titles);
        assertTrue(wide.category() && wide.icon() && wide.lane());
        assertTrue(wide.titleScale() >= OverheadFace.MIN_TITLE_SCALE);
        // two columns: a long title forces the lane number out first, and a longer one the icon, before the category itself
        var mid = OverheadFace.plan(OverheadGeometry.widthPx(2), H, true, true, true, SIX_PX, List.of("Passeports - Aurelia"));
        assertTrue(!mid.lane() || mid.category(), "lane never survives without the category");
        var squeezed = OverheadFace.plan(OverheadGeometry.widthPx(2), H, true, true, true, t -> 10F * t.length(), titles);
        assertTrue(squeezed.category() && !squeezed.icon() && !squeezed.lane(), "the lane number and icon go before the category: " + squeezed);
        var tight = OverheadFace.plan(OverheadGeometry.widthPx(2), H, true, true, true, t -> 20F * t.length(), titles);
        assertFalse(tight.category(), "a title that cannot be set legibly is dropped, not shrunk: " + tight);
        assertFalse(tight.icon() || tight.lane());
        // one column: no category
        assertFalse(OverheadFace.plan(OverheadGeometry.widthPx(1), H, true, true, true, t -> 12F * t.length(), titles).category());
        // nothing wanted: the original label geometry
        var none = OverheadFace.plan(OverheadGeometry.widthPx(2), H, false, true, true, SIX_PX, titles);
        assertFalse(none.category());
        assertEquals(OverheadFace.labelX(H), none.labelX(), 0.001);
        // every region stays inside the panel and never overlaps its neighbour
        for (int span = 2; span <= 3; span++) {
            float W = OverheadGeometry.widthPx(span);
            var p = OverheadFace.plan(W, H, true, true, true, SIX_PX, List.of("All passports", "Tous passeports"));
            assertTrue(p.category());
            assertTrue(p.labelX() + p.labelW() <= (p.lane() ? p.laneX() : W) + 0.01F, "label overlaps the lane box");
            if (p.icon()) assertTrue(p.iconX() + p.iconW() < p.labelX());
            if (p.lane()) assertTrue(p.laneX() + p.laneW() <= W);
        }
    }

    @Test
    void categoryTitlesExistInEveryLanguageAndFitOneLineAtALegibleSize() throws Exception {
        Font f = barlow();
        FontRenderContext ctx = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        java.util.function.Function<String, Float> width = t -> (float) f.getStringBounds(t, ctx).getWidth();
        for (String code : new String[] {"en_us", "fr_fr", "de_de"}) {
            Map<String, String> l = lang(code);
            for (String k : new String[] {"all", "country", "group"}) assertTrue(l.containsKey("borderlink.overhead.category." + k), code + " lacks category." + k);
            List<String> titles = List.of(l.get("borderlink.overhead.category.all"), l.get("borderlink.overhead.category.country").replace("%s", "United Kingdom"), l.get("borderlink.overhead.category.group"));
            var p = OverheadFace.plan(OverheadGeometry.widthPx(3), OverheadGeometry.HEIGHT_PX, true, true, true, width, titles);
            assertTrue(p.category(), code + " titles must fit a three-column sign: " + p);
        }
    }
}
