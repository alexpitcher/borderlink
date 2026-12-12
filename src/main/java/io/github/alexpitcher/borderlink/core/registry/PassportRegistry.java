package io.github.alexpitcher.borderlink.core.registry;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * In-memory authority for issued passports. Mutations call the change listener so the persistence layer can mark
 * itself dirty. Single-threaded by contract: all access happens on the server thread.
 */
public final class PassportRegistry {

    private final Map<UUID, PassportRecord> byId = new LinkedHashMap<>();
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable listener) {
        this.onChange = listener == null ? () -> {} : listener;
    }

    public static PassportRegistry of(Collection<PassportRecord> records) {
        PassportRegistry r = new PassportRegistry();
        for (PassportRecord rec : records) {
            r.byId.put(rec.id(), rec);
        }
        return r;
    }

    public Optional<PassportRecord> get(UUID id) {
        return Optional.ofNullable(id == null ? null : byId.get(id));
    }

    public List<PassportRecord> all() {
        return Collections.unmodifiableList(new ArrayList<>(byId.values()));
    }

    public int size() {
        return byId.size();
    }

    public List<PassportRecord> forHolder(UUID holderId) {
        List<PassportRecord> out = new ArrayList<>();
        for (PassportRecord r : byId.values()) {
            if (r.holderId().equals(holderId)) out.add(r);
        }
        return out;
    }

    public Optional<PassportRecord> activeFor(UUID holderId, String countryId) {
        for (PassportRecord r : byId.values()) {
            if (r.status() == PassportStatus.ACTIVE && r.holderId().equals(holderId) && r.countryId().equals(countryId)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    /**
     * Issue a new passport. Fails (empty) if the holder already has an active one for this country; use
     * {@link #replace} for that.
     */
    public Optional<PassportRecord> issue(UUID newId, UUID holderId, String holderName, Country country, long nowTick) {
        if (activeFor(holderId, country.id()).isPresent() || byId.containsKey(newId)) return Optional.empty();
        PassportRecord rec = create(newId, holderId, holderName, country, nowTick);
        byId.put(rec.id(), rec);
        onChange.run();
        return Optional.of(rec);
    }

    /** Supersede any active passport for (holder, country) and issue a fresh one. Atomic from the caller's view. */
    public Optional<PassportRecord> replace(UUID newId, UUID holderId, String holderName, Country country, long nowTick) {
        if (byId.containsKey(newId)) return Optional.empty();
        for (PassportRecord r : forHolder(holderId)) {
            if (r.status() == PassportStatus.ACTIVE && r.countryId().equals(country.id())) {
                byId.put(r.id(), r.withStatus(PassportStatus.REPLACED, nowTick, "replaced by " + newId));
            }
        }
        PassportRecord rec = create(newId, holderId, holderName, country, nowTick);
        byId.put(rec.id(), rec);
        onChange.run();
        return Optional.of(rec);
    }

    /** @return true if the record existed and was active (and is now revoked). Revocation is idempotent. */
    public boolean revoke(UUID id, long nowTick, String note) {
        PassportRecord r = byId.get(id);
        if (r == null || r.status() != PassportStatus.ACTIVE) return false;
        byId.put(id, r.withStatus(PassportStatus.REVOKED, nowTick, note));
        onChange.run();
        return true;
    }

    /** Revoke every active passport of a holder, optionally limited to one country. @return how many. */
    public int revokeAll(UUID holderId, String countryIdOrNull, long nowTick, String note) {
        int n = 0;
        for (PassportRecord r : forHolder(holderId)) {
            if (r.status() == PassportStatus.ACTIVE && (countryIdOrNull == null || r.countryId().equals(countryIdOrNull))) {
                byId.put(r.id(), r.withStatus(PassportStatus.REVOKED, nowTick, note));
                n++;
            }
        }
        if (n > 0) onChange.run();
        return n;
    }

    /** Keep the last-known in-game name fresh without changing identity. */
    public void touchHolderName(UUID holderId, String name) {
        boolean changed = false;
        for (PassportRecord r : forHolder(holderId)) {
            if (!r.holderName().equals(name)) {
                byId.put(r.id(), r.withHolderName(name));
                changed = true;
            }
        }
        if (changed) onChange.run();
    }

    private static PassportRecord create(UUID id, UUID holderId, String holderName, Country country, long nowTick) {
        long expires = Math.addExact(nowTick, io.github.alexpitcher.borderlink.core.TimeUnits.daysToTicks(country.passportValidityDays()));
        return new PassportRecord(id, serial(country.code(), id), holderId, holderName, country.id(),
                nowTick, expires, PassportStatus.ACTIVE, nowTick, "");
    }

    /** Human-readable serial derived from the passport id, e.g. {@code AUR-7K3Q-9XPD}. Display only, never used for lookup. */
    public static String serial(String countryCode, UUID id) {
        final String alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford base32: no I, L, O, U
        long bits = id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 17);
        StringBuilder sb = new StringBuilder(countryCode.toUpperCase(Locale.ROOT)).append('-');
        for (int i = 0; i < 8; i++) {
            if (i == 4) sb.append('-');
            sb.append(alphabet.charAt((int) (bits & 31)));
            bits >>>= 5;
        }
        return sb.toString();
    }
}
