package io.github.alexpitcher.borderlink.client.dashboard;

/** The dashboard's colours in one place (ARGB). */
public final class Palette {
    public static final int PANEL = 0xF0151A20;
    public static final int PANEL_EDGE = 0xFF2B333D;
    public static final int MAP_BG = 0xFF10161C;
    public static final int GRID = 0x22FFFFFF;
    public static final int GRID_MAJOR = 0x40FFFFFF;
    public static final int TEXT = 0xFFE6EAF0;
    public static final int TEXT_DIM = 0xFF8C96A3;
    public static final int ACCENT = 0xFF4FA3FF;
    public static final int OK = 0xFF4CD964;
    public static final int WARN = 0xFFFFB020;
    public static final int BAD = 0xFFFF5A5A;
    public static final int ROW_HOVER = 0x22FFFFFF;
    public static final int ROW_SELECTED = 0x3350A0FF;

    private Palette() {}

    public static int opaque(int rgb) { return 0xFF000000 | rgb; }

    public static int alpha(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }
}
