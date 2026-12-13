package io.github.alexpitcher.borderlink.core.border;

import java.util.List;

/**
 * One person's travel statistics, derived only from observed, completed clearances in the {@link BorderLedger} (outcome CLEARED).
 * Refusals, interrupted and abandoned attempts are not travel and are never counted; nor is anything inferred (a departure is
 * not assumed to have been followed by an arrival, and an entry is not assumed to follow a departure).
 *
 * @param entries      completed ENTRY clearances (the authority was the destination)
 * @param departures   completed DEPARTURE clearances
 * @param unclassified completed clearances whose direction was never recorded (migrated records): counted, never given a direction
 * @param undated      completed clearances with no known UTC time: counted, never given a date
 * @param firstMillis  UTC time of the earliest dated one, or {@link BorderEvent#UNKNOWN_TIME}
 * @param lastMillis   UTC time of the latest dated one, or {@link BorderEvent#UNKNOWN_TIME}
 * @param visited      countries entered, most recently first (undated visits last): a country appears once with how many times it was entered
 */
public record TravelSummary(int entries, int departures, int unclassified, int undated, long firstMillis, long lastMillis, List<Visit> visited) {

    /** @param lastMillis UTC time of the latest dated entry, or {@link BorderEvent#UNKNOWN_TIME} when none of them is dated */
    public record Visit(String countryId, int entries, long lastMillis) {}

    public TravelSummary { visited = List.copyOf(visited); }

    public static final TravelSummary EMPTY = new TravelSummary(0, 0, 0, 0, BorderEvent.UNKNOWN_TIME, BorderEvent.UNKNOWN_TIME, List.of());
}
