package io.github.alexpitcher.borderlink.core.border;

import java.util.Set;

/**
 * Which records a viewer may read. Decided on the server from the live player, never from the request. A record belongs to the
 * country whose authority ran the checkpoint; a global administrator reads everything, a country administrator only their own countries'.
 */
public record Scope(boolean global, Set<String> countries) {
    public static final Scope NONE = new Scope(false, Set.of());
    public static final Scope ALL = new Scope(true, Set.of());

    public Scope {
        countries = Set.copyOf(countries);
    }

    public static Scope of(boolean global, Set<String> countries) { return global ? ALL : countries.isEmpty() ? NONE : new Scope(false, countries); }

    public boolean allows(BorderEvent e) { return global || countries.contains(e.authorityCountryId()); }

    public boolean allowsCountry(String countryId) { return global || countries.contains(countryId); }

    public boolean any() { return global || !countries.isEmpty(); }
}
