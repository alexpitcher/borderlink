package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Entry and exit clearances of one person shown together (#137). Nothing is created or inferred about boarding or arrival: every
 * side is a confirmed clearance already in the ledger, and a side that has no partner is shown as such.
 *
 * <p>Pairing, in this order:
 * <ol>
 *   <li>the same non-empty journey id (supplied by a {@link JourneyCorrelator}): {@link Basis#JOURNEY};</li>
 *   <li>an entry into country X and the same person's next departure from X, as long as they are not on different journey ids and
 *       the person did not enter X again in between: {@link Basis#STAY} (a stay, not a claim about one trip).</li>
 * </ol>
 * An entry with no later departure, and a departure with no earlier entry, are {@link Basis#NONE}.
 */
public final class Stays {

    private Stays() {}

    public enum Basis { JOURNEY, STAY, NONE }

    /** One row: at least one of {@code entry} and {@code exit} is not null. {@code position} is the ledger position of the later side (newest has the highest). */
    public record Stay(BorderEvent entry, BorderEvent exit, Basis basis, int position) {}

    /** @param events the person's completed, direction-known clearances, oldest first. @return the stays, newest first. */
    public static List<Stay> pair(List<BorderEvent> events) {
        int n = events.size();
        int[] partner = new int[n];
        java.util.Arrays.fill(partner, -1);
        Basis[] how = new Basis[n];
        Set<Integer> used = new HashSet<>();

        for (int i = 0; i < n; i++) {
            BorderEvent e = events.get(i);
            if (e.clearance() != Clearance.ENTRY || e.journeyId().isEmpty()) continue;
            for (int j = i + 1; j < n; j++) {
                BorderEvent d = events.get(j);
                if (d.clearance() == Clearance.DEPARTURE && !used.contains(j) && d.journeyId().equals(e.journeyId())) {
                    partner[i] = j; how[i] = Basis.JOURNEY; used.add(i); used.add(j);
                    break;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            BorderEvent e = events.get(i);
            if (e.clearance() != Clearance.ENTRY || used.contains(i) || e.toCountryId().isEmpty()) continue;
            for (int j = i + 1; j < n; j++) {
                BorderEvent d = events.get(j);
                if (d.clearance() == Clearance.ENTRY && d.toCountryId().equals(e.toCountryId())) break;     // entered again: the earlier stay has no recorded exit
                if (d.clearance() != Clearance.DEPARTURE || used.contains(j) || !d.fromCountryId().equals(e.toCountryId())) continue;
                if (!e.journeyId().isEmpty() && !d.journeyId().isEmpty() && !e.journeyId().equals(d.journeyId())) continue;   // known to be different journeys
                partner[i] = j; how[i] = Basis.STAY; used.add(i); used.add(j);
                break;
            }
        }

        List<Stay> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BorderEvent e = events.get(i);
            if (partner[i] >= 0) out.add(new Stay(e, events.get(partner[i]), how[i], partner[i]));
            else if (!used.contains(i)) out.add(e.clearance() == Clearance.ENTRY ? new Stay(e, null, Basis.NONE, i) : new Stay(null, e, Basis.NONE, i));
        }
        out.sort((a, b) -> Integer.compare(b.position(), a.position()));
        return out;
    }
}
