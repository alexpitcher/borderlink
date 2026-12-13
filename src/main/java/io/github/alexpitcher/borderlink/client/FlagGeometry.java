package io.github.alexpitcher.borderlink.client;

/**
 * Where the decorative flag cloth hangs on {@code flag_pole.json} / {@code flag_wall.json} (mirrors {@code scripts/author/flag.py};
 * {@code AssetValidationTest} compares them). Units 1/16 block; both models are authored so the cloth is read from the SOUTH.
 */
public final class FlagGeometry {

    private FlagGeometry() {}

    public static final float POLE_X0 = 9.5F, POLE_X1 = 32.0F, POLE_Y0 = 13.6F, POLE_Y1 = 28.6F, POLE_Z = 8.0F;
    public static final float WALL_X0 = 1.0F, WALL_X1 = 15.0F, WALL_Y0 = 3.2F, WALL_Y1 = 12.6F, WALL_Z = 2.4F;
    /** Neutral cloth for a flag that stands outside every country: plain graphite, never mistaken for a national flag. */
    public static final int UNASSIGNED = 0x4A5057;

    /** Brightness (0-255) of a cloth quad whose slope-lit value is {@code lit}: cloth facing the viewer keeps its exact colour, folds darken to at most 72 %. */
    public static int shade(float lit) { return Math.round(255 * Math.max(0.72F, Math.min(1F, 0.72F + 0.34F * lit))); }
}
