package io.github.alexpitcher.borderlink.client.officer;

/**
 * Where the passport proxy is while it travels: passenger's hand {@code S} to the counter edge {@code C} (carry 0..0.5), then to the
 * officer's hand {@code H} (carry 0.5..1). Each leg eases with a smoothstep and lifts a little in the middle so the passport arcs
 * instead of sliding. No Minecraft types, so it is unit-tested.
 */
public final class OfficerPath {

    /** Peak height of the arc over a leg, in blocks. */
    public static final double LIFT = 0.08;

    private OfficerPath() {}

    public record Vec(double x, double y, double z) {}

    public static Vec at(double carry, Vec s, Vec c, Vec h) {
        double k = Double.isNaN(carry) ? 0 : Math.max(0, Math.min(1, carry));
        boolean first = k <= 0.5;
        double t = smooth(first ? k / 0.5 : (k - 0.5) / 0.5);
        Vec a = first ? s : c, b = first ? c : h;
        double lift = LIFT * Math.sin(Math.PI * t);
        return new Vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t + lift, a.z + (b.z - a.z) * t);
    }

    /** Progress along the current leg, 0..1 (monotone in {@code carry}). */
    public static double legProgress(double carry) {
        double k = Math.max(0, Math.min(1, carry));
        return smooth(k <= 0.5 ? k / 0.5 : (k - 0.5) / 0.5);
    }

    private static double smooth(double v) {
        double x = Math.max(0, Math.min(1, v));
        return x * x * (3 - 2 * x);
    }
}
