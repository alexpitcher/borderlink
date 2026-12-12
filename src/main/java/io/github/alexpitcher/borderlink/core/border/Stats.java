package io.github.alexpitcher.borderlink.core.border;

import java.util.List;

/**
 * Overview figures computed on the server over the records the viewer may see. Periods are rolling windows ending now (UTC),
 * and {@code daily} is one bucket per UTC day, oldest first. Records without a known time are not counted into any period
 * (they are reported as {@code undated}); nothing is guessed.
 */
public record Stats(List<Period> periods, List<Day> daily, int undated, int total) {
    public Stats {
        periods = List.copyOf(periods);
        daily = List.copyOf(daily);
    }

    /** @param travellers distinct players among the events of the window */
    public record Period(int days, int cleared, int refused, int interrupted, int abandoned, int entries, int departures, int travellers) {
        public int attempts() { return cleared + refused + interrupted + abandoned; }
    }

    /** @param dayStartMillis start of the UTC day */
    public record Day(long dayStartMillis, int cleared, int refused, int other) {}
}
