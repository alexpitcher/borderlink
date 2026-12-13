package io.github.alexpitcher.borderlink.core.booklet;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.immigration.AuthorizationRegistry;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.model.Look;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the passport booklet shows, decided on the server from the authoritative registries only (passport registry, authorizations,
 * border ledger). The item in the player's hand is only a reference; this is the single place that says what that reference may reveal.
 *
 * <p>Rules (tests in {@code BookletTest}): only the holder can open the booklet, so a copied, stolen or traded passport shows nothing of the
 * holder's history; stamps are completed, real events only (CLEARED, never a refusal, interruption or abandoned attempt, nothing inferred);
 * the stamps belong to this passport (a replacement starts a clean travel page, the old events stay in the ledger); unknown event dates stay
 * unknown. Minecraft-free.
 */
public final class Booklet {

    private Booklet() {}

    public static final int MAX_STAMPS = 40;
    public static final int MAX_VISAS = 20;
    public static final long TICKS_PER_DAY = 24000L;

    public enum Refusal { NOT_FOUND, NOT_HOLDER }

    public enum DocStatus { ACTIVE, EXPIRED, REVOKED, REPLACED }

    public record Identity(String holderName, Look nationality, String serial, long issuedDay, long expiresDay, long nowDay, DocStatus status) {}

    /** @param remaining entries left, -1 for unlimited; times are real UTC milliseconds */
    public record Visa(String kind, Look issuer, String status, long validFrom, long validUntil, int stayDays, int remaining) {}

    /** @param epochMillis real UTC time of the event, or {@link BorderEvent#UNKNOWN_TIME} */
    public record Stamp(boolean entry, Look country, String checkpoint, long epochMillis) {}

    public record Stats(int entries, int departures, int countries) {}

    public record Snapshot(Identity identity, List<Visa> visas, List<Stamp> stamps, Stats stats) {
        public Snapshot {
            visas = List.copyOf(visas);
            stamps = List.copyOf(stamps);
        }
    }

    /** Either a snapshot or the reason there is none. */
    public record Result(Snapshot snapshot, Refusal refusal) {
        public boolean ok() { return snapshot != null; }
    }

    public static Result build(UUID viewer, UUID passportId, PassportRegistry passports, AuthorizationRegistry auths, BorderLedger ledger,
                               Definitions defs, long nowTick, long nowMillis) {
        Optional<PassportRecord> found = passportId == null ? Optional.empty() : passports.get(passportId);
        if (found.isEmpty()) return new Result(null, Refusal.NOT_FOUND);
        PassportRecord p = found.get();
        if (viewer == null || !p.holderId().equals(viewer)) return new Result(null, Refusal.NOT_HOLDER);

        DocStatus status = p.status() == PassportStatus.REVOKED ? DocStatus.REVOKED : p.status() == PassportStatus.REPLACED ? DocStatus.REPLACED
                : p.isExpiredAt(nowTick) ? DocStatus.EXPIRED : DocStatus.ACTIVE;
        Identity id = new Identity(p.holderName(), look(defs, p.countryId()), p.serial(), p.issuedAtTick() / TICKS_PER_DAY,
                p.expiresAtTick() / TICKS_PER_DAY, nowTick / TICKS_PER_DAY, status);

        List<Visa> visas = new ArrayList<>();
        auths.forHolder(p.holderId()).stream().sorted(Comparator.comparingLong((io.github.alexpitcher.borderlink.core.immigration.Authorization a) -> a.validUntil()).reversed())
                .limit(MAX_VISAS).forEach(a -> visas.add(new Visa(a.kind().key(), look(defs, a.issuerCountryId()), a.statusAt(nowMillis).name().toLowerCase(java.util.Locale.ROOT),
                        a.validFrom(), a.validUntil(), a.stayDays(), a.remaining())));

        List<BorderEvent> mine = new ArrayList<>();
        for (BorderEvent e : ledger.all()) {
            if (e.outcome() == Outcome.CLEARED && p.holderId().equals(e.playerId()) && p.id().equals(e.passportId())) mine.add(e);
        }
        // newest first; events of unknown time sort last (their order among themselves is the ledger's)
        mine.sort(Comparator.comparingLong((BorderEvent e) -> e.epochMillisUtc() == BorderEvent.UNKNOWN_TIME ? Long.MIN_VALUE : e.epochMillisUtc()).reversed());
        int entries = 0, departures = 0;
        Set<String> countries = new HashSet<>();
        List<Stamp> stamps = new ArrayList<>();
        for (BorderEvent e : mine) {
            boolean entry = e.clearance() == Clearance.ENTRY;
            if (entry) { entries++; countries.add(e.authorityCountryId()); } else departures++;
            if (stamps.size() < MAX_STAMPS) stamps.add(new Stamp(entry, look(defs, e.authorityCountryId()), e.checkpointName(), e.epochMillisUtc()));
        }
        return new Result(new Snapshot(id, visas, stamps, new Stats(entries, departures, countries.size())), null);
    }

    private static Look look(Definitions defs, String countryId) {
        return defs.country(countryId).map(Look::of).orElseGet(() -> new Look(countryId, "??", 0x808890, List.of("en"), Flag.solid(0x808890)));
    }
}
