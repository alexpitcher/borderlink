package io.github.alexpitcher.borderlink.core.immigration;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Evidence-aware overstay information.
 *
 * <p>BorderLink records only what happened at its gates. A person whose latest cleared event is an entry whose permitted stay has
 * ended, with no cleared event since, is <em>possibly</em> past their permitted stay: they may have left by a route BorderLink
 * cannot see, logged off, died, or never returned. So this never says "is in the country", only "no recorded departure", and nothing
 * here punishes anyone. Pure; the viewer's {@link Scope} decides which alerts are visible, but <em>any</em> later cleared event
 * suppresses an alert so that a departure recorded by another authority is not ignored.
 *
 * @param entryEvent the cleared entry the stay belongs to
 */
public record StayWatch(UUID playerId, String playerName, String countryId, UUID entryEvent, long enteredAtMillis, long stayUntilMillis, String basis) {

    /** Possible overstays visible to {@code scope}, most overdue first. {@code only} limits the result to one person (null: everyone). */
    public static List<StayWatch> find(List<BorderEvent> oldestFirst, Scope scope, long nowMillis, UUID only) {
        Map<UUID, BorderEvent> latest = new HashMap<>();
        for (BorderEvent e : oldestFirst) {
            if (e.outcome() != Outcome.CLEARED) continue;
            if (only != null && !e.playerId().equals(only)) continue;
            latest.put(e.playerId(), e);
        }
        List<StayWatch> out = new ArrayList<>();
        for (BorderEvent e : latest.values()) {
            if (e.stayUntilMillis() <= 0 || nowMillis < e.stayUntilMillis() || !scope.allows(e)) continue;
            String name = e.playerName();
            out.add(new StayWatch(e.playerId(), name, e.authorityCountryId(), e.id(), e.epochMillisUtc(), e.stayUntilMillis(), e.basis()));
        }
        out.sort(Comparator.comparingLong(StayWatch::stayUntilMillis).thenComparing(StayWatch::playerName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }
}
