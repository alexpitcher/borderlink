package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The authoritative store of issued authorizations. Server thread only; mutations notify the persistence layer. */
public final class AuthorizationRegistry {

    private final Map<UUID, Authorization> byId = new LinkedHashMap<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public static AuthorizationRegistry of(Collection<Authorization> all) {
        AuthorizationRegistry r = new AuthorizationRegistry();
        for (Authorization a : all) r.byId.put(a.id(), a);
        return r;
    }

    public Optional<Authorization> get(UUID id) { return Optional.ofNullable(id == null ? null : byId.get(id)); }

    public List<Authorization> all() { return Collections.unmodifiableList(new ArrayList<>(byId.values())); }

    public int size() { return byId.size(); }

    public List<Authorization> forHolder(UUID holderId) {
        List<Authorization> out = new ArrayList<>();
        for (Authorization a : byId.values()) if (a.holderId().equals(holderId)) out.add(a);
        return out;
    }

    public List<Authorization> issuedBy(String countryId) {
        List<Authorization> out = new ArrayList<>();
        for (Authorization a : byId.values()) if (a.issuerCountryId().equals(countryId)) out.add(a);
        return out;
    }

    public void add(Authorization a) {
        if (byId.putIfAbsent(a.id(), a) == null) onChange.run();
    }

    /** @return true if the authorization existed and is now revoked (already revoked: false, nothing changes) */
    public boolean revoke(UUID id, long nowMillis, String by, String reason) {
        Authorization a = byId.get(id);
        if (a == null || a.revokedAt() > 0) return false;
        byId.put(id, a.revoked(nowMillis, by, reason));
        onChange.run();
        return true;
    }

    /**
     * Count one completed entry. Idempotent per transaction id, so replaying a save, a repeated effect or a reconciliation
     * after a restart can never use up a second entry.
     * @return true if this call consumed an entry
     */
    public boolean consume(UUID id, UUID txId) {
        Authorization a = byId.get(id);
        if (a == null || a.hasConsumed(txId)) return false;
        byId.put(id, a.consumed(txId));
        onChange.run();
        return true;
    }

    /** The country is gone: its authorizations go with it. */
    public int removeIssuer(String countryId) {
        int before = byId.size();
        byId.values().removeIf(a -> a.issuerCountryId().equals(countryId));
        if (byId.size() != before) onChange.run();
        return before - byId.size();
    }
}
