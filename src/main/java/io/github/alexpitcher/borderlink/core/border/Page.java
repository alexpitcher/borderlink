package io.github.alexpitcher.borderlink.core.border;

import java.util.List;

/** One window of a larger result: {@code rows} (at most the requested limit), the {@code total} that matched, and where the window starts. */
public record Page<T>(List<T> rows, int total, int offset) {
    public Page { rows = List.copyOf(rows); }

    public static <T> Page<T> empty() { return new Page<>(List.of(), 0, 0); }
}
