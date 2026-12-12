package io.github.alexpitcher.borderlink.core.territory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who administers which country, in addition to the server operators who administer all of them. A country administrator
 * may reshape their own country's territory, edit its configuration and settings, set up the equipment standing in it and
 * name co-administrators; they cannot touch another country or create or delete countries. Pure data: the server decides
 * who is acting, this only remembers the grants. Holds only UUIDs and the name at the time of the grant.
 */
public final class CountryAdmins {

    public static final int MAX_PER_COUNTRY = 32;

    public record Admin(UUID id, String name) {}

    private final Map<String, Map<UUID, String>> byCountry = new LinkedHashMap<>();
    private Runnable changeListener = () -> {};

    public void setChangeListener(Runnable r) { this.changeListener = r; }

    public List<Admin> of(String countryId) {
        List<Admin> out = new ArrayList<>();
        for (var e : byCountry.getOrDefault(countryId, Map.of()).entrySet()) out.add(new Admin(e.getKey(), e.getValue()));
        return out;
    }

    public boolean isAdmin(String countryId, UUID player) {
        return byCountry.getOrDefault(countryId, Map.of()).containsKey(player);
    }

    /** Every country this player administers. */
    public Set<String> countriesOf(UUID player) {
        Set<String> out = new LinkedHashSet<>();
        for (var e : byCountry.entrySet()) if (e.getValue().containsKey(player)) out.add(e.getKey());
        return out;
    }

    /** @return false when already an administrator or the country is at the limit */
    public boolean add(String countryId, UUID player, String name) {
        if (restoreAdd(countryId, player, name)) {
            changeListener.run();
            return true;
        }
        return false;
    }

    public boolean remove(String countryId, UUID player) {
        Map<UUID, String> m = byCountry.get(countryId);
        if (m == null || m.remove(player) == null) return false;
        if (m.isEmpty()) byCountry.remove(countryId);
        changeListener.run();
        return true;
    }

    /** The country is gone: so are its grants. */
    public void removeCountry(String countryId) {
        if (byCountry.remove(countryId) != null) changeListener.run();
    }

    /** Load from storage without notifying. */
    public boolean restoreAdd(String countryId, UUID player, String name) {
        Map<UUID, String> m = byCountry.computeIfAbsent(countryId, k -> new LinkedHashMap<>());
        if (m.containsKey(player) || m.size() >= MAX_PER_COUNTRY) {
            if (m.isEmpty()) byCountry.remove(countryId);
            return false;
        }
        m.put(player, name);
        return true;
    }

    public Set<String> countries() { return new LinkedHashSet<>(byCountry.keySet()); }
}
