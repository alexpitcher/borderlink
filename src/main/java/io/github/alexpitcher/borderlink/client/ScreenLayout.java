package io.github.alexpitcher.borderlink.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Fits one instruction into a screen box. Pure (the caller supplies a text measure), so the bounds guarantee is unit-tested.
 *
 * <p>The text is wrapped at word boundaries and shrunk from {@code maxScale} towards {@code minScale} until it fits. If it
 * still does not fit at the minimum, it is <em>cut</em>: whole lines beyond the available height are dropped, a word wider
 * than the box is broken, and the last visible line ends in an ellipsis. The result therefore always lies inside the box
 * (and never draws outside it) whatever a language pack or custom country name supplies.
 */
public final class ScreenLayout {

    private ScreenLayout() {}

    /** Width of {@code text} in font units at scale 1. */
    @FunctionalInterface
    public interface Measure { float width(String text); }

    /** @param lines the lines to draw, top to bottom; @param scale font scale; @param cut true if text had to be dropped. */
    public record Fit(List<String> lines, float scale, boolean cut) {
        /** Height of the block for a font line height of {@code lineHeight} at scale 1. */
        public float height(float lineHeight) { return lines.size() * lineHeight * scale; }
    }

    public static final String ELLIPSIS = "…";

    /**
     * Scale for a fixed-size logical screen (the passport booklet, the kiosk) drawn inside the GUI. It is 1: one logical pixel is one
     * GUI pixel, so the player's own GUI scale setting decides how big the screen is on the monitor. It is only reduced, in quarter
     * steps and never below 0.5, when the GUI is too small to hold it with the given margins; it is never enlarged. (An earlier version
     * scaled it up to fill the window, so changing the GUI scale made no visible difference.)
     *
     * @param guiW GUI width in scaled pixels; @param guiH GUI height; @param logicalW logical width of the screen; @param logicalH its height;
     * @param marginW fraction of the GUI width the screen may occupy; @param marginH fraction of the GUI height
     */
    public static float guiFitScale(int guiW, int guiH, int logicalW, int logicalH, float marginW, float marginH) {
        float fit = Math.min(guiW * marginW / logicalW, guiH * marginH / logicalH);
        if (fit >= 1F) return 1F;
        return Math.max(0.5F, (float) Math.floor(fit * 4) / 4);
    }

    public static Fit fit(Measure m, String text, float maxW, float maxH, float lineHeight, float maxScale, float minScale, int maxLines) {
        String t = text == null ? "" : text.strip();
        if (maxW <= 0 || maxH <= 0 || maxLines < 1) return new Fit(List.of(), minScale, !t.isEmpty());
        for (float s = maxScale; s >= minScale - 1e-4F; s -= 0.05F) {
            List<String> lines = wrap(m, t, maxW / s);
            if (lines != null && lines.size() <= maxLines && lines.size() * lineHeight * s <= maxH + 1e-3F) return new Fit(lines, s, false);
        }
        // nothing fits: smallest scale (or smaller still if the box is shorter than one line), then cut
        float s = Math.min(minScale, maxH / lineHeight);
        int rows = Math.max(1, Math.min(maxLines, (int) Math.floor(maxH / (lineHeight * s) + 1e-4F)));
        List<String> all = wrapBreaking(m, t, maxW / s);
        boolean lost = all.stream().mapToInt(l -> l.replace(" ", "").codePointCount(0, l.replace(" ", "").length())).sum()
                != t.replace(" ", "").codePointCount(0, t.replace(" ", "").length());
        if (all.size() <= rows) return new Fit(all, s, lost);
        List<String> out = new ArrayList<>(all.subList(0, rows));
        out.set(rows - 1, ellipsise(m, out.get(rows - 1) + " " + String.join(" ", all.subList(rows, all.size())), maxW / s));
        return new Fit(out, s, true);
    }

    /** Greedy word wrap into {@code width}; null when a single word is wider than the line. */
    static List<String> wrap(Measure m, String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (w.isEmpty()) continue;
            if (m.width(w) > width) return null;
            String cand = cur.length() == 0 ? w : cur + " " + w;
            if (cur.length() > 0 && m.width(cand) > width) { lines.add(cur.toString()); cur = new StringBuilder(w); }
            else { cur = new StringBuilder(cand); }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }

    /** Word wrap that breaks a too-long word by code points (never inside a surrogate pair); a glyph wider than the whole line is dropped. */
    static List<String> wrapBreaking(Measure m, String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (w.isEmpty()) continue;
            while (m.width(w) > width) {
                int n = 0, end = 0;                                    // longest code-point prefix that fits
                while (end < w.length()) {
                    int next = w.offsetByCodePoints(end, 1);
                    if (m.width(w.substring(0, next)) > width) break;
                    end = next; n++;
                }
                if (cur.length() > 0) { lines.add(cur.toString()); cur = new StringBuilder(); }
                if (n == 0) { w = w.substring(w.offsetByCodePoints(0, 1)); continue; } // one glyph alone is wider than the box: drop it
                lines.add(w.substring(0, end));
                w = w.substring(end);
            }
            if (w.isEmpty()) continue;
            String cand = cur.length() == 0 ? w : cur + " " + w;
            if (cur.length() > 0 && m.width(cand) > width) { lines.add(cur.toString()); cur = new StringBuilder(w); }
            else { cur = new StringBuilder(cand); }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }

    /** {@code text} cut (on a code-point boundary) so that it plus an ellipsis fits in {@code width}; empty if even the ellipsis does not fit. */
    static String ellipsise(Measure m, String text, float width) {
        if (m.width(text) <= width) return text;
        if (m.width(ELLIPSIS) > width) return "";
        int n = text.length();
        while (n > 0 && m.width(text.substring(0, n).stripTrailing() + ELLIPSIS) > width) n = text.offsetByCodePoints(n, -1);
        return text.substring(0, n).stripTrailing() + ELLIPSIS;
    }

    /** A single line cut to {@code width} (ellipsis if cut): for names and headers. */
    public static String line(Measure m, String text, float width) {
        return ellipsise(m, text == null ? "" : text.strip(), width);
    }

    /** Index of the language shown now: all languages take equal turns, in order. */
    public static int cycleIndex(int count, long nowMillis, long periodMillis) {
        return count <= 1 ? 0 : (int) ((nowMillis / periodMillis) % count);
    }
}
