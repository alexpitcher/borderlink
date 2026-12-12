package io.github.alexpitcher.borderlink.core.model;

import java.util.List;

/**
 * A simple, original-art-free national flag description: bands or a cross in plain RGB colours. Enough to give every
 * country a recognisable marker in the dashboard, on screens and on documents without shipping any image.
 *
 * @param pattern {@link Pattern#HORIZONTAL}/{@link Pattern#VERTICAL}: equal bands in order (top-to-bottom / left-to-right);
 *                {@link Pattern#CROSS}: first colour is the field, second the cross, optional third a narrower inner cross
 * @param colours 1-4 colours as 0xRRGGBB
 */
public record Flag(Pattern pattern, List<Integer> colours) {

    public enum Pattern { HORIZONTAL, VERTICAL, CROSS }

    public Flag {
        if (pattern == null) throw new IllegalArgumentException("flag pattern must not be null");
        colours = List.copyOf(colours);
        if (colours.isEmpty() || colours.size() > 4) throw new IllegalArgumentException("a flag needs 1-4 colours");
        if (pattern == Pattern.CROSS && colours.size() < 2) throw new IllegalArgumentException("a cross flag needs a field and a cross colour");
        for (int c : colours) if ((c & 0xFF000000) != 0) throw new IllegalArgumentException("colours are 0xRRGGBB");
    }

    public static Flag solid(int colour) {
        return new Flag(Pattern.HORIZONTAL, List.of(colour));
    }
}
