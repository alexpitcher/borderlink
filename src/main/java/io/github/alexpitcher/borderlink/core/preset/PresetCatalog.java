package io.github.alexpitcher.borderlink.core.preset;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The presets currently on offer, merged from every source. Immutable once built.
 *
 * <p>Merge rules (the same for every server, so a datapack author can rely on them):
 * <ol>
 *   <li>Addon-registered presets are the base layer.</li>
 *   <li>Datapack presets (including BorderLink's own bundled ones, which are an ordinary datapack) override an addon preset
 *       with the same id.</li>
 *   <li>A datapack may hide a preset by shipping {@code {"disabled": true}} under its id, whichever layer defined it.</li>
 *   <li>Two addons registering the same id: the first registration wins and the clash is reported as a problem.</li>
 * </ol>
 */
public final class PresetCatalog {

    public static final PresetCatalog EMPTY = new PresetCatalog(Map.of(), List.of());

    private final Map<String, CountryPreset> byId;
    private final List<String> problems;

    private PresetCatalog(Map<String, CountryPreset> byId, List<String> problems) {
        this.byId = byId;
        this.problems = List.copyOf(problems);
    }

    /** Sorted by display name, then id. */
    public List<CountryPreset> all() {
        List<CountryPreset> out = new ArrayList<>(byId.values());
        out.sort(Comparator.comparing((CountryPreset p) -> p.country().displayName().toLowerCase(java.util.Locale.ROOT)).thenComparing(CountryPreset::id));
        return out;
    }

    public Optional<CountryPreset> get(String id) { return Optional.ofNullable(byId.get(id)); }

    /** Clashes and other non-fatal issues found while merging, for the server log. */
    public List<String> problems() { return problems; }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private final Map<String, CountryPreset> addon = new LinkedHashMap<>();
        private final Map<String, CountryPreset> datapack = new LinkedHashMap<>();
        private final Set<String> disabled = new HashSet<>();
        private final List<String> problems = new ArrayList<>();

        /** Addon registration (base layer). */
        public Builder addon(CountryPreset p) {
            CountryPreset prev = addon.putIfAbsent(p.id(), p);
            if (prev != null) problems.add("preset '" + p.id() + "' registered by '" + p.source() + "' ignored: already registered by '" + prev.source() + "'");
            return this;
        }

        /** Datapack preset (overrides the addon layer). */
        public Builder datapack(CountryPreset p) {
            datapack.put(p.id(), p);
            return this;
        }

        /** A datapack asked for this id to be hidden. */
        public Builder disable(String id) {
            disabled.add(id);
            return this;
        }

        public Builder problem(String message) {
            problems.add(message);
            return this;
        }

        public PresetCatalog build() {
            Map<String, CountryPreset> merged = new LinkedHashMap<>(addon);
            merged.putAll(datapack);
            merged.keySet().removeAll(disabled);
            return new PresetCatalog(Map.copyOf(merged), problems);
        }
    }
}
