package io.github.alexpitcher.borderlink.core.registry;

/** Crossing-record retention. A value of 0 means "unlimited" for that dimension. */
public record Retention(int maxRecords, long maxAgeTicks) {
    public static final Retention UNLIMITED = new Retention(0, 0);

    public Retention {
        if (maxRecords < 0 || maxAgeTicks < 0) throw new IllegalArgumentException("retention must be >= 0");
    }
}
