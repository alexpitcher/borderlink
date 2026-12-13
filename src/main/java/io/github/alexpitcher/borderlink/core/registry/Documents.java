package io.github.alexpitcher.borderlink.core.registry;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a passport record means for the person, derived from the authoritative registry and nothing else.
 *
 * <p><b>Three different things are kept apart</b> (ADR 0009):
 * <ul>
 *   <li><b>Document validity</b>: the record is ACTIVE and its expiry (game clock, in-game days) has not passed. A passport that has
 *       expired is simply an <em>expired document</em>; the registry keeps it ACTIVE because it is still the holder's passport, it
 *       can be renewed, and it still counts as that nationality.</li>
 *   <li><b>Nationality</b> (this module's word for citizenship): derived from the holder's passport records. A holder is a national
 *       of a country while the <em>latest</em> record for that country is ACTIVE, valid or expired. Expiry never removes it.
 *       Renewal and replacement keep it (the old record becomes REPLACED and points to its successor).</li>
 *   <li><b>Revocation</b>: an administrator's decision. A REVOKED latest record ends the nationality as far as self-service is
 *       concerned, and blocks every self-service route back (apply, renew, replace) until an administrator issues a new passport:
 *       renewing or replacing cannot be used to get around a revocation.</li>
 * </ul>
 * There is no separate citizenship register in BorderLink; this derivation is the one place the rules live.
 */
public final class Documents {

    /** What a person sees: valid / expired are about the document's clock, revoked / replaced about its record. */
    public enum Status { VALID, EXPIRED, REVOKED, REPLACED }

    /** A passport may be renewed from this many in-game days before it expires, and at any time after. */
    public static final int RENEWAL_WINDOW_DAYS = 30;

    private Documents() {}

    public static Status statusOf(PassportRecord p, long nowTick) {
        return switch (p.status()) {
            case REVOKED -> Status.REVOKED;
            case REPLACED -> Status.REPLACED;
            case ACTIVE -> p.isExpiredAt(nowTick) ? Status.EXPIRED : Status.VALID;
        };
    }

    /** Whole in-game days until expiry (negative once expired). Game-clock days, never a calendar date. */
    public static long daysLeft(PassportRecord p, long nowTick) {
        return Math.floorDiv(p.expiresAtTick() - nowTick, TimeUnits.TICKS_PER_DAY);
    }

    /** ACTIVE (not revoked or replaced) and expired or within the renewal window. */
    public static boolean renewable(PassportRecord p, long nowTick) {
        return p.status() == PassportStatus.ACTIVE && p.expiresAtTick() - nowTick <= TimeUnits.daysToTicks(RENEWAL_WINDOW_DAYS);
    }

    /** The holder's most recently issued record for a country (any status). */
    public static Optional<PassportRecord> latest(PassportRegistry registry, UUID holder, String countryId) {
        PassportRecord best = null;
        for (PassportRecord r : registry.forHolder(holder)) {
            if (!r.countryId().equals(countryId)) continue;
            if (best == null || r.issuedAtTick() >= best.issuedAtTick()) best = r;   // equal ticks: the later in registry order wins
        }
        return Optional.ofNullable(best);
    }

    /** True when the holder's latest record for the country was revoked: self-service must not issue another. */
    public static boolean revocationBlocks(PassportRegistry registry, UUID holder, String countryId) {
        return latest(registry, holder, countryId).filter(r -> r.status() == PassportStatus.REVOKED).isPresent();
    }

    /** One nationality the holder has: the country, the latest passport and how that passport stands now. */
    public record Held(String countryId, PassportRecord passport, Status status) {}

    /**
     * The holder's nationalities: one entry per country whose latest record is ACTIVE (valid or expired), in the order first issued.
     * REVOKED and REPLACED-without-successor-record latest records are not nationalities.
     */
    public static List<Held> nationalities(PassportRegistry registry, UUID holder, long nowTick) {
        Map<String, PassportRecord> latest = new LinkedHashMap<>();
        List<PassportRecord> all = new ArrayList<>(registry.forHolder(holder));
        all.sort(Comparator.comparingLong(PassportRecord::issuedAtTick));
        for (PassportRecord r : all) latest.put(r.countryId(), r);
        List<Held> out = new ArrayList<>();
        for (PassportRecord r : latest.values()) {
            if (r.status() == PassportStatus.ACTIVE) out.add(new Held(r.countryId(), r, statusOf(r, nowTick)));
        }
        return out;
    }
}
