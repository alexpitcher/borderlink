package io.github.alexpitcher.borderlink.core.dashboard;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.*;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DashboardModelTest {

    private static final String OW = "minecraft:overworld", NETHER = "minecraft:the_nether";

    private static final DashboardSnapshot.Viewer VIEWER = new DashboardSnapshot.Viewer(true, java.util.Set.of());

    private static CountryInfo country(String id, String name, String code) {
        return new CountryInfo(new io.github.alexpitcher.borderlink.core.model.Country(id, name, name + "n", code, 30, true,
                io.github.alexpitcher.borderlink.core.model.EntryPolicy.open(), 0x336699, List.of("en"), Flag.solid(0x336699)), 0, 0, 0, true, "", List.of());
    }

    private static DashboardSnapshot snap(long rev, List<Region> regions, List<EquipmentInfo> eq) {
        return new DashboardSnapshot(rev, OW, 0, 0, VIEWER,
                List.of(country("a:fr", "France", "FRA"), country("a:uk", "United Kingdom", "GBR"), country("a:de", "Germany", "DEU")),
                List.of(), regions, eq, false, List.of(), List.of());
    }

    private static DashboardModel model() { return new DashboardModel(snap(5, List.of(new Region("r1", "a:fr", OW, new Rect(0, 0, 49, 49))), List.of())); }

    @Test
    void opensWithTheFirstCountrySelected() {
        assertEquals("a:fr", model().selectedCountryId().orElseThrow());
    }

    @Test
    void searchMatchesNameCodeAndIdIgnoringCase() {
        DashboardModel m = model();
        m.setSearch("kin");
        assertEquals(List.of("a:uk"), m.filteredCountries().stream().map(CountryInfo::id).toList());
        m.setSearch("deu");
        assertEquals(List.of("a:de"), m.filteredCountries().stream().map(CountryInfo::id).toList());
        m.setSearch("A:F");
        assertEquals(List.of("a:fr"), m.filteredCountries().stream().map(CountryInfo::id).toList());
        m.setSearch("  ");
        assertEquals(3, m.filteredCountries().size());
        m.setSearch("zzz");
        assertTrue(m.filteredCountries().isEmpty());
    }

    @Test
    void drawingClaimsLandForTheSelectedCountryOnlyInTheVisibleDimension() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        assertTrue(m.addRegion(new Rect(100, 0, 149, 49)).isPresent());
        assertEquals(2, m.visibleItems().size());
        m.setDimension(NETHER);
        assertTrue(m.visibleItems().isEmpty(), "regions in another dimension are not shown");
        assertTrue(m.addRegion(new Rect(0, 0, 49, 49)).isPresent(), "the same coordinates are free in another dimension");
        assertEquals(List.of(OW, NETHER), m.dimensions());
    }

    @Test
    void anOverlappingDrawIsRefusedWithoutChangingAnything() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        assertTrue(m.addRegion(new Rect(40, 40, 80, 80)).isEmpty());
        assertFalse(m.dirty());
        assertTrue(m.check(null, new Rect(40, 40, 80, 80), "a:uk").isPresent());
    }

    @Test
    void selectingARegionSelectsItsCountry() {
        DashboardModel m = model();
        m.selectCountry("a:de");
        m.selectRegion("r1");
        assertEquals("a:fr", m.selectedCountryId().orElseThrow());
        assertEquals("r1", m.selectedRegionId().orElseThrow());
        m.selectCountry("a:uk");
        assertTrue(m.selectedRegionId().isEmpty(), "switching country drops a region that is not theirs");
    }

    @Test
    void saveSendsOnePlannedBatchAndBlocksUntilTheServerAnswers() {
        DashboardModel m = model();
        assertTrue(m.save().isEmpty());
        assertEquals("borderlink.dash.status.nothing_to_save", m.statusKey());
        m.selectCountry("a:uk");
        m.addRegion(new Rect(100, 0, 149, 49));
        var req = m.save().orElseThrow();
        assertEquals(new Request.ApplyEdits(5, List.of(new Edit.Add("a:uk", OW, new Rect(100, 0, 149, 49)))), req);
        assertTrue(m.busy());
        assertTrue(m.save().isEmpty(), "no second save while one is in flight");
        assertTrue(m.addCountry("x").isEmpty());
    }

    @Test
    void aSuccessfulSaveAdoptsTheServersMap() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        m.addRegion(new Rect(100, 0, 149, 49));
        m.save();
        m.onSnapshot(snap(6, List.of(new Region("r1", "a:fr", OW, new Rect(0, 0, 49, 49)), new Region("r2", "a:uk", OW, new Rect(100, 0, 149, 49))), List.of()), Reply.ok("borderlink.dash.ok.saved", "1"));
        assertFalse(m.dirty());
        assertFalse(m.busy());
        assertEquals(2, m.visibleItems().size());
        assertTrue(m.visibleItems().stream().noneMatch(DraftMap.Item::isNew));
        assertTrue(m.statusOk());
    }

    @Test
    void aRefusedSaveKeepsTheAdminsWorkAndSaysWhy() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        m.addRegion(new Rect(100, 0, 149, 49));
        m.save();
        m.onSnapshot(snap(5, List.of(new Region("r1", "a:fr", OW, new Rect(0, 0, 49, 49))), List.of()), Reply.fail("borderlink.dash.err.stale_revision", "x"));
        assertTrue(m.dirty(), "the drawing survives a refusal");
        assertFalse(m.statusOk());
        assertEquals("borderlink.dash.err.stale_revision", m.statusKey());
    }

    @Test
    void someoneElsesSaveDoesNotEraseMyDrawingButMayDropAClashingPart() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        m.addRegion(new Rect(100, 0, 149, 49));
        m.addRegion(new Rect(200, 0, 249, 49));
        // the other admin gave France the land of my first rectangle
        m.onSnapshot(snap(6, List.of(new Region("r1", "a:fr", OW, new Rect(0, 0, 49, 49)), new Region("r2", "a:fr", OW, new Rect(90, 0, 160, 49))), List.of()), Reply.ok("borderlink.dash.ok.refreshed"));
        assertEquals(1, m.draft().pendingCount());
        assertEquals("borderlink.dash.status.rebased", m.statusKey());
        assertEquals(List.of("1"), m.statusArgs());
    }

    @Test
    void addingACountrySelectsItWhenItArrives() {
        DashboardModel m = model();
        assertTrue(m.addCountry("a:es").isPresent());
        var withSpain = new DashboardSnapshot(5, OW, 0, 0, VIEWER, List.of(country("a:fr", "France", "FRA"), country("a:es", "Spain", "ESP")), List.of(), List.of(new Region("r1", "a:fr", OW, new Rect(0, 0, 49, 49))), List.of(), false, List.of(), List.of());
        m.onSnapshot(withSpain, Reply.ok("borderlink.dash.ok.country_added", "Spain"));
        assertEquals("a:es", m.selectedCountryId().orElseThrow());
    }

    @Test
    void removingTheSelectedCountryFallsBackToAnother() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        m.removeCountry("a:uk");
        m.onSnapshot(new DashboardSnapshot(6, OW, 0, 0, VIEWER, List.of(country("a:fr", "France", "FRA")), List.of(), List.of(), List.of(), false, List.of(), List.of()), Reply.ok("borderlink.dash.ok.country_removed", "UK"));
        assertEquals("a:fr", m.selectedCountryId().orElseThrow());
    }

    @Test
    void gatesNeedingADirectionAreFoundInEveryDimension() {
        var gate = new EquipmentInfo(UUID.randomUUID(), "borderlink:gate", NETHER, 1, 2, 3, Status.NEEDS_DIRECTION, "a:fr", "", "", "", io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY, io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE, false);
        var ok = new EquipmentInfo(UUID.randomUUID(), "borderlink:gate", OW, 1, 2, 3, Status.CROSSING, "a:fr", "a:fr", "a:uk", "a:fr", io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY, io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE, false);
        DashboardModel m = new DashboardModel(snap(5, List.of(), List.of(gate, ok)));
        assertEquals(List.of(gate), m.needsDirection());
        assertEquals(List.of(ok), m.equipmentHere());
        assertTrue(m.dimensions().contains(NETHER));
    }

    @Test
    void cancelDiscardsEverythingUnsaved() {
        DashboardModel m = model();
        m.selectCountry("a:uk");
        m.addRegion(new Rect(100, 0, 149, 49));
        m.selectRegion("r1");
        m.removeSelectedRegion();
        assertTrue(m.dirty());
        m.discard();
        assertFalse(m.dirty());
        assertEquals(1, m.visibleItems().size());
        assertEquals(new Rect(0, 0, 49, 49), m.visibleItems().get(0).rect());
    }

    @Test
    void sizeLabelUsesTrueBlockCounts() {
        assertEquals("10 × 4", DashboardModel.sizeLabel(new Rect(0, 0, 9, 3)));
    }
}
