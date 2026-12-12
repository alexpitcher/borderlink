package io.github.alexpitcher.borderlink.core.model;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Immutable snapshot of all loaded country and checkpoint definitions (datapack-driven, reloadable). */
public final class Definitions {
    public static final Definitions EMPTY = new Definitions(Map.of(), Map.of());

    private final Map<String, Country> countries;
    private final Map<String, Checkpoint> checkpoints;

    public Definitions(Map<String, Country> countries, Map<String, Checkpoint> checkpoints) {
        this.countries = Collections.unmodifiableMap(new TreeMap<>(countries));
        this.checkpoints = Collections.unmodifiableMap(new TreeMap<>(checkpoints));
    }

    public Optional<Country> country(String id) {
        return Optional.ofNullable(id == null ? null : countries.get(id));
    }

    public Optional<Checkpoint> checkpoint(String id) {
        return Optional.ofNullable(id == null ? null : checkpoints.get(id));
    }

    /** Sorted by id. */
    public Map<String, Country> countries() { return countries; }

    /** Sorted by id. */
    public Map<String, Checkpoint> checkpoints() { return checkpoints; }
}
