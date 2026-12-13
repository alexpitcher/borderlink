package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * How a country issues one kind of authorization. Applicants who are eligible get it automatically, with no approval step.
 * All durations are real (UTC) time: they do not depend on the in-game day length, the world's tick count or restarts.
 *
 * @param validityDays real days the authorization can be used within, from issue
 * @param stayDays     real days the holder may stay after each entry; 0 = no limit (e.g. residence)
 * @param entries      1 = single entry, 2..{@value #MAX_ENTRIES} = that many entries, 0 = unlimited entries
 * @param eligible     nationalities that may apply; empty = every nationality the policy requires this kind of authorization of
 */
public record Offer(boolean enabled, int validityDays, int stayDays, int entries, Set<String> eligible) {

    public static final int MAX_ENTRIES = 99;
    public static final int MAX_VALIDITY_DAYS = 3650;

    public Offer {
        if (validityDays < 1 || validityDays > MAX_VALIDITY_DAYS) throw new IllegalArgumentException("validityDays must be 1.." + MAX_VALIDITY_DAYS);
        if (stayDays < 0 || stayDays > Rule.MAX_STAY_DAYS) throw new IllegalArgumentException("stayDays must be 0.." + Rule.MAX_STAY_DAYS);
        if (entries < 0 || entries > MAX_ENTRIES) throw new IllegalArgumentException("entries must be 0.." + MAX_ENTRIES);
        eligible = Collections.unmodifiableSet(new TreeSet<>(eligible));
    }

    public static Offer disabled(int validityDays, int stayDays, int entries) { return new Offer(false, validityDays, stayDays, entries, Set.of()); }

    public Offer withEnabled(boolean e) { return new Offer(e, validityDays, stayDays, entries, eligible); }

    public boolean singleEntry() { return entries == 1; }
}
