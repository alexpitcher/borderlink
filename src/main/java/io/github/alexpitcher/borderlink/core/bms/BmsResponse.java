package io.github.alexpitcher.borderlink.core.bms;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Page;
import io.github.alexpitcher.borderlink.core.border.Stats;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the server answers. Every response contains only what the viewer's scope allows; lists are single pages; the display names of
 * the countries a response mentions ride along so the client never needs the whole country list.
 */
public sealed interface BmsResponse {

    /** @param global true for a server administrator; @param countries the countries a country administrator administers */
    record Viewer(boolean global, Set<String> countries) {
        public Viewer { countries = Set.copyOf(countries); }
    }

    /** Overview figures. {@code passports*}/{@code gates*} count only what the viewer may see. */
    record Overview(Viewer viewer, long nowMillis, Stats stats, int passportsValid, int passportsNotValid, int gates, int gatesClosed, int gatesMaintenance,
                    int possibleOverstays, Map<String, String> countries) implements BmsResponse {
        public Overview { countries = Map.copyOf(countries); }
    }

    record Events(Page<BorderEvent> page, Map<String, String> countries) implements BmsResponse {
        public Events { countries = Map.copyOf(countries); }
    }

    record Visitors(Page<BorderEvent> page, Map<String, String> countries) implements BmsResponse {
        public Visitors { countries = Map.copyOf(countries); }
    }

    /** @param lastName the most recent name on record (a snapshot) */
    record PersonRow(UUID id, String lastName, int events, int passports, long lastEventMillis) {}

    record People(Page<PersonRow> page) implements BmsResponse {}

    /** @param daysLeft days until expiry from now (negative: expired days ago) */
    record PassportRow(UUID id, String serial, UUID holderId, String holderName, String countryId, PassportStatus status, int daysLeft, String note) {}

    record Passports(Page<PassportRow> page, Map<String, String> countries) implements BmsResponse {
        public Passports { countries = Map.copyOf(countries); }
    }

    /** One person's profile: documents and the latest events, all within the viewer's scope. */
    record ProfileDetail(UUID id, String name, int cleared, int refused, int interrupted, int abandoned, List<PassportRow> passports,
                         List<BorderEvent> recent, List<AuthRow> authorizations, List<AlertRow> alerts, Map<String, String> countries) implements BmsResponse {
        public ProfileDetail {
            passports = List.copyOf(passports); recent = List.copyOf(recent); authorizations = List.copyOf(authorizations);
            alerts = List.copyOf(alerts); countries = Map.copyOf(countries);
        }
    }

    /** A visa, ETA or residence permit on record, as the viewer's country issued it. All times are real UTC milliseconds. */
    record AuthRow(UUID id, AuthKind kind, String issuerCountryId, String nationalityId, UUID holderId, String holderName, Authorization.Status status,
                   int used, int entries, long validFrom, long validUntil, int stayDays, String revokedBy, String revokedReason) {}

    record Authorizations(Page<AuthRow> page, Map<String, String> countries) implements BmsResponse {
        public Authorizations { countries = Map.copyOf(countries); }
    }

    /** A possible overstay: a recorded entry whose permitted stay has ended with no recorded departure. Never proof of location. */
    record AlertRow(UUID playerId, String playerName, String countryId, long enteredAtMillis, long stayUntilMillis, String basis) {}

    record Alerts(Page<AlertRow> page, Map<String, String> countries) implements BmsResponse {
        public Alerts { countries = Map.copyOf(countries); }
    }

    /** @param phase live gate phase, or {@code UNLOADED} when its chunk is not loaded (never guessed) */
    record GateRow(UUID equipment, String name, String dimension, int x, int y, int z, String authority, String origin, String destination,
                   Clearance clearance, BmsState.Ops ops, String opsBy, long opsSinceMillis, String phase, boolean resetPending,
                   int cleared7d, int refused7d, int other7d, UUID facilityId, String facility, int number) {
        public static final UUID NO_FACILITY = new UUID(0, 0);

        public GateRow(UUID equipment, String name, String dimension, int x, int y, int z, String authority, String origin, String destination,
                       Clearance clearance, BmsState.Ops ops, String opsBy, long opsSinceMillis, String phase, boolean resetPending,
                       int cleared7d, int refused7d, int other7d) {
            this(equipment, name, dimension, x, y, z, authority, origin, destination, clearance, ops, opsBy, opsSinceMillis, phase, resetPending,
                    cleared7d, refused7d, other7d, NO_FACILITY, "", 0);
        }

        public boolean inFacility() { return !NO_FACILITY.equals(facilityId); }
    }

    /** @param total every gate the viewer may see; @param offset the first row of this page. {@link #truncated} is true when more follow. */
    record Gates(List<GateRow> gates, boolean truncated, Map<String, String> countries, int total, int offset) implements BmsResponse {
        public static final int MAX = 64;
        /** Rows per page: under {@link #MAX} so a page always fits the codec's list limit. */
        public static final int PAGE = 50;
        public Gates { gates = List.copyOf(gates); countries = Map.copyOf(countries); }
        public Gates(List<GateRow> gates, boolean truncated, Map<String, String> countries) { this(gates, truncated, countries, gates.size(), 0); }
    }

    record AuditRow(long epochMillisUtc, String actor, String summary) {}

    record AuditPage(Page<AuditRow> page) implements BmsResponse {}

    /** @param csv the rows of this page (with the header on the first); @param next the offset to ask for next; @param done nothing more; @param capped more rows matched than one export may hold (the newest are included) */
    record ExportChunk(String csv, int next, int total, boolean done, boolean capped) implements BmsResponse {}

    record Notifications(Set<BmsState.NotifyKind> kinds) implements BmsResponse {
        public Notifications { kinds = Set.copyOf(kinds); }
    }

    /** The result of an action (revoke, close, reset ...), with a lang key the client translates. */
    record Ack(boolean ok, String key, List<String> args) implements BmsResponse {
        public Ack { args = List.copyOf(args); }

        public static Ack ok(String key, String... args) { return new Ack(true, key, List.of(args)); }

        public static Ack fail(String key, String... args) { return new Ack(false, key, List.of(args)); }
    }
}
