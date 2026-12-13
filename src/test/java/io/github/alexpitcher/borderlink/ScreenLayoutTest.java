package io.github.alexpitcher.borderlink;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.client.KioskGeometry;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import io.github.alexpitcher.borderlink.client.ScreenLayout;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Measured bounds of the reader/kiosk screen layout, and the signage font's fallback chain. */
class ScreenLayoutTest {

    private static final ScreenLayout.Measure FIXED = s -> s.length() * 6F; // 6 units per character

    private static void assertInside(ScreenLayout.Fit f, ScreenLayout.Measure m, float w, float h, float lineH, int maxLines, String what) {
        assertTrue(f.lines().size() <= maxLines, what + ": " + f.lines().size() + " lines");
        assertTrue(f.height(lineH) <= h + 1e-3F, what + ": height " + f.height(lineH) + " > " + h);
        for (String l : f.lines()) assertTrue(m.width(l) * f.scale() <= w + 1e-3F, what + ": line '" + l + "' is " + m.width(l) * f.scale() + " wide, box " + w);
    }

    /** The passport booklet and the kiosk follow the player's GUI scale: bigger GUI scale, bigger on the monitor; never enlarged to fill the window. */
    @Test
    void bookletAndKioskFollowTheGuiScaleInsteadOfFillingTheWindow() {
        int[][] logical = {{372, 226}, {392, 232}};   // PassportScreen.BW/BH, KioskScreen.W/H
        float[][] margin = {{0.96F, 0.94F}, {0.97F, 0.95F}};
        int[][] monitors = {{1920, 1080}, {2560, 1440}, {3840, 2160}, {1366, 768}};
        for (int k = 0; k < logical.length; k++) for (int[] mon : monitors) {
            for (int gui = Math.min(mon[0] / 320, mon[1] / 240); gui >= 1; gui--) {   // every GUI scale vanilla offers: the GUI must stay at least 320x240
                int gw = mon[0] / gui, gh = mon[1] / gui;
                float s = ScreenLayout.guiFitScale(gw, gh, logical[k][0], logical[k][1], margin[k][0], margin[k][1]);
                assertTrue(s <= 1F, "never enlarged: " + s);
                assertTrue(s >= 0.5F, "never below 0.5: " + s);
                if (s >= 1F) assertEquals(1F, s, "when it fits, it is drawn at the GUI scale itself");
                else {
                    assertTrue(logical[k][0] * s <= gw * margin[k][0] + 1e-3F, "shrunk booklet is inside the GUI width at gui scale " + gui + " on " + mon[0]);
                    assertTrue(logical[k][1] * s <= gh * margin[k][1] + 1e-3F, "shrunk booklet is inside the GUI height at gui scale " + gui + " on " + mon[0]);
                }
            }
        }
        // the reported case: 2560x1440 at GUI scale 3 used to draw the booklet at 1.75x on top of the GUI scale (76% of the screen width); now 1x (44%)
        assertEquals(1F, ScreenLayout.guiFitScale(2560 / 3, 1440 / 3, 372, 226, 0.96F, 0.94F));
        // halving the GUI scale halves the booklet on the monitor, which the old fill-the-window rule did not do
        float at4 = 372 * ScreenLayout.guiFitScale(3840 / 4, 2160 / 4, 372, 226, 0.96F, 0.94F) * 4;
        float at2 = 372 * ScreenLayout.guiFitScale(3840 / 2, 2160 / 2, 372, 226, 0.96F, 0.94F) * 2;
        assertEquals(at4 / 2, at2, 1e-3F);
        // a GUI too small for it shrinks it in quarter steps, then stops at 0.5
        assertEquals(0.75F, ScreenLayout.guiFitScale(320, 200, 372, 226, 0.96F, 0.94F));
        assertEquals(0.5F, ScreenLayout.guiFitScale(100, 60, 372, 226, 0.96F, 0.94F));
    }

    @Test
    void textThatFitsIsNotCutAndKeepsWholeWords() {
        ScreenLayout.Fit f = ScreenLayout.fit(FIXED, "Scan passport", 60, 30, 9, 1.4F, 0.6F, 3);
        assertFalse(f.cut());
        assertEquals("Scan passport", String.join(" ", f.lines()));
    }

