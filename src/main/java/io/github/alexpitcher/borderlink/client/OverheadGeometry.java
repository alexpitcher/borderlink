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
}
