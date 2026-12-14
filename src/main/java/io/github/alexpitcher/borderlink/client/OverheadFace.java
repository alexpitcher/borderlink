package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.core.gate.OverheadState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The graphic design of the overhead lane sign, as numbers (pure, Minecraft-free, unit-tested): a navy panel with a square status
 * tile on the left and a bilingual label on the right. Status colours are the fixed operational ones (never a national colour); the
 * tile colours are chosen so the glyph on them meets WCAG 4.5:1 even in a bright scene. The panel's own colour follows the
 * governing country's design family (French #14263C, German #19334F, otherwise the C13 navy #173A63) and nothing else is national.
 */
public final class OverheadFace {

    private OverheadFace() {}

    /** Tile and glyph colours (ARGB) for a state. */
    public record Tile(int tile, int glyph) {}

    public static Tile tile(OverheadState s) {
        return switch (s) {
            case AVAILABLE -> new Tile(0xFF108040, 0xFFFFFFFF);
            case IN_USE, FAULT -> new Tile(0xFFF2B01E, 0xFF1B1B1B);
            case CLOSED, EMERGENCY, NO_ENTRY -> new Tile(0xFFC82828, 0xFFFFFFFF);
            case UNLINKED, AMBIGUOUS -> new Tile(0xFF55606B, 0xFFFFFFFF);
        };
    }

    public static final int NAVY = 0xFF173A63, FRENCH = 0xFF14263C, GERMAN = 0xFF19334F;
    public static final int PRIMARY_TEXT = 0xFFFFFFFF, SECONDARY_TEXT = 0xFFD3DEEC;

    public static final int GB_PANEL = 0xFF131313, AT_PANEL = 0xFF202A36, BE_PANEL = 0xFF192638, IE_PANEL = 0xFF102C29, LU_PANEL = 0xFF102A40,
            RU_PANEL = 0xFF14244A;

    /** The two-letter form of a country code: BorderLink's presets use ISO alpha-3 ("FRA"), older data and tests alpha-2 ("FR"). Unknown codes pass through. */
    public static String alpha2(String code) {
        if (code == null) return null;
        String c = code.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (c) {
            case "FRA" -> "FR";
            case "GBR", "UK" -> "GB";
            case "DEU" -> "DE";
            case "AUT" -> "AT";
            case "BEL" -> "BE";
            case "IRL" -> "IE";
            case "LUX" -> "LU";
            case "RUS" -> "RU";
            default -> c;
        };
    }

    /** The panel colour for a country code (alpha-2 or alpha-3) or the neutral navy when no country governs the lane. Operational colours are never national. */
    public static int panel(String countryCode) {
        String c = alpha2(countryCode);
        if (c == null) return NAVY;
        return switch (c) {
            case "FR" -> FRENCH;
            case "DE" -> GERMAN;
            case "GB" -> GB_PANEL;
            case "AT" -> AT_PANEL;
            case "BE" -> BE_PANEL;
            case "IE" -> IE_PANEL;
            case "LU" -> LU_PANEL;
            case "RU" -> RU_PANEL;
            default -> NAVY;
        };
    }

    /**
     * What a sign with a passport category and a lane number can show on a panel of this size, most to least: lane number, then the
     * eligibility pictogram, then the category line; a sign that cannot fit a line at a legible size gives them up in that order
     * (and then keeps the plain state label). Pure and measured, so no text is ever shrunk into illegibility.
     *
     * @param titles every category title that may be shown (each language), measured at scale 1
     */
    public record Plan(boolean category, boolean icon, boolean lane, float labelX, float labelW, float iconX, float iconW, float laneX, float laneW, float titleScale) {}

    public static final float MIN_TITLE_SCALE = 1.0F;

