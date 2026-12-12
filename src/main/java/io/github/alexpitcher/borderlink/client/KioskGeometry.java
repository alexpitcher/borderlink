package io.github.alexpitcher.borderlink.client;

/**
 * Where the kiosk's live display sits on the model: the {@code head/screen} element of {@code passport_kiosk.json}
 * (checked against the committed model by {@code AssetValidationTest}), so text and flag land exactly on the modelled
 * screen. Units: 1/16 block, authored for FACING=NORTH.
 */
public final class KioskGeometry {

    private KioskGeometry() {}

    public static final float TILT = -22.5F;
    public static final float PIVOT_X = 8, PIVOT_Y = 16, PIVOT_Z = 11;
    public static final float SCREEN_X0 = 2.5F, SCREEN_X1 = 13.5F, SCREEN_Y0 = 17.3F, SCREEN_Y1 = 24.7F, SCREEN_Z = 11.1F;
    public static final float PX = 7.5F;

    public static final float WIDTH_PX = (SCREEN_X1 - SCREEN_X0) * PX;
    public static final float HEIGHT_PX = (SCREEN_Y1 - SCREEN_Y0) * PX;
}
