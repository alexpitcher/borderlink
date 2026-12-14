package io.github.alexpitcher.borderlink.core.booth;

/**
 * The officer's manual inspection as a pure function of time, so the server, the client renderer and the tests agree on one script.
 *
 * <p>The server only ever says <em>when</em> an inspection started and whether it was a {@linkplain Plan#quickRefusal quick refusal}; the
 * client derives every pose from {@code age} (ticks since the start, fractional with the render partial tick). Nothing here decides
 * anything: the verdict comes from the lane's {@code GateMachine} and is only <em>shown</em> by the stamp.
 */
public final class Choreography {

    private Choreography() {}

    public enum Stage { IDLE, HANDOVER, INSPECT, STAMP, GIVE_BACK }

    /** What the lane has decided, as shown by the stamp. */
    public enum Verdict {
        PENDING, APPROVED, REFUSED;

        public static Verdict of(int id) { return id == 1 ? APPROVED : id == 2 ? REFUSED : PENDING; }
        public int id() { return ordinal(); }
    }

    /** Lengths of the stages of one inspection. INSPECT is 0 for a quick refusal (a document that is wrong at a glance). */
    public record Plan(int handover, int inspect, int stamp, int giveBack) {

        public static Plan accepted(BoothTimings t) { return new Plan(t.handoverTicks(), t.inspectTicks(), t.stampTicks(), t.giveBackTicks()); }

        /** A refusal at the reader stage: no inspection, straight to the stamp. */
        public static Plan quickRefusal(BoothTimings t) { return new Plan(t.handoverTicks(), 0, t.stampTicks(), t.giveBackTicks()); }

        public int total() { return handover + inspect + stamp + giveBack; }

        /** Age at which the stamp lands on the page. */
        public float impactAge() { return handover + inspect + stamp * IMPACT_AT; }
    }

    /** Fraction of the stamp stage at which the stamp hits the page. */
    public static final float IMPACT_AT = 0.6F;

    /**
     * One instant of the inspection.
     *
     * @param stage    which part of the script this is; IDLE before the start and after the end
     * @param carry    where the passport proxy is: 0 in the passenger's hand, 1 in the officer's hand
     * @param reach    how far the officer's passport arm is extended towards the counter (0 at the side, 1 fully out)
     * @param pages    how open the passport is, 0 closed .. 1 open
     * @param flip     page-turn phase while inspecting (0..1, repeating); 0 otherwise
     * @param lookDown how far the officer's head is bowed over the document
     * @param raise    the stamp arm: 0 at rest, 1 raised, then down onto the page at the impact
     * @param engage   how far the stamp hand is out over the page (0 at the side, 1 on the pad), independent of the raising
     * @param marked   the stamp has landed (the verdict is on the page)
     */
    public record Frame(Stage stage, float carry, float reach, float pages, float flip, float lookDown, float raise, float engage, boolean marked) {
        public boolean visible() { return stage != Stage.IDLE; }
    }

    public static final Frame IDLE = new Frame(Stage.IDLE, 0, 0, 0, 0, 0, 0, 0, false);

    public static Frame at(Plan p, float age) {
        if (age < 0 || age >= p.total()) return IDLE;
        float t = age;
        if (t < p.handover()) {
            float q = t / p.handover();
            return new Frame(Stage.HANDOVER, ease(q), smooth((q - 0.3F) / 0.7F), 0, 0, 0.15F * q, 0, 0, false);
        }
        t -= p.handover();
        if (t < p.inspect()) {
            float q = t / p.inspect();
            float open = smooth(q * 5F);
            float flips = Math.max(1, p.inspect() / 20);
            float flip = open < 1 ? 0 : (q * flips) % 1F;
            return new Frame(Stage.INSPECT, 1, 1 - 0.65F * smooth(q * 4F), open, flip, 0.15F + 0.55F * smooth(q * 3F), 0, smooth((q - 0.7F) / 0.3F), false);
        }
        t -= p.inspect();
        if (t < p.stamp()) {
            float q = t / p.stamp();
            float raise = q < 0.4F ? smooth(q / 0.4F) : q < IMPACT_AT ? 1 - smooth((q - 0.4F) / (IMPACT_AT - 0.4F)) : 0;
            float engage = p.inspect() == 0 ? smooth(q / 0.4F) : 1;   // a quick refusal reaches for the stamp as the stage begins
            return new Frame(Stage.STAMP, 1, 0.35F, 1, 0, 0.7F, raise, engage, q >= IMPACT_AT);
        }
        t -= p.stamp();
        float q = t / p.giveBack();
        // The officer closes the passport and holds it out; it travels back to the passenger as the arm extends, then the arm drops.
        return new Frame(Stage.GIVE_BACK, 1 - ease(q), q < 0.5F ? 0.35F + 0.65F * smooth(q / 0.5F) : 1 - smooth((q - 0.5F) / 0.5F) * 0.85F,
                1 - smooth(q * 2.5F), 0, 0.7F * (1 - smooth(q)), 0, 1 - smooth(q * 2F), true);
    }

    private static float clamp(float v) { return v < 0 ? 0 : Math.min(v, 1); }

    private static float smooth(float v) { float x = clamp(v); return x * x * (3 - 2 * x); }

    private static float ease(float v) { return smooth(v); }
}
