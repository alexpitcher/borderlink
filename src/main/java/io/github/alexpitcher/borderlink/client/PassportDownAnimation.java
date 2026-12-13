package io.github.alexpitcher.borderlink.client;

/**
 * The passport-down animation on the scan pad, as pure maths so it can be tested: the passport is lowered flat onto the pad with an
 * ease-out, rests while it is "read", then is lifted and slid back towards the traveller. All values are a function of age in ticks.
 */
public final class PassportDownAnimation {

    private PassportDownAnimation() {}

    public static final float DESCEND = 7F, REST = 18F, LIFT = 8F;
    public static final float TOTAL = DESCEND + REST + LIFT;
    /** Height above the pad at the start (blocks). */
    public static final float START_HEIGHT = 0.32F;
    /** Tilt of the passport at the start (degrees about the lateral axis); 0 when it lies flat. */
    public static final float START_TILT = 28F;
    /** How far it slides back (towards the traveller) while lifted (blocks). */
    public static final float SLIDE = 0.12F;

    /** Height above the pad, blocks. */
    public static float height(float age) {
        if (age <= 0) return START_HEIGHT;
        if (age < DESCEND) return START_HEIGHT * (1 - easeOut(age / DESCEND));
        if (age < DESCEND + REST) return 0F;
        float t = (age - DESCEND - REST) / LIFT;
        return START_HEIGHT * easeIn(Math.min(1F, t));
    }

    public static float tilt(float age) {
        if (age <= 0) return START_TILT;
        if (age < DESCEND) return START_TILT * (1 - easeOut(age / DESCEND));
        return 0F;
    }

    /** Slide towards the traveller, blocks (0 until it is lifted). */
    public static float slide(float age) {
        float t = (age - DESCEND - REST) / LIFT;
        return t <= 0 ? 0F : SLIDE * easeIn(Math.min(1F, t));
    }

    public static boolean active(float age) { return age >= 0 && age <= TOTAL; }

    private static float easeOut(float t) { float u = 1 - Math.max(0F, Math.min(1F, t)); return 1 - u * u * u; }

    private static float easeIn(float t) { return t * t; }
}
