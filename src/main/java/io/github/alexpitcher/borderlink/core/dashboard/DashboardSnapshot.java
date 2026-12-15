package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.Region;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Everything the dashboard needs to draw itself, as one immutable value the server builds and the client only reads. The
 * client never holds authority: it shows this, proposes changes, and shows the next snapshot the server sends back.
 *
 * @param revision           territory revision the regions are at (edits are checked against it)
 * @param dimension          the dimension the admin is standing in (the map opens on it)
 * @param playerX            where the admin stands, so the map can open on them
 * @param viewer             what the viewer may change: used only to enable or disable controls; the server decides again on every request
 * @param players            players who can be named administrators (online now)
 * @param equipmentTruncated true when there is more equipment than fits in a snapshot (nearest and unresolved kept)
 */
public record DashboardSnapshot(long revision, String dimension, int playerX, int playerZ, Viewer viewer,
                                List<CountryInfo> countries, List<PresetInfo> presets, List<Region> regions,
                                List<EquipmentInfo> equipment, boolean equipmentTruncated, List<PlayerInfo> players,
                                List<AuditInfo> audit, boolean passportsAcrossDimensions) {

    public DashboardSnapshot(long revision, String dimension, int playerX, int playerZ, Viewer viewer, List<CountryInfo> countries,
                             List<PresetInfo> presets, List<Region> regions, List<EquipmentInfo> equipment, boolean equipmentTruncated,
                             List<PlayerInfo> players, List<AuditInfo> audit) {
        this(revision, dimension, playerX, playerZ, viewer, countries, presets, regions, equipment, equipmentTruncated, players, audit, false);
    }

    /** Limits shared by the server's builder and the client's bounded decoder. */
    /** {@link CountryInfo#passports()} when the viewer does not administer that country. */
    public static final int HIDDEN = -1;

    public static final int MAX_COUNTRIES = 512, MAX_PRESETS = 256, MAX_EQUIPMENT = 2048, MAX_AUDIT = 50, MAX_PLAYERS = 256;

    public DashboardSnapshot {
        countries = List.copyOf(countries);
        presets = List.copyOf(presets);
        regions = List.copyOf(regions);
        equipment = List.copyOf(equipment);
        players = List.copyOf(players);
        audit = List.copyOf(audit);
    }

    /** @param global a server operator: administers every country and may create and delete countries */
    public record Viewer(boolean global, Set<String> countries) {
        public Viewer { countries = Set.copyOf(countries); }
        public boolean canAdminister(String countryId) { return global || countries.contains(countryId); }
    }

    public record PlayerInfo(UUID id, String name) {}

    /**
     * @param removable   false while passports exist or a hand-written checkpoint uses the country
     * @param removeBlock when not removable, a short lang-key suffix saying why (empty otherwise)
     * @param admins      the country's own administrators (operators are not listed)
     */
    public record CountryInfo(Country country, int regions, int equipment, int passports, boolean removable, String removeBlock,
                              List<PlayerInfo> admins) {
        public CountryInfo { admins = List.copyOf(admins); }
        public String id() { return country.id(); }
        public String name() { return country.displayName(); }
        public String code() { return country.code(); }
        public int colour() { return country.colour(); }
        public List<String> languages() { return country.languages(); }
        public Flag flag() { return country.flag(); }
    }

    /** A country an admin can add. {@code added} presets are shown greyed so the list never changes shape. */
    public record PresetInfo(Country country, String source, boolean added) {
        public String id() { return country.id(); }
        public String name() { return country.displayName(); }
        public String code() { return country.code(); }
        public int colour() { return country.colour(); }
        public List<String> languages() { return country.languages(); }
        public Flag flag() { return country.flag(); }
    }

    /**
     * {@code CROSSING}: a gate with a settled direction. {@code HOME}: belongs to the country it stands in. {@code NEEDS_DIRECTION}:
     * a gate inside a country that still needs a direction and a foreign country. {@code INVALID_SETTING}: a previous choice no
     * longer fits. {@code OUTSIDE}: not inside any country.
     */
    public enum Status { CROSSING, HOME, NEEDS_DIRECTION, INVALID_SETTING, OUTSIDE, UNKNOWN_TYPE }

    /**
     * One placed machine and what the map says about it. The four facts of a crossing are kept separate on purpose.
     *
     * @param location  the country the machine stands in (empty outside every country)
     * @param authority CROSSING: the country whose border authority runs it
     * @param origin    CROSSING: where travellers come from
     * @param destination CROSSING: where they are going
     * @param setting   the admin's choices so far (prefills the gate editor)
     * @param byChoice  CROSSING only: an admin chose the direction rather than the map deciding it
     */
    /**
     * One machine on the map. {@code booth}: the settings of the staffed booth this gate serves, or null when it is not a staffed booth (or its
     * chunk is not loaded, so they cannot be read).
     */
    public record EquipmentInfo(UUID id, String type, String dimension, int x, int y, int z, Status status, String location,
                                String authority, String origin, String destination, Clearance clearance, GateSetting setting,
                                boolean byChoice, io.github.alexpitcher.borderlink.core.booth.BoothSettings booth) {

        public EquipmentInfo(UUID id, String type, String dimension, int x, int y, int z, Status status, String location,
                             String authority, String origin, String destination, Clearance clearance, GateSetting setting, boolean byChoice) {
            this(id, type, dimension, x, y, z, status, location, authority, origin, destination, clearance, setting, byChoice, null);
        }

        public EquipmentInfo withBooth(io.github.alexpitcher.borderlink.core.booth.BoothSettings b) {
            return new EquipmentInfo(id, type, dimension, x, y, z, status, location, authority, origin, destination, clearance, setting, byChoice, b);
        }
    }

    public record AuditInfo(long epochMillisUtc, String actor, String summary) {}
}
