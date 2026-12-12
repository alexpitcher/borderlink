package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.EquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {

    private static final String OW = "minecraft:overworld";
    private static final String FR = "borderlink:france";
    private static final String UK = "borderlink:united_kingdom";
    private static final long NOW = 1_765_000_000_000L;

    private final Actor admin = new Actor(UUID.randomUUID(), "Admin", true);
    private final Actor player = new Actor(UUID.randomUUID(), "Steve", false);
    private BorderLinkData data;
    private PresetCatalog presets;

    @BeforeAll static void services() { BorderLinkServices.startServer(EquipmentTypes.withBuiltins()); }
    @AfterAll static void stop() { BorderLinkServices.stopServer(); }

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

    private DashboardSnapshot snap() { return DashboardService.snapshot(data, presets, OW, 10, 20, e -> true); }

    @Test
    void everyRequestIsRefusedForANonAdminAndChangesNothing() {
        List<Request> all = List.of(new Request.Refresh(), new Request.AddCountry(FR), new Request.RemoveCountry(FR),
                new Request.ApplyEdits(0, List.of(new Edit.Add(FR, OW, new Rect(0, 0, 9, 9)))),
                new Request.ResolveGate(UUID.randomUUID(), FR, UK), new Request.ClearGateChoice(UUID.randomUUID()), new Request.Close());
        for (Request r : all) {
            var reply = DashboardService.handle(data, presets, player, r, NOW);
            assertFalse(reply.ok(), r.toString());
            assertEquals("borderlink.dash.err.unauthorized", reply.key());
        }
        assertTrue(data.definitions().countries().isEmpty());
        assertTrue(data.territory().audit().all().isEmpty());
    }

    @Test
    void presetsListEverythingAvailableAndMarkWhatIsAlreadyAdded() {
        var before = snap();
        assertEquals(2, before.presets().size());
        assertTrue(before.presets().stream().noneMatch(DashboardSnapshot.PresetInfo::added));
        assertTrue(DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW).ok());
        var after = snap();
        assertEquals(2, after.presets().size(), "the list never changes shape");
        assertTrue(after.presets().stream().filter(p -> p.id().equals(FR)).findFirst().orElseThrow().added());
        assertEquals(1, after.countries().size());
        assertEquals("France", after.countries().get(0).name());
    }

    @Test
    void savingEditsReportsTheCountAndRejectionsAreTranslatableKeys() {
        DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW);
        DashboardService.handle(data, presets, admin, new Request.AddCountry(UK), NOW);
        long rev = snap().revision();
        var ok = DashboardService.handle(data, presets, admin, new Request.ApplyEdits(rev, List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))), NOW);
        assertTrue(ok.ok());
        assertEquals("borderlink.dash.ok.saved", ok.key());
        var overlap = DashboardService.handle(data, presets, admin, new Request.ApplyEdits(rev + 1, List.of(new Edit.Add(UK, OW, new Rect(40, 40, 99, 99)))), NOW);
        assertFalse(overlap.ok());
        assertEquals("borderlink.dash.err.overlaps_other_country", overlap.key());
        var stale = DashboardService.handle(data, presets, admin, new Request.ApplyEdits(rev, List.of(new Edit.Add(UK, OW, new Rect(200, 0, 249, 49)))), NOW);
        assertEquals("borderlink.dash.err.stale_revision", stale.key());
        assertEquals(1, snap().regions().size(), "rejections change nothing");
    }

    @Test
    void countriesReportWhatTheyOwnAndWhetherTheyCanBeRemoved() {
        DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW);
        DashboardService.handle(data, presets, admin, new Request.AddCountry(UK), NOW);
        DashboardService.handle(data, presets, admin, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)), new Edit.Add(FR, OW, new Rect(100, 0, 149, 49)))), NOW);
        var fr = snap().countries().stream().filter(c -> c.id().equals(FR)).findFirst().orElseThrow();
        assertEquals(2, fr.regions());
        assertTrue(fr.removable());
        var gone = DashboardService.handle(data, presets, admin, new Request.RemoveCountry(FR), NOW);
        assertTrue(gone.ok());
        assertTrue(snap().regions().isEmpty(), "its territory goes with it");
    }

    @Test
    void equipmentIsListedWithItsAssignmentAndTheAmbiguousOnesComeFirst() {
        DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW);
        DashboardService.handle(data, presets, admin, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))), NOW);
        var kiosk = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 5, 64, 5, UUID::randomUUID);
        var lonely = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 900, 64, 900, UUID::randomUUID);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 49, 64, 20, UUID::randomUUID);
        data.territory().equipment().update(gate.withApproach(47, 20, 51, 20));   // entry inside France, exit outside every country
        var s = snap();
        assertEquals(3, s.equipment().size());
        assertEquals(gate.id(), s.equipment().get(0).id(), "unresolved first");
        assertEquals(Status.NEEDS_DIRECTION, s.equipment().get(0).status());
        assertEquals(FR, s.equipment().get(0).from(), "the known country is the entry side");
        var byId = s.equipment().stream().collect(java.util.stream.Collectors.toMap(DashboardSnapshot.EquipmentInfo::id, e -> e));
        assertEquals(Status.HOME, byId.get(kiosk.id()).status());
        assertEquals(FR, byId.get(kiosk.id()).to());
        assertEquals(Status.OUTSIDE, byId.get(lonely.id()).status());
        assertEquals(1, s.countries().get(0).equipment(), "the kiosk belongs to France");
    }

    @Test
    void choosingAGatesDirectionResolvesIt() {
        DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW);
        DashboardService.handle(data, presets, admin, new Request.AddCountry(UK), NOW);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 49, 64, 20, UUID::randomUUID);
        var reply = DashboardService.handle(data, presets, admin, new Request.ResolveGate(gate.id(), FR, UK), NOW);
        assertTrue(reply.ok());
        var info = snap().equipment().get(0);
        assertEquals(Status.BORDER, info.status());
        assertTrue(info.byChoice());
        assertEquals(UK, info.to());
        assertTrue(DashboardService.handle(data, presets, admin, new Request.ClearGateChoice(gate.id()), NOW).ok());
        assertEquals(Status.OUTSIDE, snap().equipment().get(0).status());
        assertFalse(DashboardService.handle(data, presets, admin, new Request.ResolveGate(UUID.randomUUID(), FR, UK), NOW).ok());
        assertFalse(DashboardService.handle(data, presets, admin, new Request.ResolveGate(gate.id(), FR, FR), NOW).ok());
    }

    @Test
    void machinesWhoseBlockIsGoneAreForgottenButNeverOnTheWordOfAnUnloadedChunk() {
        var a = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 1, 64, 1, UUID::randomUUID);
        var b = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 2, 64, 2, UUID::randomUUID);
        var s = DashboardService.snapshot(data, presets, OW, 0, 0, e -> !e.id().equals(a.id()));
        assertEquals(1, s.equipment().size());
        assertEquals(b.id(), s.equipment().get(0).id());
        assertTrue(data.territory().equipment().get(a.id()).isEmpty());
    }

    @Test
    void aHugeWorldIsCappedNearestFirst() {
        for (int i = 0; i < DashboardSnapshot.MAX_EQUIPMENT + 50; i++) {
            data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, i * 10, 64, 0, UUID::randomUUID);
        }
        var s = DashboardService.snapshot(data, presets, OW, 0, 0, e -> true);
        assertEquals(DashboardSnapshot.MAX_EQUIPMENT, s.equipment().size());
        assertTrue(s.equipmentTruncated());
        assertTrue(s.equipment().stream().anyMatch(e -> e.x() == 0), "the nearest is kept");
        assertTrue(s.equipment().stream().noneMatch(e -> e.x() == (DashboardSnapshot.MAX_EQUIPMENT + 49) * 10), "the farthest is dropped");
    }

    @Test
    void theAuditTrailShowsRecentChangesWithWhoMadeThem() {
        DashboardService.handle(data, presets, admin, new Request.AddCountry(FR), NOW);
        var a = snap().audit();
        assertEquals(1, a.size());
        assertEquals("Admin", a.get(0).actor());
        assertTrue(a.get(0).summary().contains("France"));
    }
}
