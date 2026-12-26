package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Failure;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Rejection;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TerritoryServiceTest {

    private static final String OW = "minecraft:overworld";
    private static final String FR = "borderlink:france";
    private static final String UK = "borderlink:united_kingdom";
    private static final long NOW = 1_765_000_000_000L;

    private final Actor admin = new Actor(UUID.randomUUID(), "Admin", true);
    private final Actor player = new Actor(UUID.randomUUID(), "Steve", false);
    private BorderLinkData data;
    private PresetCatalog presets;

    private static Country country(String id, String name, String code) {
        return new Country(id, name, name + "n", code, 30, true, EntryPolicy.open());
    }

    @BeforeEach
    void setUp() {
        data = new BorderLinkData();
        presets = PresetCatalog.builder()
                .datapack(new CountryPreset(country(FR, "France", "FRA"), "datapack"))
                .datapack(new CountryPreset(country(UK, "United Kingdom", "GBR"), "datapack")).build();
    }

    private TerritoryService.Result add(Actor who, String preset) {
        return TerritoryService.addCountry(data, presets, who, preset, NOW);
    }

    private TerritoryService.Result claim(Actor who, String country, int x1, int z1, int x2, int z2) {
        return TerritoryService.applyEdits(data, who, data.territory().map().revision(), List.of(new Edit.Add(country, OW, Rect.ofCorners(x1, z1, x2, z2))), NOW);
    }

    @Test
    void anUnauthorisedActorChangesNothingAndLeavesNoTrace() {
        assertEquals(Failure.UNAUTHORIZED, add(player, FR).failure());
        assertTrue(data.definitions().countries().isEmpty());
        add(admin, FR);
        assertEquals(Failure.UNAUTHORIZED, claim(player, FR, 0, 0, 50, 50).failure());
        assertEquals(Failure.UNAUTHORIZED, TerritoryService.removeCountry(data, player, FR, NOW).failure());
        assertEquals(Failure.UNKNOWN_EQUIPMENT, TerritoryService.configureGate(data, player, UUID.randomUUID(), Direction.ARRIVAL, UK, "", LaneMode.ALL, NOW).failure());
        assertTrue(data.territory().map().regions().isEmpty());
        assertEquals(1, data.definitions().countries().size());
        assertEquals(1, data.territory().audit().all().size(), "only the admin's own addition is audited");
    }

    @Test
    void addingAPresetCopiesItIntoTheWorldAndIsAudited() {
        assertTrue(add(admin, FR).ok());
        assertEquals("France", data.definitions().country(FR).orElseThrow().displayName());
        var entry = data.territory().audit().all().get(0);
        assertEquals(admin.id(), entry.actor());
        assertEquals("Admin", entry.actorName());
        assertEquals(NOW, entry.epochMillisUtc());
        assertTrue(entry.summary().contains("France"));
        assertTrue(data.isDirty());
    }

    @Test
    void addingTheSameCountryTwiceOrAnUnknownPresetIsRefused() {
        add(admin, FR);
        assertEquals(Failure.COUNTRY_EXISTS, add(admin, FR).failure());
        assertEquals(Failure.UNKNOWN_PRESET, add(admin, "borderlink:atlantis").failure());
    }

    @Test
    void claimingTerritoryWorksAndEveryChangeIsAudited() {
        add(admin, FR);
        assertTrue(claim(admin, FR, 0, 0, 99, 99).ok());
        assertEquals("borderlink:france", data.territory().map().countryAt(OW, 5, 5).orElseThrow());
        assertEquals(2, data.territory().audit().all().size());
        assertTrue(data.territory().audit().latest(1).get(0).summary().startsWith("claimed r1 (France) 100x100"));
    }

    @Test
    void territoryRefusalsAreReportedWithTheReasonAndChangeNothing() {
        add(admin, FR);
        add(admin, UK);
        claim(admin, FR, 0, 0, 99, 99);
        var overlap = claim(admin, UK, 50, 50, 150, 150);
        assertEquals(Failure.TERRITORY, overlap.failure());
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY, overlap.rejection());
        var stale = TerritoryService.applyEdits(data, admin, 0, List.of(new Edit.Add(UK, OW, Rect.ofCorners(500, 500, 600, 600))), NOW);
        assertEquals(Rejection.STALE_REVISION, stale.rejection());
        assertEquals(1, data.territory().map().regions().size());
        assertEquals(3, data.territory().audit().all().size(), "refusals are not audited as changes");
    }

    @Test
    void anUnknownCountryInAnEditIsRefused() {
        assertEquals(Rejection.UNKNOWN_COUNTRY, claim(admin, FR, 0, 0, 50, 50).rejection());
    }

    @Test
    void aCountryWithIssuedPassportsCannotBeRemoved() {
        add(admin, FR);
        data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Steve", data.definitions().country(FR).orElseThrow(), 100);
        var r = TerritoryService.removeCountry(data, admin, FR, NOW);
        assertEquals(Failure.COUNTRY_IN_USE, r.failure());
        assertTrue(data.definitions().country(FR).isPresent());
    }

    @Test
    void aCountryJoinedByAHandWrittenCheckpointCannotBeRemoved() {
        add(admin, FR);
        add(admin, UK);
        data.setDefinitions(data.definitions().withCheckpoint(new Checkpoint("pack:fr_uk", "Hand written", FR, UK)));
        assertEquals(Failure.COUNTRY_IN_USE, TerritoryService.removeCountry(data, admin, UK, NOW).failure());
    }

    @Test
    void removingAnUnusedCountryTakesItsTerritoryAndGeneratedCheckpointsWithIt() {
        add(admin, FR);
        add(admin, UK);
        claim(admin, FR, 0, 0, 99, 99);
        claim(admin, FR, 200, 0, 299, 99);
        claim(admin, UK, 100, 0, 199, 99);
        UUID gate = UUID.randomUUID();
        data.setDefinitions(AutoCheckpoints.ensure(data.definitions(), gate, crossing(FR, UK, FR, UK, LaneMode.ALL), false));
        assertTrue(data.definitions().checkpoint(AutoCheckpoints.idFor(gate)).isPresent());

        assertTrue(TerritoryService.removeCountry(data, admin, FR, NOW).ok());

        assertTrue(data.definitions().country(FR).isEmpty());
        assertTrue(data.definitions().checkpoint(AutoCheckpoints.idFor(gate)).isEmpty());
        assertEquals(1, data.territory().map().regions().size());
        assertEquals("borderlink:united_kingdom", data.territory().map().regions().get(0).countryId());
        assertEquals(Failure.UNKNOWN_COUNTRY, TerritoryService.removeCountry(data, admin, FR, NOW).failure());
    }

    private static Assignment.Crossing crossing(String origin, String destination, String authority, String location, LaneMode lane) {
        Clearance c = authority.equals(destination) ? Clearance.ENTRY : Clearance.DEPARTURE;
        return new Assignment.Crossing(location, authority, c, origin, destination, lane, Assignment.Basis.ADMIN_SETTING);
    }

    @Test
    void configuringAGateRecordsTheChoiceAndValidatesIt() {
        add(admin, FR);
        add(admin, UK);
        claim(admin, FR, 0, 0, 99, 99);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, UUID::randomUUID);
        assertTrue(TerritoryService.configureGate(data, admin, gate.id(), Direction.DEPARTURE, UK, "", LaneMode.NATIONALS, NOW).ok());
        var stored = data.territory().equipment().get(gate.id()).orElseThrow();
        assertEquals(new GateSetting(Direction.DEPARTURE, UK, "", LaneMode.NATIONALS), stored.setting());
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), Direction.ARRIVAL, FR, "", LaneMode.ALL, NOW).failure());
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), Direction.ARRIVAL, "borderlink:nowhere", "", LaneMode.ALL, NOW).failure());
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), null, UK, "", LaneMode.ALL, NOW).failure());
        assertEquals(Failure.UNKNOWN_EQUIPMENT, TerritoryService.configureGate(data, admin, UUID.randomUUID(), Direction.ARRIVAL, UK, "", LaneMode.ALL, NOW).failure());
        assertEquals(Failure.UNAUTHORIZED, TerritoryService.configureGate(data, player, gate.id(), Direction.ARRIVAL, UK, "", LaneMode.ALL, NOW).failure());
        assertTrue(TerritoryService.clearGateChoice(data, admin, gate.id(), NOW).ok());
        assertEquals(GateSetting.NONE, data.territory().equipment().get(gate.id()).orElseThrow().setting());
    }

    /** #258: a departure to any country has no destination country, is run by this country only, and still clears to a crossing. */
    @Test
    void aDepartureToAnyCountryNeedsNoDestinationAndIsRunByThisCountryOnly() {
        add(admin, FR);
        add(admin, UK);
        claim(admin, FR, 0, 0, 99, 99);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, UUID::randomUUID);
        assertTrue(TerritoryService.configureGate(data, admin, gate.id(), Direction.DEPARTURE, GateSetting.ANY_COUNTRY, "", LaneMode.ALL, NOW).ok());
        var stored = data.territory().equipment().get(gate.id()).orElseThrow();
        assertEquals(new GateSetting(Direction.DEPARTURE, GateSetting.ANY_COUNTRY, "", LaneMode.ALL), stored.setting());
        var assignment = BuiltinEquipmentTypes.GATE_TYPE.assign(data.territory().map(), stored, id -> true);
        var crossing = assertInstanceOf(Assignment.Crossing.class, assignment);
        assertEquals(Clearance.DEPARTURE, crossing.clearance());
        assertEquals(GateSetting.ANY_COUNTRY, crossing.destination());
        // "any country" is only for departures, and a foreign authority cannot run it
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), Direction.ARRIVAL, GateSetting.ANY_COUNTRY, "", LaneMode.ALL, NOW).failure());
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), Direction.DEPARTURE, GateSetting.ANY_COUNTRY, UK, LaneMode.ALL, NOW).failure());
    }

    @Test
    void aGateOutsideEveryCountryCannotBeConfigured() {
        add(admin, FR);
        add(admin, UK);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, UUID::randomUUID);
        assertEquals(Failure.BAD_CHOICE, TerritoryService.configureGate(data, admin, gate.id(), Direction.ARRIVAL, UK, "", LaneMode.ALL, NOW).failure());
    }

    @Test
    void kiosksCannotBeGivenAGateDirection() {
        add(admin, FR);
        add(admin, UK);
        var kiosk = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 1, 64, 1, UUID::randomUUID);
        assertEquals(Failure.UNKNOWN_EQUIPMENT, TerritoryService.configureGate(data, admin, kiosk.id(), Direction.ARRIVAL, UK, "", LaneMode.ALL, NOW).failure());
    }

    @Test
    void autoCheckpointsAreOnePerGateStableAndOnlyChangeWhenNeeded() {
        add(admin, FR);
        add(admin, UK);
        UUID gate = UUID.randomUUID();
        var d1 = AutoCheckpoints.ensure(data.definitions(), gate, crossing(FR, UK, UK, UK, LaneMode.ALL), false);
        assertNotSame(data.definitions(), d1);
        assertSame(d1, AutoCheckpoints.ensure(d1, gate, crossing(FR, UK, UK, UK, LaneMode.ALL), false), "unchanged -> same instance, so no spurious dirty marking");
        var d2 = AutoCheckpoints.ensure(d1, gate, crossing(UK, FR, FR, FR, LaneMode.ALL), false);
        assertEquals(UK, d2.checkpoint(AutoCheckpoints.idFor(gate)).orElseThrow().fromCountryId());
        assertTrue(AutoCheckpoints.isAuto(AutoCheckpoints.idFor(gate)));
        assertFalse(AutoCheckpoints.isAuto("pack:fr_uk"));
        assertSame(d2, AutoCheckpoints.remove(d2, UUID.randomUUID()));
        assertTrue(AutoCheckpoints.remove(d2, gate).checkpoint(AutoCheckpoints.idFor(gate)).isEmpty());
        assertEquals("France → United Kingdom", d1.checkpoint(AutoCheckpoints.idFor(gate)).orElseThrow().displayName());
    }

    @Test
    void theCheckpointCarriesTheAuthorityTheClearanceAndTheLane() {
        add(admin, FR);
        add(admin, UK);
        UUID gate = UUID.randomUUID();
        // a British-run gate standing in France: France -> UK, UK entry control, UK nationals only
        var d = AutoCheckpoints.ensure(data.definitions(), gate, crossing(FR, UK, UK, FR, LaneMode.NATIONALS), true);
        var cp = d.checkpoint(AutoCheckpoints.idFor(gate)).orElseThrow();
        assertEquals(UK, cp.authorityCountryId());
        assertEquals(Clearance.ENTRY, cp.clearance());
        assertEquals(java.util.Set.of(UK), cp.eligibleNationalities());
        // the same journey run by the origin is departure control, and the foreigners lane is everyone but the authority
        var dep = AutoCheckpoints.ensure(data.definitions(), gate, crossing(FR, UK, FR, FR, LaneMode.FOREIGNERS), false);
        var cp2 = dep.checkpoint(AutoCheckpoints.idFor(gate)).orElseThrow();
        assertEquals(Clearance.DEPARTURE, cp2.clearance());
        assertEquals(java.util.Set.of(UK), cp2.eligibleNationalities(), "everyone except France");
    }

    @Test
    void creatingACountryRefusesNameAndCodeClashes() {
        var a = country("borderlink_custom:a", "Alpha", "ALP");
        assertTrue(TerritoryService.saveCountry(data, admin, "", a, NOW).ok());
        var made = data.definitions().countries().values().iterator().next();
        assertEquals(Failure.NAME_TAKEN, TerritoryService.saveCountry(data, admin, "", country("x", "alpha", "ALQ"), NOW).failure());
        assertEquals(Failure.CODE_TAKEN, TerritoryService.saveCountry(data, admin, "", country("x", "Beta", "ALP"), NOW).failure());
        assertTrue(TerritoryService.saveCountry(data, admin, made.id(), made, NOW).ok(), "saving a country over itself is not a clash");
        assertEquals(Failure.UNAUTHORIZED, TerritoryService.saveCountry(data, player, "", country("x", "Gamma", "GAM"), NOW).failure());
    }
}
