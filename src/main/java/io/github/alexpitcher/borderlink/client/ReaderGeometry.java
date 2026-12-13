package io.github.alexpitcher.borderlink.client;

/**
 * Where the reader's live display sits on the model. These numbers mirror {@code scripts/author/reader.py} (and are
 * checked against the committed {@code gate_reader.json} by {@code AssetValidationTest}), so the renderer's text
 * and icons always land exactly on the modelled glass. Units: 1/16 block, authored for FACING=NORTH.
 */
public final class ReaderGeometry {

    private ReaderGeometry() {}

    /** Rotation of the head about the X axis, degrees (Minecraft element rotation; negative leans the top back). */
    public static final float TILT = -22.5F;
    /** Pivot of that rotation. */
    public static final float PIVOT_X = 8, PIVOT_Y = 15, PIVOT_Z = 9;
    /** Display glass rectangle on the head (before tilt) and the z of its surface. */
    public static final float GLASS_X0 = 2.3F, GLASS_X1 = 13.7F, GLASS_Y0 = 16.3F, GLASS_Y1 = 22.8F, GLASS_Z = 9.1F;
    /** Font pixels per model unit on the display. */
    public static final float PX = 7.5F;
    /** Status lamp on the camera bar. */
    public static final float LAMP_X0 = 11.1F, LAMP_X1 = 13.1F, LAMP_Y0 = 23.5F, LAMP_Y1 = 23.9F, LAMP_Z = 9.72F;

    /**
     * The booth console shifts the whole display, deck and lamp laterally by this much towards the lane (1/16, authored for the lane on the
     * west side; the other side mirrors it), so the screen and the scan deck sit flush on the lane-facing edge of the housing.
     */
    public static final float BOOTH_DX = -1.9F;

    public static final float WIDTH_PX = (GLASS_X1 - GLASS_X0) * PX;
    public static final float HEIGHT_PX = (GLASS_Y1 - GLASS_Y0) * PX;

    /** The scan deck's pad on the model (units 1/16; authored for FACING=NORTH): the light overlay sits just above it. */
    public static final float DECK_X0 = 4F, DECK_X1 = 12F, DECK_Z0 = 9.8F, DECK_Z1 = 14.1F, DECK_Y = 15.15F;
}
