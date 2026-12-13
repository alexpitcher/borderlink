package io.github.alexpitcher.borderlink.client;

/**
 * Where the overhead display's live screen sits on {@code checkpoint_display.json} (mirrors {@code scripts/author/overhead.py};
 * {@code AssetValidationTest} compares them). Units 1/16 block, authored for FACING=NORTH (screen on the south face).
 */
public final class OverheadGeometry {

    private OverheadGeometry() {}

    public static final float GLASS_X0 = -6.4F, GLASS_X1 = 22.4F, GLASS_Y0 = 3.0F, GLASS_Y1 = 12.8F, GLASS_Z = 9.05F;
    /** Font pixels per model unit. */
    public static final float PX = 8.0F;
    public static final float WIDTH_PX = (GLASS_X1 - GLASS_X0) * PX;
    public static final float HEIGHT_PX = (GLASS_Y1 - GLASS_Y0) * PX;

    /** Panel width in columns: 1 compact, 2 the default single lane (door + reader), 3 a wide lane (two doors + reader). */
    public static final int MIN_SPAN = 1, MAX_SPAN = 3, DEFAULT_SPAN = 2;

    /** Glass left/right edge in model units for a panel of {@code span} columns centred on its block (span 2 equals GLASS_X0/X1). */
    public static float glassX0(int span) { return 8F - (8F * span - 1.6F); }

    public static float glassX1(int span) { return 8F + (8F * span - 1.6F); }

    public static float widthPx(int span) { return (glassX1(span) - glassX0(span)) * PX; }
}
