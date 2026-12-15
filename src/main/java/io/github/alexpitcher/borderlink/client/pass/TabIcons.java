package io.github.alexpitcher.borderlink.client.pass;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The pictograms on the booklet's side tabs (#137 follow-up). Original 1-bit art, 14 x 14, drawn as filled pixels in the tab's ink
 * colour: no texture, so nothing to license and nothing that can fall out of step with the rest of the booklet's colours.
 * {@code scripts/preview/tab_icons.py} reads these rows to render a preview, so the preview and the game cannot disagree.
 */
final class TabIcons {

    static final int SIZE = 14;

    // ICONS-BEGIN
    static final Map<String, String[]> ICONS = Map.of(
            // a person: head and shoulders
            "identity", new String[] {
                    "..............",
                    "....######....",
                    "...########...",
                    "...########...",
                    "...########...",
                    "...########...",
                    "....######....",
                    "..............",
                    "..##########..",
                    ".############.",
                    ".############.",
                    ".############.",
                    "..............",
                    ".............."},
            // a page with its corner cut and a tick knocked out: a visa that was granted
            "visas", new String[] {
                    "..............",
                    "..########....",
                    "..#########...",
                    "..##########..",
                    "..##########..",
                    "..##########..",
                    "..######..##..",
                    "..##..#..###..",
                    "..###...####..",
                    "..####.#####..",
                    "..##########..",
                    "..##########..",
                    "..##########..",
                    ".............."},
            // an aeroplane
            "travel", new String[] {
                    "......##......",
                    "......##......",
                    ".....####.....",
                    ".....####.....",
                    ".....####.....",
                    "....######....",
                    "##############",
                    "##############",
                    "..##########..",
                    "....######....",
                    ".....####.....",
                    ".....####.....",
                    "...########...",
                    ".............."},
            // three bars on a baseline
            "stats", new String[] {
                    "..............",
                    "..............",
                    ".........###..",
                    ".........###..",
                    ".........###..",
                    ".....###.###..",
                    ".....###.###..",
                    ".....###.###..",
                    ".###.###.###..",
                    ".###.###.###..",
                    ".###.###.###..",
                    ".###.###.###..",
                    "##############",
                    ".............."},
            // three sliders
            "settings", new String[] {
                    "........####..",
                    "##############",
                    "##############",
                    "........####..",
                    "..............",
                    "..####........",
                    "##############",
                    "##############",
                    "..####........",
                    "..............",
                    "......####....",
                    "##############",
                    "##############",
                    "......####...."});
    // ICONS-END

    private TabIcons() {}

    /** Draw the icon for a tab (by its lower-case name) with its top-left corner at x, y. Unknown names draw nothing. */
    static void draw(GuiGraphics g, String tab, int x, int y, int colour) {
        String[] rows = ICONS.get(tab);
        if (rows == null) return;
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); ) {
                if (row.charAt(c) != '#') { c++; continue; }
                int start = c;
                while (c < row.length() && row.charAt(c) == '#') c++;
                g.fill(x + start, y + r, x + c, y + r + 1, colour);
            }
        }
    }
}
