package io.github.alexpitcher.borderlink.core.territory;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Works out which country owns a piece of equipment from where it stands. Pure functions of the territory map: nothing
 * here scans the world, and results change only when the map or the equipment changes.
 */
public final class Jurisdiction {

    private Jurisdiction() {}

    /** How a gate relates to the map. */
    public enum Kind {
        /** Two different countries on its two sides: a real border crossing. */
        BORDER,
        /** Both sides are the same country: not a border, so the gate stays disabled until moved. */
        DOMESTIC,
        /** Neither side is inside any country. */
        OUTSIDE,
        /** Exactly one side is inside a country: the admin must say which country is on the other side. */
        AMBIGUOUS
    }

    /**
     * @param from     country travellers come from (BORDER), or the known side's country (AMBIGUOUS/DOMESTIC), else empty
     * @param to       country travellers enter (BORDER), else empty
     * @param knownIsEntrySide for AMBIGUOUS: true when the claimed side is the side travellers come from
     * @param byOverride true when an admin's explicit choice decided it
     */
    public record GateResult(Kind kind, String from, String to, boolean knownIsEntrySide, boolean byOverride) {
        public boolean isBorder() { return kind == Kind.BORDER; }
    }

    /** The country at a kiosk/terminal position, if any. */
    public static Optional<String> countryAt(TerritoryRegistry map, String dimension, int x, int z) {
        return map.countryAt(dimension, x, z);
    }

    /**
     * @param entryX/entryZ a block column just outside the entry door (where travellers wait)
     * @param exitX/exitZ   a block column just beyond the exit door (where travellers arrive)
     * @param countryExists used to ignore an override that names a country which no longer exists
     */
    public static GateResult gate(TerritoryRegistry map, Equipment gate, int entryX, int entryZ, int exitX, int exitZ,
                                  Predicate<String> countryExists) {
        if (gate.hasOverride() && !gate.fromOverride().equals(gate.toOverride())
                && countryExists.test(gate.fromOverride()) && countryExists.test(gate.toOverride())) {
            return new GateResult(Kind.BORDER, gate.fromOverride(), gate.toOverride(), true, true);
        }
        Optional<String> in = map.countryAt(gate.dimension(), entryX, entryZ);
        Optional<String> out = map.countryAt(gate.dimension(), exitX, exitZ);
        if (in.isPresent() && out.isPresent()) {
            return in.get().equals(out.get())
                    ? new GateResult(Kind.DOMESTIC, in.get(), "", true, false)
                    : new GateResult(Kind.BORDER, in.get(), out.get(), true, false);
        }
        if (in.isPresent()) return new GateResult(Kind.AMBIGUOUS, in.get(), "", true, false);
        if (out.isPresent()) return new GateResult(Kind.AMBIGUOUS, out.get(), "", false, false);
        return new GateResult(Kind.OUTSIDE, "", "", true, false);
    }
}
