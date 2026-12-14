package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The authority-scoped passport blacklist (#65). Entries are never deleted by lifting or expiry, so history and audit stay readable. */
public final class BlacklistRegistry {

    public static final int MAX = 2000;

    private final Map<UUID, BlacklistedDocument> byId = new LinkedHashMap<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public static BlacklistRegistry of(Collection<BlacklistedDocument> all) {
        BlacklistRegistry r = new BlacklistRegistry();
        for (BlacklistedDocument x : all) r.byId.put(x.id(), x);
        return r;
    }

    public List<BlacklistedDocument> all() { return new ArrayList<>(byId.values()); }

    public Optional<BlacklistedDocument> get(UUID id) { return Optional.ofNullable(byId.get(id)); }

    /** @return false when full, the id exists, or the same authority already has this passport blacklisted and in force at {@code nowMillis} */
    public boolean add(BlacklistedDocument b, long nowMillis) {
        if (byId.size() >= MAX || byId.containsKey(b.id())) return false;
        if (activeFor(b.authorityCountryId(), b.passportId(), nowMillis).isPresent()) return false;
        byId.put(b.id(), b);
        onChange.run();
        return true;
    }

    public boolean lift(UUID id, long nowMillis, String by) {
        BlacklistedDocument b = byId.get(id);
        if (b == null || b.liftedAt() > 0) return false;
        byId.put(id, b.lifted(nowMillis, by));
        onChange.run();
        return true;
    }

    /** The blacklisting in force for this passport at this authority's checkpoints, oldest first, or empty. Other authorities' entries never apply. */
    public Optional<BlacklistedDocument> activeFor(String authorityCountryId, UUID passportId, long nowMillis) {
        if (passportId == null) return Optional.empty();
        for (BlacklistedDocument b : byId.values()) {
            if (b.authorityCountryId().equals(authorityCountryId) && b.passportId().equals(passportId) && b.activeAt(nowMillis)) return Optional.of(b);
        }
        return Optional.empty();
    }

    public void removeCountry(String countryId) {
        int before = byId.size();
        byId.values().removeIf(b -> b.authorityCountryId().equals(countryId));
        if (before != byId.size()) onChange.run();
    }
}
