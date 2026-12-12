package io.github.alexpitcher.borderlink.client.dashboard;

/** The dashboard's colours in one place (ARGB). */
final class Palette {
    static final int PANEL = 0xF0151A20;
    static final int PANEL_EDGE = 0xFF2B333D;
    static final int MAP_BG = 0xFF10161C;
    static final int GRID = 0x22FFFFFF;
    static final int GRID_MAJOR = 0x40FFFFFF;
    static final int TEXT = 0xFFE6EAF0;
    static final int TEXT_DIM = 0xFF8C96A3;
    static final int ACCENT = 0xFF4FA3FF;
    static final int OK = 0xFF4CD964;
    static final int WARN = 0xFFFFB020;
    static final int BAD = 0xFFFF5A5A;
    static final int ROW_HOVER = 0x22FFFFFF;
    static final int ROW_SELECTED = 0x3350A0FF;

    private Palette() {}

    static int opaque(int rgb) { return 0xFF000000 | rgb; }

    static int alpha(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }
}
