package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Objects;

/**
 * One immigration rule.
 *
 * @param stayDays     permitted stay per entry in real (UTC) days; {@code 0} = no limit. Only meaningful for
 *                     {@link Access#FREE_MOVEMENT} and {@link Access#VISA_FREE}; authorizations carry their own stay.
 * @param transitHours when positive, a traveller who would otherwise need an ETA or visa may pass through for this many
 *                     real hours without one (transit only; no stay)
 */
public record Rule(Access access, int stayDays, int transitHours) {

    public static final int MAX_STAY_DAYS = 3650;
    public static final int MAX_TRANSIT_HOURS = 720;

    public Rule {
        Objects.requireNonNull(access, "access");
        if (stayDays < 0 || stayDays > MAX_STAY_DAYS) throw new IllegalArgumentException("stayDays must be 0.." + MAX_STAY_DAYS);
        if (transitHours < 0 || transitHours > MAX_TRANSIT_HOURS) throw new IllegalArgumentException("transitHours must be 0.." + MAX_TRANSIT_HOURS);
    }

    public static Rule of(Access access) { return new Rule(access, 0, 0); }

    public static Rule of(Access access, int stayDays) { return new Rule(access, stayDays, 0); }

    public boolean unlimitedStay() { return stayDays == 0; }

    /** Negative when {@code a} is more favourable: better access first, then the longer stay (no limit is longest). */
    public static int compareFavourability(Rule a, Rule b) {
        if (a.access != b.access) return Integer.compare(a.access.ordinal(), b.access.ordinal());
        return Integer.compare(stayKey(b), stayKey(a));
    }

    private static int stayKey(Rule r) { return r.stayDays == 0 ? Integer.MAX_VALUE : r.stayDays; }
}