    @Test
    void whenNothingFitsTheTextIsCutInsideTheBoxWithAnEllipsis() {
        String long_ = "Passport office: use this kiosk to receive your passport immediately and keep it safe";
        ScreenLayout.Fit f = ScreenLayout.fit(FIXED, long_, 40, 18, 9, 1.0F, 0.6F, 3);
        assertTrue(f.cut());
        assertInside(f, FIXED, 40, 18, 9, 3, "long");
        assertTrue(f.lines().get(f.lines().size() - 1).endsWith(ScreenLayout.ELLIPSIS), f.lines().toString());
    }

    @Test
    void aWordWiderThanTheBoxIsBrokenNotDrawnOutside() {
        ScreenLayout.Fit f = ScreenLayout.fit(FIXED, "Donaudampfschifffahrtsgesellschaftskapitän", 40, 30, 9, 1.0F, 0.6F, 3);
        assertInside(f, FIXED, 40, 30, 9, 3, "word");
    }

    @Test
    void boundsHoldForArbitraryTextAndBoxes() {
        Random r = new Random(42);
        String alphabet = "abcdefghij klmnop ÄÖÜé    日本語 Привет";
        for (int i = 0; i < 4000; i++) {
            StringBuilder sb = new StringBuilder();
            int len = r.nextInt(120);
            for (int k = 0; k < len; k++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
            float w = 8 + r.nextInt(80), h = 6 + r.nextInt(40);
            int maxLines = 1 + r.nextInt(4);
            ScreenLayout.Fit f = ScreenLayout.fit(FIXED, sb.toString(), w, h, 9, 1.5F, 0.6F, maxLines);
            assertInside(f, FIXED, w, h, 9, maxLines, "random #" + i + " '" + sb + "' in " + w + "x" + h);
        }
    }

    @Test
    void breaksAndCutsOnCodePointsNeverInsideASurrogatePair() {
        String astral = "\uD83D\uDE00".repeat(20) + " \uD840\uDC0B\uD840\uDC0B\uD840\uDC0B"; // emoji and CJK ext-B (two UTF-16 units each)
        for (float w : new float[] {3, 6, 11, 13, 25, 40}) {
            ScreenLayout.Fit f = ScreenLayout.fit(FIXED, astral, w, 20, 9, 1.0F, 0.6F, 2);
            assertInside(f, FIXED, w, 20, 9, 2, "astral w=" + w);
            for (String l : f.lines()) for (int i = 0; i < l.length(); i++) {
                assertFalse(Character.isLowSurrogate(l.charAt(i)) && (i == 0 || !Character.isHighSurrogate(l.charAt(i - 1))), "split pair in '" + l + "'");
                assertFalse(Character.isHighSurrogate(l.charAt(i)) && (i + 1 == l.length() || !Character.isLowSurrogate(l.charAt(i + 1))), "split pair in '" + l + "'");
            }
        }
        // a single glyph wider than the whole box is dropped rather than drawn outside it
        ScreenLayout.Fit narrow = ScreenLayout.fit(FIXED, "日本語", 4, 20, 9, 1.0F, 0.6F, 2);
        assertTrue(narrow.lines().stream().allMatch(l -> FIXED.width(l) * narrow.scale() <= 4 + 1e-3F), narrow.lines().toString());
    }

    @Test
    void shortCjkNameFitsAndIsNotCut() throws Exception {
        Font f = barlow();
        FontRenderContext ctx = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        // Barlow has no CJK: measure it as full-width squares, as the vanilla fallback glyphs are (approximation)
        ScreenLayout.Measure m = s -> s.codePoints().mapToObj(cp -> f.canDisplay(cp) ? (float) f.getStringBounds(new String(Character.toChars(cp)), ctx).getWidth() : 11F)
                .reduce(0F, Float::sum);
        ScreenLayout.Fit fit = ScreenLayout.fit(m, "日本国", 60, 30, 9, 1.4F, 0.6F, 3);
        assertFalse(fit.cut());
        assertEquals("日本国", String.join(" ", fit.lines()));
    }

    @Test
    void emptyOrZeroBoxYieldsNothingToDraw() {
        assertTrue(ScreenLayout.fit(FIXED, "", 40, 20, 9, 1, 0.5F, 3).lines().isEmpty());
        assertTrue(ScreenLayout.fit(FIXED, "text", 0, 20, 9, 1, 0.5F, 3).lines().isEmpty());
    }

    @Test
    void languagesTakeEqualTurns() {
        assertEquals(0, ScreenLayout.cycleIndex(1, 123456789L, 3500));
        int[] seen = new int[3];
        for (long t = 0; t < 3500L * 30; t += 100) seen[ScreenLayout.cycleIndex(3, t, 3500)]++;
        assertEquals(seen[0], seen[1]);
        assertEquals(seen[1], seen[2]);
    }

    // ---- the shipped strings, measured with the shipped typeface --------------------------------------------------

    private static Font barlow() throws Exception {
        try (InputStream in = ScreenLayoutTest.class.getResourceAsStream("/assets/borderlink/font/barlow_semibold.ttf")) {
            return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(11F);
        }
    }

    private static Map<String, String> lang(String code) throws Exception {
        try (var in = ScreenLayoutTest.class.getResourceAsStream("/assets/borderlink/lang/" + code + ".json")) {
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> m = new java.util.HashMap<>();
            o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
            return m;
        }
    }

    @Test
    void everyShippedScreenStringFitsTheReaderAndKioskScreens() throws Exception {
        Font f = barlow();
        FontRenderContext ctx = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        ScreenLayout.Measure m = s -> (float) f.getStringBounds(s, ctx).getWidth(); // approximates the in-game advance of the same face
        float readerTw = ReaderGeometry.WIDTH_PX - (4 + 31 + 5) - 3, readerH = ReaderGeometry.HEIGHT_PX - 13 - 3.6F - 4;
        float kioskTw = KioskGeometry.WIDTH_PX - (4 + 34 + 5) - 3, kioskH = KioskGeometry.HEIGHT_PX - 16 - 5 - 4;
        for (String code : new String[] {"en_us", "fr_fr", "de_de"}) {
            Map<String, String> l = lang(code);
            for (var e : l.entrySet()) {
                if (!e.getKey().startsWith("borderlink.display.") || e.getKey().contains("kiosk_ready") || e.getKey().contains("kiosk_unassigned")) continue;
                String text = e.getValue().replace("%s", "Aurelia");
                ScreenLayout.Fit r = ScreenLayout.fit(m, text, readerTw, readerH, 9, 1.45F, 0.6F, 3);
                assertInside(r, m, readerTw, readerH, 9, 3, code + " reader " + e.getKey());
                ScreenLayout.Fit k = ScreenLayout.fit(m, text, kioskTw, kioskH, 9, 1.45F, 0.6F, 3);
                assertInside(k, m, kioskTw, kioskH, 9, 3, code + " kiosk " + e.getKey());
            }
            // the passenger-facing instructions are short enough that nothing is ever cut
            for (String key : new String[] {"borderlink.display.ready", "borderlink.display.denied", "borderlink.display.checking", "borderlink.display.please_enter", "borderlink.display.present_passport",
                    "borderlink.display.out_of_service", "borderlink.display.emergency", "borderlink.display.kiosk_action"}) {
                assertFalse(ScreenLayout.fit(m, l.get(key), readerTw, readerH, 9, 1.45F, 0.6F, 3).cut(), code + " reader cuts " + key);
                assertFalse(ScreenLayout.fit(m, l.get(key), kioskTw, kioskH, 9, 1.45F, 0.6F, 3).cut(), code + " kiosk cuts " + key);
            }
        }
    }

    @Test
    void signageFontFallsBackToTheVanillaGlyphsForWhatBarlowLacks() throws Exception {
        JsonArray providers;
        try (var in = ScreenLayoutTest.class.getResourceAsStream("/assets/borderlink/font/signage.json")) {
            providers = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
        }
        assertEquals("ttf", providers.get(0).getAsJsonObject().get("type").getAsString(), "Barlow comes first");
        java.util.List<String> refs = new java.util.ArrayList<>();
        for (var p : providers) if (p.getAsJsonObject().get("type").getAsString().equals("reference")) refs.add(p.getAsJsonObject().get("id").getAsString());
        assertTrue(refs.contains("minecraft:include/default"), "vanilla default glyphs as fallback: " + refs);
        assertTrue(refs.contains("minecraft:include/unifont"), "unifont for non-Latin scripts: " + refs);

        Font f = barlow();
        for (String code : new String[] {"en_us", "fr_fr", "de_de"}) {
            for (var e : lang(code).entrySet()) {
                if (!e.getKey().startsWith("borderlink.display.")) continue;
                for (char c : e.getValue().toCharArray()) assertTrue(f.canDisplay(c), code + " " + e.getKey() + " needs '" + c + "' (U+" + Integer.toHexString(c) + ") from the fallback");
            }
        }
        assertFalse(f.canDisplay('日'), "sanity: Barlow has no CJK, so such custom names rely on the fallback provider");
        assertFalse(f.canDisplay('Ж'), "sanity: Barlow has no Cyrillic");
    }
}
