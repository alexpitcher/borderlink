package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Kind;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Changes made through the real services reach the change sink exactly once (#231). */
class ChangeAnnouncementTest {

    private static final String OW = "minecraft:overworld";
    private static final String FR = "borderlink:france";
    private static final long NOW = 1_765_000_000_000L;

    private final Actor admin = new Actor(UUID.randomUUID(), "Admin", true);
    private final BorderLinkData data = new BorderLinkData();
    private final List<Change> seen = new ArrayList<>();
    private final PresetCatalog presets = PresetCatalog.builder()
            .datapack(new CountryPreset(new Country(FR, "France", "French", "FRA", 30, true, EntryPolicy.open()), "datapack")).build();

    private List<Change> drain() {
        List<Change> copy = List.copyOf(seen);
        seen.clear();
        return copy;
    }

    @Test
    void serviceEditsAreAnnouncedOnceEach() {
        data.setChangeSink(seen::addAll);

        assertTrue(TerritoryService.addCountry(data, presets, admin, FR, NOW).ok());
        assertEquals(List.of(new Change(Kind.COUNTRY_CREATED, FR, "")), drain());

        assertTrue(TerritoryService.applyEdits(data, admin, data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 9, 9))), NOW).ok());
        assertEquals(List.of(new Change(Kind.BORDER_ADDED, FR, "r1")), drain());

        UUID helper = UUID.randomUUID();
        assertTrue(TerritoryService.addAdmin(data, admin, FR, helper, "Helper", NOW).ok());
        assertEquals(List.of(new Change(Kind.ADMINS_CHANGED, FR, "")), drain());

        assertTrue(TerritoryService.removeCountry(data, admin, FR, NOW).ok());
        assertEquals(List.of(Kind.BORDER_REMOVED, Kind.COUNTRY_DELETED, Kind.ADMINS_CHANGED).stream().sorted().toList(),
                drain().stream().map(Change::kind).sorted().toList());
    }

    @Test
    void unrelatedDataChangesAnnounceNothing() {
        data.setChangeSink(seen::addAll);
        data.setPassportsAcrossDimensions(true);
        data.setDirty();
        assertEquals(List.of(), seen);
    }

    @Test
    void controlPointsAreAnnouncedWhenAGateIsSetUpClosedAndRemoved() {
        String uk = "borderlink:united_kingdom";
        var cat = PresetCatalog.builder()
                .datapack(new CountryPreset(new Country(FR, "France", "French", "FRA", 30, true, EntryPolicy.open()), "datapack"))
                .datapack(new CountryPreset(new Country(uk, "United Kingdom", "British", "GBR", 30, true, EntryPolicy.open()), "datapack")).build();
        assertTrue(TerritoryService.addCountry(data, cat, admin, FR, NOW).ok());
        assertTrue(TerritoryService.addCountry(data, cat, admin, uk, NOW).ok());
        assertTrue(TerritoryService.applyEdits(data, admin, data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 9, 9))), NOW).ok());
        var gate = data.territory().equipment().register(null, "borderlink:gate", OW, 5, 64, 5, UUID::randomUUID);
        data.setChangeSink(seen::addAll);

        assertTrue(TerritoryService.configureGate(data, admin, gate.id(), io.github.alexpitcher.borderlink.core.territory.Direction.DEPARTURE, uk,
                null, io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, NOW).ok());
        assertEquals(List.of(new Change(Kind.CONTROL_POINT_ADDED, FR, "", gate.id().toString())), drain());

        data.bms().setOps(gate.id(), io.github.alexpitcher.borderlink.core.border.BmsState.Ops.CLOSED, "Admin", NOW);
        assertEquals(List.of(new Change(Kind.CONTROL_POINT_CHANGED, FR, "", gate.id().toString()),
                new Change(Kind.ADVISORY_STARTED, FR, "", gate.id() + ":CROSSING_CLOSED")), drain());

        data.territory().equipment().unregister(gate.id());
        assertEquals(List.of(new Change(Kind.CONTROL_POINT_REMOVED, FR, "", gate.id().toString()),
                new Change(Kind.ADVISORY_ENDED, FR, "", gate.id() + ":CROSSING_CLOSED")), drain());
    }
}
