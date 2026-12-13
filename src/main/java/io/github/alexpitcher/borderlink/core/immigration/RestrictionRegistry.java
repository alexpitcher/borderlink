package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class RestrictionRegistry {

    public static final int MAX = 2000;

    private final Map<UUID, Restriction> byId = new LinkedHashMap<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public static RestrictionRegistry of(Collection<Restriction> all) {
        RestrictionRegistry r = new RestrictionRegistry();
        for (Restriction x : all) r.byId.put(x.id(), x);
        return r;
    }

    public List<Restriction> all() { return new ArrayList<>(byId.values()); }

    public Optional<Restriction> get(UUID id) { return Optional.ofNullable(byId.get(id)); }

    public boolean add(Restriction r) {
        if (byId.size() >= MAX || byId.containsKey(r.id())) return false;
        byId.put(r.id(), r);
        onChange.run();
        return true;
    }

    public boolean lift(UUID id, long nowMillis, String by) {
        Restriction r = byId.get(id);
        if (r == null || r.liftedAt() > 0) return false;
        byId.put(id, r.lifted(nowMillis, by));
        onChange.run();
        return true;
    }

    /** The restriction in force against this person for entry into this country, oldest first, or empty. */
    public Optional<Restriction> activeFor(String countryId, UUID holderId, long nowMillis) {
        for (Restriction r : byId.values()) {
            if (r.countryId().equals(countryId) && r.holderId().equals(holderId) && r.activeAt(nowMillis)) return Optional.of(r);
        }
        return Optional.empty();
    }

    public void removeCountry(String countryId) {
        int before = byId.size();
        byId.values().removeIf(r -> r.countryId().equals(countryId));
        if (before != byId.size()) onChange.run();
    }
}
