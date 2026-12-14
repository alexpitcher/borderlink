package io.github.alexpitcher.borderlink.block;

/**
 * The slim status LED on a booth's door piers. Pure and shared by the server (which decides the lane's {@link #mode} from the controller's
 * status) and the client renderer (which turns mode + the synced door phase into a colour). Fixed operational colours only, never a country accent.
 * <ul>
 *   <li>green: passage is available or authorised (door open);</li>
 *   <li>amber: occupied, waiting, moving or processing; the passport check pulses gently;</li>
 *   <li>red: closed, refused, out of service or emergency.</li>
 * </ul>
 * The overhead sign and the reader's pictograms carry the same state in words and shapes, so the colour is never the only signal.
 */
public final class GateLed {
    private GateLed() {}

    /** Derive the colour from the door's own phase. */
    public static final int AUTO = 0;
    /** The passport is being verified: amber, pulsing. */
    public static final int PROCESSING = 1;
    /** Refused, out of service, closed by an operator or emergency: red. */
    public static final int REFUSED = 2;
    /** Occupied or waiting (one at a time, closing, timed out...): amber, steady. */
    public static final int BUSY = 3;
    /** A staffed booth's officer has approved the passenger and is handing the passport back; the gate is about to open: green. */
    public static final int GRANTED = 4;
    /** Security alarm (#65): red, flashing (distinct from every steady or breathing state). Set by the lane while its alarm runs, never derived from the status key. */
    public static final int ALARM = 5;
    /** The same alarm in reduced-flash mode: a steady red. */
    public static final int ALARM_STEADY = 6;

    public static final int GREEN = 0x3CFF78, AMBER = 0xFFAA28, RED = 0xFF3C32;

    public record Colour(int rgb, boolean pulse, boolean flash) {
        public Colour(int rgb, boolean pulse) { this(rgb, pulse, false); }
    }

    /** The lane-wide mode for the controller's status key and phase. */
    public static int mode(String statusKey, String phase) {
        if (statusKey.startsWith("borderlink.denial.")) return REFUSED;
        String name = statusKey.startsWith("borderlink.status.") ? statusKey.substring("borderlink.status.".length()) : statusKey;
        if ("OUT_OF_SERVICE".equals(phase) || "EMERGENCY".equals(phase)) return REFUSED;
        return switch (name) {
            case "out_of_service", "closed_by_admin", "closed_by_schedule", "maintenance", "unstaffed", "emergency", "security_hold" -> REFUSED;
            case "checking" -> PROCESSING;
            case "closing", "timed_out", "one_at_a_time", "busy", "return_to_entrance", "please_exit_entrance", "interrupted" -> BUSY;
            default -> AUTO;
        };
    }

    public static Colour colour(int mode, DoorPhase phase) {
        return switch (mode) {
            case PROCESSING -> new Colour(AMBER, true);
            case REFUSED -> new Colour(RED, false);
            case ALARM -> new Colour(RED, false, true);
            case ALARM_STEADY -> new Colour(RED, false);
            case BUSY -> new Colour(AMBER, false);
            case GRANTED -> new Colour(GREEN, false);
            default -> switch (phase) {
                case OPEN -> new Colour(GREEN, false);
                case CLOSED -> new Colour(RED, false);
                default -> new Colour(AMBER, false);
            };
        };
    }

    /**
     * Brightness of the alarm flash on the client animation clock ({@code AnimationClock.now}, never the world clock: see its notes): bright for the first
     * half of each cycle, dim (never off) for the second. Lights and LEDs on one client read the same clock, so they flash together.
     */
    public static float flash(float clockTicks, int periodTicks) {
        float p = Math.max(2, periodTicks);
        float ph = clockTicks % p;
        if (ph < 0) ph += p;
        return ph < p / 2 ? 1F : 0.28F;
    }

    /** Brightness multiplier (0.45..1) of the pulse at a client time in milliseconds; a gentle ~1.6 s breath. */
    public static float pulse(long millis) {
        return (float) (0.725 + 0.275 * Math.sin(millis / 1000.0 * Math.PI * 2 / 1.6));
    }
}
