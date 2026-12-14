package io.github.alexpitcher.borderlink.core.model;

import java.util.List;

/**
 * A simple, original-art-free national flag description: bands or a cross in plain RGB colours. Enough to give every
 * country a recognisable marker in the dashboard, on screens and on documents without shipping any image.
 *
 * @param pattern {@link Pattern#HORIZONTAL}/{@link Pattern#VERTICAL}: equal bands in order (top-to-bottom / left-to-right);
 *                {@link Pattern#CROSS}: first colour is the field, second the cross, optional third a narrower inner cross;
 *                {@link Pattern#UNION}: a field with a saltire and a cross laid over each other: first colour the field,
 *                second the broad (light) stripes, third the narrow (accent) stripes;
 *                {@link Pattern#CANTON}: a plain field (first colour) with the emblem of {@link #EMBLEM} in the upper hoist (second colour)
 * @param colours 1-4 colours as 0xRRGGBB
 */
public record Flag(Pattern pattern, List<Integer> colours) {

    public enum Pattern { HORIZONTAL, VERTICAL, CROSS, UNION, CANTON }

    /** The canton emblem as a 16x16 mask, top row first: a star above a hammer and sickle (the historical Soviet flag). */
    public static final String[] EMBLEM = {
        "........#.......",
        ".......#.#......",
        ".....##...##....",
        "......#...#.....",
        "......#.#.#.....",
        "................",
        "................",
        "....##.....##...",
        "...####.....##..",
        "....####.....#..",
        "...#..###....#..",
        "..#....###..##..",
        "..#.....###.#...",
        "..##.....####...",
        "...###..##.###..",
        "..#..####....##.",
    };
    /** The emblem's box as fractions of the flag: left, top, width, height. */
    public static final double EMBLEM_X = 0.05, EMBLEM_Y = 0.06, EMBLEM_W = 0.22, EMBLEM_H = 0.40;

    /** True where the canton emblem covers the normalised point (u, v), 0..1 from the top hoist corner. */
    public static boolean emblemAt(double u, double v) {
        double ex = (u - EMBLEM_X) / EMBLEM_W, ey = (v - EMBLEM_Y) / EMBLEM_H;
        if (ex < 0 || ey < 0 || ex >= 1 || ey >= 1) return false;
        return EMBLEM[(int) (ey * EMBLEM.length)].charAt((int) (ex * EMBLEM.length)) == '#';
    }

    public Flag {
        if (pattern == null) throw new IllegalArgumentException("flag pattern must not be null");
        colours = List.copyOf(colours);
        if (colours.isEmpty() || colours.size() > 4) throw new IllegalArgumentException("a flag needs 1-4 colours");
        if (pattern == Pattern.CROSS && colours.size() < 2) throw new IllegalArgumentException("a cross flag needs a field and a cross colour");
        if (pattern == Pattern.CANTON && colours.size() < 2) throw new IllegalArgumentException("a canton flag needs a field and an emblem colour");
        if (pattern == Pattern.UNION && colours.size() < 3) throw new IllegalArgumentException("a union flag needs a field, a broad stripe and a narrow stripe colour");
        for (int c : colours) if ((c & 0xFF000000) != 0) throw new IllegalArgumentException("colours are 0xRRGGBB");
    }

    public static Flag solid(int colour) {
        return new Flag(Pattern.HORIZONTAL, List.of(colour));
    }
}
