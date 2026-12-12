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

    /** Copy with a country added or replaced. */
    public Definitions withCountry(Country c) {
        Map<String, Country> m = new TreeMap<>(countries);
        m.put(c.id(), c);
        return new Definitions(m, checkpoints);
    }

    public Definitions withoutCountry(String id) {
        Map<String, Country> m = new TreeMap<>(countries);
        m.remove(id);
        return new Definitions(m, checkpoints);
    }

    /** Copy with a checkpoint added or replaced. */
    public Definitions withCheckpoint(Checkpoint c) {
        Map<String, Checkpoint> m = new TreeMap<>(checkpoints);
        m.put(c.id(), c);
        return new Definitions(countries, m);
    }

    public Definitions withoutCheckpoint(String id) {
        Map<String, Checkpoint> m = new TreeMap<>(checkpoints);
        m.remove(id);
        return new Definitions(countries, m);
    }

    /** Sorted by id. */
    public Map<String, Country> countries() { return countries; }

    /** Sorted by id. */
    public Map<String, Checkpoint> checkpoints() { return checkpoints; }
}
