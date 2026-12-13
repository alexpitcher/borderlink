package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Look;

import java.util.Locale;
import java.util.function.Function;

/**
 * The wayfinding part of an overhead lane sign beyond its state: which passports the lane is configured for, and its lane number.
 * Both come only from real configuration (the checkpoint's {@code eligibleNationalities}, and an administrator-set lane label on the
 * reader); nothing is guessed from a flag or a position. It is a public, bounded presentation: no passport, name, decision or
 * transaction is ever part of it, and it says nothing about whether a particular traveller qualifies.
 *
 * @param category  what the lane is configured for
 * @param eligible  the one country when {@code category == COUNTRY} (for its name and flag), else null
 * @param lane      the lane number/label, or "" when none is configured (or a loaded duplicate nearby makes it ambiguous; not a global uniqueness guarantee)
 */
// The category is a passport-lane filter, not an immigration guarantee. Where documents are optional,
// PolicyEngine can admit anonymous travellers despite a document mismatch; show only the neutral status and lane label.
public record OverheadInfo(Category category, Look eligible, String lane) {

    public enum Category {
        /** Not configured / not linked: no category line. */
        NONE,
        /** The checkpoint admits every nationality ("all passports"). */
        ALL,
        /** Exactly one issuing country is configured. */
        COUNTRY,
        /** Several countries are configured: a neutral "selected passports". */
        GROUP
    }

    public static final OverheadInfo NONE = new OverheadInfo(Category.NONE, null, "");

    public static final int MAX_LANE_LABEL = 3;

    public OverheadInfo {
        lane = lane == null ? "" : lane;
    }

    /** A lane label is 1..3 letters or digits (it must stay legible in a tile); anything else is refused. */
    public static String cleanLabel(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > MAX_LANE_LABEL) return null;
        for (char c : s.toCharArray()) if (!(c >= '0' && c <= '9') && !(c >= 'A' && c <= 'Z')) return null;
        return s;
    }

    public static OverheadInfo of(Checkpoint cp, Function<String, Look> countryLook, String lane) {
        return of(cp, countryLook, lane, true);
    }

    public static OverheadInfo of(Checkpoint cp, Function<String, Look> countryLook, String lane, boolean documentRequired) {
        if (cp == null || !documentRequired) return new OverheadInfo(Category.NONE, null, lane);
        var eligible = cp.eligibleNationalities();
        if (eligible.isEmpty()) return new OverheadInfo(Category.ALL, null, lane);
        if (eligible.size() == 1) {
            Look l = countryLook.apply(eligible.iterator().next());
            return l == null ? new OverheadInfo(Category.GROUP, null, lane) : new OverheadInfo(Category.COUNTRY, l, lane);
        }
        return new OverheadInfo(Category.GROUP, null, lane);
    }
}
