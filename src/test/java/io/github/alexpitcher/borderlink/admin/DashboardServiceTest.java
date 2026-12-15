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
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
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

    private final java.util.Map<UUID, String> online = new java.util.HashMap<>();

    private DashboardSnapshot snap() { return DashboardService.snapshot(data, presets, admin, OW, 10, 20, List.of(), e -> true); }

    private io.github.alexpitcher.borderlink.core.dashboard.Reply h(Actor who, Request r) {
        return DashboardService.handle(data, presets, who, OW, r, NOW, id -> java.util.Optional.ofNullable(online.get(id)));
    }

    @Test
    void everyRequestIsRefusedForANonAdminAndChangesNothing() {
        List<Request> all = List.of(new Request.Refresh(), new Request.AddCountry(FR), new Request.RemoveCountry(FR),
                new Request.ApplyEdits(0, List.of(new Edit.Add(FR, OW, new Rect(0, 0, 9, 9)))),
                new Request.ConfigureGate(UUID.randomUUID(), Direction.ARRIVAL, UK, "", LaneMode.ALL), new Request.ClearGateChoice(UUID.randomUUID()),
                new Request.SaveCountry("", country("borderlink_custom:x", "X", "XXX")), new Request.AddAdmin(FR, UUID.randomUUID()), new Request.RemoveAdmin(FR, UUID.randomUUID()),
                new Request.Close());
        for (Request r : all) {
            var reply = h(player, r);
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
        assertTrue(h(admin, new Request.AddCountry(FR)).ok());
        var after = snap();
        assertEquals(2, after.presets().size(), "the list never changes shape");
        assertTrue(after.presets().stream().filter(p -> p.id().equals(FR)).findFirst().orElseThrow().added());
        assertEquals(1, after.countries().size());
        assertEquals("France", after.countries().get(0).name());
    }

    @Test
    void savingEditsReportsTheCountAndRejectionsAreTranslatableKeys() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        long rev = snap().revision();
        var ok = h(admin, new Request.ApplyEdits(rev, List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))));
        assertTrue(ok.ok());
        assertEquals("borderlink.dash.ok.saved", ok.key());
        var overlap = h(admin, new Request.ApplyEdits(rev + 1, List.of(new Edit.Add(UK, OW, new Rect(40, 40, 99, 99)))));
        assertFalse(overlap.ok());
        assertEquals("borderlink.dash.err.overlaps_other_country", overlap.key());
        var stale = h(admin, new Request.ApplyEdits(rev, List.of(new Edit.Add(UK, OW, new Rect(200, 0, 249, 49)))));
        assertEquals("borderlink.dash.err.stale_revision", stale.key());
        assertEquals(1, snap().regions().size(), "rejections change nothing");
    }

    @Test
    void countriesReportWhatTheyOwnAndWhetherTheyCanBeRemoved() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        h(admin, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)), new Edit.Add(FR, OW, new Rect(100, 0, 149, 49)))));
        var fr = snap().countries().stream().filter(c -> c.id().equals(FR)).findFirst().orElseThrow();
        assertEquals(2, fr.regions());
        assertTrue(fr.removable());
        var gone = h(admin, new Request.RemoveCountry(FR));
        assertTrue(gone.ok());
        assertTrue(snap().regions().isEmpty(), "its territory goes with it");
    }

    @Test
    void equipmentIsListedWithItsAssignmentAndTheAmbiguousOnesComeFirst() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))));
        var kiosk = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 5, 64, 5, UUID::randomUUID);
        var lonely = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 900, 64, 900, UUID::randomUUID);
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 49, 64, 20, UUID::randomUUID);
        data.territory().equipment().update(gate.withApproach(47, 20, 51, 20));   // entry inside France, exit outside every country
        var s = snap();
        assertEquals(3, s.equipment().size());
        assertEquals(gate.id(), s.equipment().get(0).id(), "unresolved first");
        assertEquals(Status.NEEDS_DIRECTION, s.equipment().get(0).status());
        assertEquals(FR, s.equipment().get(0).location(), "the gate stands in France: that jurisdiction is inherited");
        var byId = s.equipment().stream().collect(java.util.stream.Collectors.toMap(DashboardSnapshot.EquipmentInfo::id, e -> e));
        assertEquals(Status.HOME, byId.get(kiosk.id()).status());
        assertEquals(FR, byId.get(kiosk.id()).location());
        assertEquals(Status.OUTSIDE, byId.get(lonely.id()).status());
        assertEquals(2, s.countries().get(0).equipment(), "the kiosk and the gate both stand in France");
    }

    @Test
    void choosingAGatesDirectionResolvesItAndTheGateKeepsItsJurisdiction() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        h(admin, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 99, 99)))));
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 49, 64, 20, UUID::randomUUID);
        assertEquals(Status.NEEDS_DIRECTION, snap().equipment().get(0).status());
        var reply = h(admin, new Request.ConfigureGate(gate.id(), Direction.DEPARTURE, UK, "", LaneMode.ALL));
        assertTrue(reply.ok());
        var info = snap().equipment().get(0);
        assertEquals(Status.CROSSING, info.status());
        assertTrue(info.byChoice());
        assertEquals(FR, info.location());
        assertEquals(FR, info.authority(), "a French gate is run by France unless someone says otherwise");
        assertEquals(FR, info.origin());
        assertEquals(UK, info.destination());
        assertEquals(io.github.alexpitcher.borderlink.core.model.Clearance.DEPARTURE, info.clearance());
        assertTrue(h(admin, new Request.ClearGateChoice(gate.id())).ok());
        assertEquals(Status.NEEDS_DIRECTION, snap().equipment().get(0).status());
        assertFalse(h(admin, new Request.ConfigureGate(UUID.randomUUID(), Direction.ARRIVAL, UK, "", LaneMode.ALL)).ok());
        assertFalse(h(admin, new Request.ConfigureGate(gate.id(), Direction.ARRIVAL, FR, "", LaneMode.ALL)).ok(), "the other country cannot be the one it stands in");
        assertFalse(h(admin, new Request.ConfigureGate(gate.id(), Direction.ARRIVAL, UK, "borderlink:germany", LaneMode.ALL)).ok(), "a foreign authority must be the other end");
    }

    @Test
    void aCountryAdministratorWorksOnlyOnTheirOwnCountry() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        UUID marie = UUID.randomUUID();
        online.put(marie, "Marie");
        assertTrue(h(admin, new Request.AddAdmin(FR, marie)).ok());
        Actor marieActor = new Actor(marie, "Marie", false, data.territory().admins().countriesOf(marie));
        assertTrue(marieActor.any());

        // her own country: territory, configuration, equipment
        assertTrue(h(marieActor, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 99, 99))))).ok());
        var edit = country(FR, "République française", "FRA");
        assertTrue(h(marieActor, new Request.SaveCountry(FR, edit)).ok());
        assertEquals("République française", data.definitions().country(FR).orElseThrow().displayName());
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 10, 64, 10, UUID::randomUUID);
        assertTrue(h(marieActor, new Request.ConfigureGate(gate.id(), Direction.ARRIVAL, UK, "", LaneMode.ALL)).ok());

        // another country, creating or deleting countries, and naming administrators elsewhere: refused, nothing changes
        long rev = data.territory().map().revision();
        assertFalse(h(marieActor, new Request.ApplyEdits(rev, List.of(new Edit.Add(UK, OW, new Rect(500, 0, 599, 99))))).ok());
        assertFalse(h(marieActor, new Request.SaveCountry(UK, country(UK, "Hijacked", "GBR"))).ok());
        assertFalse(h(marieActor, new Request.SaveCountry("", country("borderlink_custom:z", "Z land", "ZZZ"))).ok());
        assertFalse(h(marieActor, new Request.RemoveCountry(UK)).ok());
        assertFalse(h(marieActor, new Request.AddAdmin(UK, marie)).ok());
        assertEquals(rev, data.territory().map().revision());
        assertEquals("United Kingdom", data.definitions().country(UK).orElseThrow().displayName());

        // she can share her own country, and an ordinary player still gets nothing
        UUID luc = UUID.randomUUID();
        online.put(luc, "Luc");
        assertTrue(h(marieActor, new Request.AddAdmin(FR, luc)).ok());
        assertFalse(h(marieActor, new Request.AddAdmin(FR, luc)).ok(), "already an administrator");
        assertFalse(h(marieActor, new Request.AddAdmin(FR, UUID.randomUUID())).ok(), "only a player the server can see may be named");
        assertFalse(h(player, new Request.AddAdmin(FR, UUID.randomUUID())).ok());
        assertTrue(h(marieActor, new Request.RemoveAdmin(FR, luc)).ok());
        assertEquals(1, snap().countries().stream().filter(c -> c.id().equals(FR)).findFirst().orElseThrow().admins().size());
    }

    @Test
    void anAdministratorOfNothingCannotOpenOrDoAnything() {
        h(admin, new Request.AddCountry(FR));
        assertFalse(player.any());
        assertFalse(h(player, new Request.Refresh()).ok());
        Actor visitor = new Actor(UUID.randomUUID(), "Visitor", false, java.util.Set.of(FR));
        assertTrue(visitor.canAdminister(FR));
        assertFalse(visitor.canAdminister(UK));
    }

    @Test
    void customCountriesAreCreatedFromAFormWithAnIdTheServerChooses() {
        var c = new Country("ignored:id", "Newland", "Newlander", "NWL", 20, true, EntryPolicy.open(), 0x336699, List.of("en", "de"),
                new io.github.alexpitcher.borderlink.core.model.Flag(io.github.alexpitcher.borderlink.core.model.Flag.Pattern.HORIZONTAL, List.of(0x336699, 0xFFFFFF)));
        assertTrue(h(admin, new Request.SaveCountry("", c)).ok());
        var made = data.definitions().countries().values().stream().filter(x -> x.displayName().equals("Newland")).findFirst().orElseThrow();
        assertEquals("borderlink_custom:newland", made.id(), "the id comes from the name, never from the client");
        assertEquals(List.of("en", "de"), made.languages());
        assertTrue(h(admin, new Request.SaveCountry("", c)).ok() == false, "the same name twice is refused");
        var sameCode = new Country("x", "Otherland", "Other", "NWL", 20, true, EntryPolicy.open());
        assertFalse(h(admin, new Request.SaveCountry("", sameCode)).ok(), "the same code twice is refused");
        var rename = new Country(made.id(), "Newland II", "Newlander", "NWL", 20, true, EntryPolicy.open(), 0x336699, List.of("en"), made.flag());
        long stamp = data.territory().stamp();
        assertTrue(h(admin, new Request.SaveCountry(made.id(), rename)).ok());
        assertEquals("Newland II", data.definitions().country(made.id()).orElseThrow().displayName());
        assertTrue(data.territory().stamp() > stamp, "equipment is told to re-resolve");
        assertFalse(h(admin, new Request.SaveCountry("borderlink_custom:nope", rename)).ok());
    }

    @Test
    void machinesWhoseBlockIsGoneAreForgottenButNeverOnTheWordOfAnUnloadedChunk() {
        var a = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 1, 64, 1, UUID::randomUUID);
        var b = data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 2, 64, 2, UUID::randomUUID);
        var s = DashboardService.snapshot(data, presets, admin, OW, 0, 0, List.of(), e -> !e.id().equals(a.id()));
        assertEquals(1, s.equipment().size());
        assertEquals(b.id(), s.equipment().get(0).id());
        assertTrue(data.territory().equipment().get(a.id()).isEmpty());
    }

    @Test
    void aHugeWorldIsCappedNearestFirst() {
        for (int i = 0; i < DashboardSnapshot.MAX_EQUIPMENT + 50; i++) {
            data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, i * 10, 64, 0, UUID::randomUUID);
        }
        var s = DashboardService.snapshot(data, presets, admin, OW, 0, 0, List.of(), e -> true);
        assertEquals(DashboardSnapshot.MAX_EQUIPMENT, s.equipment().size());
        assertTrue(s.equipmentTruncated());
        assertTrue(s.equipment().stream().anyMatch(e -> e.x() == 0), "the nearest is kept");
        assertTrue(s.equipment().stream().noneMatch(e -> e.x() == (DashboardSnapshot.MAX_EQUIPMENT + 49) * 10), "the farthest is dropped");
    }

    @Test
    void theAuditTrailShowsRecentChangesWithWhoMadeThem() {
        h(admin, new Request.AddCountry(FR));
        var a = snap().audit();
        assertEquals(1, a.size());
        assertEquals("Admin", a.get(0).actor());
        assertTrue(a.get(0).summary().contains("France"));
    }

    // ------------------------------------------------------------------ what a country administrator may learn

    @Test
    void aCountryAdministratorSeesAdministrativeDataOnlyForTheirOwnCountries() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        UUID frAdminId = UUID.randomUUID();
        data.territory().admins().add(FR, frAdminId, "Frenchie");
        data.territory().admins().add(UK, UUID.randomUUID(), "Brit");
        data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Holder", data.definitions().country(FR).orElseThrow(), 100L);
        data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Holder2", data.definitions().country(UK).orElseThrow(), 100L);
        // two audit entries: one about each country, and one server-wide
        data.territory().audit().add(NOW, admin.id(), "Admin", "about france", List.of(FR));
        data.territory().audit().add(NOW + 1, admin.id(), "Admin", "about the UK", List.of(UK));
        data.territory().audit().add(NOW + 2, admin.id(), "Admin", "server-wide", List.of());

        Actor fr = new Actor(frAdminId, "Frenchie", false, java.util.Set.of(FR));
        var online = List.of(new DashboardSnapshot.PlayerInfo(UUID.randomUUID(), "Somebody"));
        var s = DashboardService.snapshot(data, presets, fr, OW, 0, 0, online, e -> true);

        var seen = s.audit().stream().map(DashboardSnapshot.AuditInfo::summary).toList();
        assertTrue(seen.contains("about france"));
        assertFalse(seen.contains("about the UK"), "another country's history");
        assertFalse(seen.contains("server-wide"), "server-wide history");
        assertFalse(seen.stream().anyMatch(t -> t.contains("United Kingdom")), "setup of another country");
        var france = s.countries().stream().filter(c -> c.id().equals(FR)).findFirst().orElseThrow();
        var uk = s.countries().stream().filter(c -> c.id().equals(UK)).findFirst().orElseThrow();
        assertEquals(1, france.passports());
        assertEquals(DashboardSnapshot.HIDDEN, uk.passports(), "another country's passport total is not theirs to know");
        assertEquals(1, france.admins().size());
        assertTrue(uk.admins().isEmpty(), "another country's administrators are not listed");
        assertFalse(uk.removable());
        assertTrue(s.players().isEmpty(), "the online-player list is only for appointing administrators");
        assertTrue(s.countries().size() == 2, "geography stays shared");
    }

    @Test
    void aGlobalAdministratorStillSeesEverything() {
        h(admin, new Request.AddCountry(FR));
        data.territory().audit().add(NOW, admin.id(), "Admin", "server-wide", List.of());
        data.territory().audit().add(NOW + 1, admin.id(), "Admin", "about france", List.of(FR));
        data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Holder", data.definitions().country(FR).orElseThrow(), 100L);
        var s = DashboardService.snapshot(data, presets, admin, OW, 0, 0, List.of(new DashboardSnapshot.PlayerInfo(UUID.randomUUID(), "P")), e -> true);
        assertTrue(s.audit().stream().anyMatch(a -> a.summary().equals("server-wide")));
        assertEquals(1, s.countries().get(0).passports());
        assertEquals(1, s.players().size());
    }

    @Test
    void anAuditEntryWrittenBeforeScopingExistedIsGlobalOnly() {
        var old = new io.github.alexpitcher.borderlink.core.territory.AuditLog.Entry(NOW, admin.id(), "Admin", "legacy");
        assertTrue(old.visibleTo(true, java.util.Set.of()));
        assertFalse(old.visibleTo(false, java.util.Set.of(FR)));
    }

    @Test
    void equipmentConfigurationOfOtherCountriesIsRedactedButItsExistenceStaysPublic() {
        h(admin, new Request.AddCountry(FR));
        h(admin, new Request.AddCountry(UK));
        var info = new DashboardSnapshot.EquipmentInfo(UUID.randomUUID(), "borderlink:gate", OW, 1, 2, 3, Status.CROSSING, UK, UK, FR, UK,
                io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY,
                new io.github.alexpitcher.borderlink.core.territory.GateSetting(Direction.ARRIVAL, FR, "", LaneMode.ALL), true);
        Actor fr = new Actor(UUID.randomUUID(), "F", false, java.util.Set.of(FR));
        // the UK gate is not run by France and does not stand in France
        var red = DashboardService.redact(info, fr);
        assertEquals(UK, red.location());
        assertEquals("", red.origin());
        assertEquals(io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE, red.setting());
        assertSame(info, DashboardService.redact(info, new Actor(UUID.randomUUID(), "U", false, java.util.Set.of(UK))));
    }

    private static final String NETHER = "minecraft:the_nether";

    private DashboardSnapshot snapIn(String dimension) {
        return DashboardService.snapshot(data, presets, admin, dimension, 0, 0, List.of(), e -> true);
    }

    private io.github.alexpitcher.borderlink.core.dashboard.Reply hIn(String dimension, Request r) {
        return DashboardService.handle(data, presets, admin, dimension, r, NOW, id -> java.util.Optional.ofNullable(online.get(id)));
    }

    private void twoNetworks() {
        hIn(OW, new Request.AddCountry(FR));
        hIn(NETHER, new Request.AddCountry(UK));
        hIn(OW, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))));
        assertTrue(hIn(NETHER, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(UK, NETHER, new Rect(0, 0, 49, 49))))).ok());
    }

    @Test
    void eachDimensionSeesOnlyItsOwnCountriesTerritoryAndMachinesEvenAtIdenticalCoordinates() {
        twoNetworks();
        data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, OW, 5, 64, 5, UUID::randomUUID);
        data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, NETHER, 5, 64, 5, UUID::randomUUID);
        var ow = snapIn(OW);
        var nether = snapIn(NETHER);
        assertEquals(List.of(FR), ow.countries().stream().map(c -> c.country().id()).toList());
        assertEquals(List.of(UK), nether.countries().stream().map(c -> c.country().id()).toList());
        assertTrue(ow.regions().stream().allMatch(r -> r.dimension().equals(OW)) && ow.regions().size() == 1);
        assertTrue(nether.regions().stream().allMatch(r -> r.dimension().equals(NETHER)) && nether.regions().size() == 1);
        assertEquals(1, ow.equipment().size());
        assertEquals(OW, ow.equipment().get(0).dimension());
        assertEquals(1, nether.equipment().size());
        assertEquals(NETHER, nether.equipment().get(0).dimension());
        assertEquals(1, ow.countries().get(0).regions());
    }

    @Test
    void anUnplacedDashboardCountryStaysInItsOwnDimensionWhileAnImportedOneCanBePlacedAnywhere() {
        TerritoryService.addCountry(data, presets, admin, FR, null, NOW);
        assertEquals(1, snapIn(OW).countries().size(), "a datapack/imported country has no dimension yet so it can be placed anywhere");
        assertEquals(1, snapIn(NETHER).countries().size());

        hIn(OW, new Request.AddCountry(UK));
        assertEquals(2, snapIn(OW).countries().size(), "a country added from Overworld's dashboard belongs to Overworld immediately");
        assertEquals(1, snapIn(NETHER).countries().size(), "and never leaks into the Nether before its territory is drawn");
        assertEquals("borderlink.dash.err.other_dimension",
                hIn(NETHER, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(UK, NETHER, new Rect(0, 0, 9, 9))))).key());
    }

    @Test
    void anotherDimensionsCountriesRegionsAndMachinesCannotBeChangedFromHere() {
        twoNetworks();
        var nether = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, NETHER, 5, 64, 5, UUID::randomUUID);
        String ukRegion = data.territory().map().regionsOf(UK).get(0).id();
        long rev = data.territory().map().revision();
        String refused = "borderlink.dash.err.other_dimension";

        assertEquals(refused, h(admin, new Request.RemoveCountry(UK)).key());
        assertEquals(refused, h(admin, new Request.SaveCountry(UK, country(UK, "Renamed", "GBR"))).key());
        assertEquals(refused, h(admin, new Request.AddAdmin(UK, UUID.randomUUID())).key());
        assertEquals(refused, h(admin, new Request.ApplyEdits(rev, List.of(new Edit.Add(FR, NETHER, new Rect(100, 100, 120, 120))))).key());
        assertEquals(refused, h(admin, new Request.ApplyEdits(rev, List.of(new Edit.Remove(ukRegion)))).key());
        assertEquals(refused, h(admin, new Request.ApplyEdits(rev, List.of(new Edit.Reshape(ukRegion, new Rect(0, 0, 9, 9))))).key());
        assertEquals(refused, h(admin, new Request.ConfigureGate(nether.id(), Direction.ARRIVAL, FR, "", LaneMode.ALL)).key());
        assertEquals(refused, h(admin, new Request.ClearGateChoice(nether.id())).key());

        assertTrue(data.definitions().country(UK).isPresent(), "nothing was removed or renamed");
        assertEquals("United Kingdom", data.definitions().country(UK).get().displayName());
        assertEquals(1, data.territory().map().regionsOf(UK).size());
        assertEquals(rev, data.territory().map().revision(), "no edit was applied");
    }

    @Test
    void aGateCannotBePointedAtACountryOfAnotherDimension() {
        twoNetworks();
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 5, 64, 5, UUID::randomUUID);
        assertEquals("borderlink.dash.err.other_dimension", h(admin, new Request.ConfigureGate(gate.id(), Direction.ARRIVAL, UK, "", LaneMode.ALL)).key());
        assertEquals("borderlink.dash.err.other_dimension", h(admin, new Request.ConfigureGate(gate.id(), Direction.ARRIVAL, FR, UK, LaneMode.ALL)).key());
    }

    @Test
    void thePresetCanBeAddedAgainInAnotherDimensionAsItsOwnIndependentCountry() {
        h(admin, new Request.AddCountry(FR));
        hIn(OW, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(FR, OW, new Rect(0, 0, 49, 49)))));
        assertTrue(snapIn(NETHER).presets().stream().noneMatch(p -> p.country().id().equals(FR) && p.added()), "the Nether has not got France yet");
        assertTrue(snapIn(OW).presets().stream().anyMatch(p -> p.country().id().equals(FR) && p.added()));

        assertTrue(hIn(NETHER, new Request.AddCountry(FR)).ok(), "a second, independent France for the Nether");
        String copy = FR + "_the_nether";
        assertTrue(data.definitions().country(copy).isPresent());
        assertEquals("France", data.definitions().country(copy).get().displayName());
        assertTrue(snapIn(NETHER).presets().stream().anyMatch(p -> p.country().id().equals(FR) && p.added()));
        assertEquals("borderlink.dash.err.country_exists", hIn(NETHER, new Request.AddCountry(FR)).key(), "but only once per dimension");

        assertTrue(hIn(NETHER, new Request.ApplyEdits(data.territory().map().revision(), List.of(new Edit.Add(copy, NETHER, new Rect(0, 0, 49, 49))))).ok(),
                "the same coordinates in the other dimension are free");
        assertEquals(List.of(copy), snapIn(NETHER).countries().stream().map(c -> c.country().id()).toList(), "once placed it belongs to the Nether only");
        assertEquals(List.of(FR), snapIn(OW).countries().stream().map(c -> c.country().id()).toList());
        assertTrue(hIn(NETHER, new Request.SaveCountry(copy, data.definitions().country(copy).get())).ok(), "a copy can still be edited");
    }

    @Test
    void onlyAnOperatorChangesWhetherPassportsWorkAcrossDimensionsAndItIsAudited() {
        assertFalse(data.passportsAcrossDimensions(), "off by default: each dimension is its own network");
        assertEquals("borderlink.dash.err.unauthorized", h(new Actor(UUID.randomUUID(), "Marie", false, java.util.Set.of(FR)), new Request.SetPassportsAcrossDimensions(true)).key());
        assertFalse(data.passportsAcrossDimensions());
        assertTrue(h(admin, new Request.SetPassportsAcrossDimensions(true)).ok());
        assertTrue(data.passportsAcrossDimensions());
        assertTrue(snap().passportsAcrossDimensions());
        assertTrue(data.territory().audit().latestVisibleTo(5, true, java.util.Set.of()).stream().anyMatch(a -> a.summary().contains("across dimensions")));
        assertTrue(h(admin, new Request.SetPassportsAcrossDimensions(false)).ok());
        assertFalse(snap().passportsAcrossDimensions());
    }

    @Test
    void aCheckpointOnlyTakesPassportsOfItsOwnDimensionUnlessTheServerAcceptsThemAcross() {
        twoNetworks();                                   // France in the overworld, the United Kingdom in the Nether
        var atNether = NetworkScope.recognisedIssuers(data, NETHER);
        assertFalse(atNether.test(FR), "a French passport is not taken in the Nether");
        assertTrue(atNether.test(UK));
        assertTrue(NetworkScope.recognisedIssuers(data, OW).test(FR));
        assertFalse(NetworkScope.recognisedAtDestination(data, UK, OW).test(FR), "a journey to the UK's network");
        data.setPassportsAcrossDimensions(true);
        assertTrue(NetworkScope.recognisedIssuers(data, NETHER).test(FR));
        assertTrue(NetworkScope.recognisedAtDestination(data, UK, OW).test(FR));
    }

    @Test
    void theSettingSurvivesASaveAndReload() {
        data.setPassportsAcrossDimensions(true);
        var back = BorderLinkData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        assertTrue(back.passportsAcrossDimensions());
        data.setPassportsAcrossDimensions(false);
        assertFalse(BorderLinkData.load(data.save(new net.minecraft.nbt.CompoundTag())).passportsAcrossDimensions());
        assertFalse(BorderLinkData.load(new net.minecraft.nbt.CompoundTag()).passportsAcrossDimensions(), "a save from before the setting existed loads as off");
    }
}
