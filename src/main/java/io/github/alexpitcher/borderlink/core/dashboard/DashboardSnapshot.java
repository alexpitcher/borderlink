package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.Region;

import java.util.List;
import java.util.UUID;

/**
 * Everything the dashboard needs to draw itself, as one immutable value the server builds and the client only reads. The
 * client never holds authority: it shows this, proposes changes, and shows the next snapshot the server sends back.
 *
 * @param revision           territory revision the regions are at (edits are checked against it)
 * @param dimension          the dimension the admin is standing in (the map opens on it)
 * @param playerX            where the admin stands, so the map can open on them
 * @param equipmentTruncated true when there is more equipment than fits in a snapshot (nearest and unresolved kept)
 */
public record DashboardSnapshot(long revision, String dimension, int playerX, int playerZ,
                                List<CountryInfo> countries, List<PresetInfo> presets, List<Region> regions,
                                List<EquipmentInfo> equipment, boolean equipmentTruncated, List<AuditInfo> audit) {

    /** Limits shared by the server's builder and the client's bounded decoder. */
    public static final int MAX_COUNTRIES = 512, MAX_PRESETS = 256, MAX_EQUIPMENT = 2048, MAX_AUDIT = 50;

    public DashboardSnapshot {
        countries = List.copyOf(countries);
        presets = List.copyOf(presets);
        regions = List.copyOf(regions);
        equipment = List.copyOf(equipment);
        audit = List.copyOf(audit);
    }

    /**
     * @param removable   false while passports exist or a hand-written checkpoint uses the country
     * @param removeBlock when not removable, a short lang-key suffix saying why (empty otherwise)
     */
    public record CountryInfo(String id, String name, String code, int colour, List<String> languages, Flag flag,
                              int regions, int equipment, int passports, boolean removable, String removeBlock) {
        public CountryInfo { languages = List.copyOf(languages); }
    }

    /** A country an admin can add. {@code added} presets are shown greyed so the list never changes shape. */
    public record PresetInfo(String id, String name, String code, int colour, List<String> languages, Flag flag, String source, boolean added) {
        public PresetInfo { languages = List.copyOf(languages); }
    }

    public enum Status { BORDER, HOME, NEEDS_DIRECTION, OUTSIDE, NOT_BORDER, UNKNOWN_TYPE }

    /**
     * One placed machine and what the map says about it.
     *
     * @param from  BORDER: country travellers come from. NEEDS_DIRECTION: the one known country when it is the entry side
     * @param to    BORDER: country they arrive in. HOME: the country it belongs to. NEEDS_DIRECTION: the known country when it is the exit side
     * @param byChoice BORDER only: an admin chose the direction rather than the map deciding it
     */
    public record EquipmentInfo(UUID id, String type, String dimension, int x, int y, int z, Status status, String from, String to, boolean byChoice) {}

    public record AuditInfo(long epochMillisUtc, String actor, String summary) {}
}