    public static Plan plan(float w, float h, boolean wantCategory, boolean wantIcon, boolean wantLane, Function<String, Float> width, List<String> titles) {
        float ts = tileSize(h);
        float after = TILE_MARGIN + ts + 9F;
        boolean[][] tries = {{true, wantIcon, wantLane}, {true, wantIcon, false}, {true, false, false}};
        if (wantCategory && !titles.isEmpty()) {
            for (boolean[] t : tries) {
                boolean icon = t[1], lane = t[2];
                float iconW = icon ? ts * 0.52F : 0, laneW = lane ? ts * 0.95F : 0;
                float lx = after + (icon ? iconW + 8F : 0);
                float lw = w - lx - MARGIN - (lane ? laneW + 8F : 0);
                float scale = fitWidth(width, titles, lw);
                if (scale >= MIN_TITLE_SCALE) {
                    return new Plan(true, icon, lane, lx, lw, after, iconW, w - MARGIN - laneW, laneW, scale);
                }
            }
        }
        return new Plan(false, false, false, labelX(h), labelWidth(w, h), 0, 0, 0, 0, 1F);
    }

    /** WCAG relative luminance of an RGB colour. */
    public static double luminance(int argb) {
        double[] c = {(argb >> 16 & 255) / 255.0, (argb >> 8 & 255) / 255.0, (argb & 255) / 255.0};
        for (int i = 0; i < 3; i++) c[i] = c[i] <= 0.03928 ? c[i] / 12.92 : Math.pow((c[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    public static double contrast(int a, int b) {
        double l1 = luminance(a), l2 = luminance(b);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    /** Where things sit on the panel, in font pixels (units are the renderer's: width 230.4 x height 78.4 at 8 px per model unit). */
    public static final float MARGIN = 10F, TILE_MARGIN = 13F;
    public static float tileSize(float h) { return h - 2 * TILE_MARGIN; }
    public static float labelX(float h) { return TILE_MARGIN + tileSize(h) + 11F; }
    public static float labelWidth(float w, float h) { return w - labelX(h) - MARGIN; }

    /** Font line box at scale 1 (Barlow at the provider size), and the secondary line's size as a share of the primary's. */
    public static final float LINE = 11F;
    public static final float SECONDARY_RATIO = 0.85F, GAP = 3F;

    /**
     * The sizes of the two lines, fixed per sign (the same for every state, so "Open" and "Emergency" are set in one type size): the
     * largest that lets every public word of every state fit the label width and both lines fit the panel height.
     *
     * @param primaryWords every public word in the first language; @param secondaryWords every public word in every other language
     *                     (empty for a single-language lane); @param width measures a word at scale 1
     */
    public record Sizes(float primary, float secondary) {}

    public static Sizes sizes(Function<String, Float> width, List<String> primaryWords, List<String> secondaryWords, float labelW, float panelH) {
        float avail = panelH - 2 * MARGIN;
        boolean two = !secondaryWords.isEmpty();
        float byHeight = two ? (avail - GAP) / (LINE * (1 + SECONDARY_RATIO)) : avail / LINE;
        float p = Math.min(byHeight, fitWidth(width, primaryWords, labelW));
        if (!two) return new Sizes(p, 0);
        float s = Math.min(p * SECONDARY_RATIO, fitWidth(width, secondaryWords, labelW));
        return new Sizes(p, s);
    }

    private static float fitWidth(Function<String, Float> width, List<String> words, float labelW) {
        float s = Float.MAX_VALUE;
        for (String w : words) s = Math.min(s, labelW / Math.max(1F, width.apply(w)));
        return s;
    }

    /** Which language is the secondary line now: with three or more configured languages the first stays put and the rest take turns. */
    public static int secondaryIndex(int languageCount, long nowMillis, long periodMillis) {
        if (languageCount <= 1) return -1;
        if (languageCount == 2) return 1;
        return 1 + (int) ((nowMillis / periodMillis) % (languageCount - 1));
    }

    /** All the public words for one language, one per state, via {@code lookup(stateKey)}. */
    public static List<String> words(Function<String, String> lookup) {
        List<String> out = new ArrayList<>();
        for (OverheadState s : OverheadState.values()) out.add(lookup.apply("borderlink.overhead." + s.name().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }
}
