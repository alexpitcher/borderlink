package io.github.alexpitcher.borderlink.api;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.territory.CountryAdmins;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BorderViewTest {

    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private static Country country(String id, String name, String code, int colour) {
        return new Country(id, name, name, code, 30, true, EntryPolicy.open(), colour, List.of("en"), io.github.alexpitcher.borderlink.core.model.Flag.solid(colour), null);
    }

    /** fr: x 0..99, uk: x 100..199 (touching, z 0..99), de: x 300..399; plus a de region in the nether. */
    private static BorderView fixture(CountryAdmins admins) {
        TerritoryRegistry t = new TerritoryRegistry();
        Set<String> ids = Set.of("fr", "uk", "de");
        var o = t.applyBatch(List.of(
                new Edit.Add("fr", OW, new Rect(0, 0, 99, 99)),
                new Edit.Add("uk", OW, new Rect(100, 0, 199, 99)),
                new Edit.Add("de", OW, new Rect(300, 0, 399, 99)),
                new Edit.Add("de", NETHER, new Rect(0, 0, 50, 50))), 0, ids::contains);
        assertTrue(o.ok(), String.valueOf(o.detail()));
        return new BorderView(Map.of("fr", country("fr", "France", "FR", 0x0000FF), "uk", country("uk", "United Kingdom", "GB", 0xFF0000),
                "de", country("de", "Germany", "DE", 0x000000)), t, admins);
    }

    private static BorderView fixture() { return fixture(new CountryAdmins()); }


    @Test
    void languagesKeepTheCountrysOwnOrderNotAlphabetical() {
        var fr = new Country("fr", "France", "France", "FR", 30, true, EntryPolicy.open(), 0x0000FF, List.of("fr", "en"), io.github.alexpitcher.borderlink.core.model.Flag.solid(0x0000FF), null);
        var ch = new Country("ch", "Switzerland", "Swiss", "CH", 30, true, EntryPolicy.open(), 0xFF0000, List.of("de", "fr", "it", "en"), io.github.alexpitcher.borderlink.core.model.Flag.solid(0xFF0000), null);
        var v = new BorderView(Map.of("fr", fr, "ch", ch), new TerritoryRegistry(), new CountryAdmins());
        assertEquals(List.of("fr", "en"), v.country("fr").orElseThrow().languages(), "fr before en: not sorted");
        assertEquals(List.of("de", "fr", "it", "en"), v.country("ch").orElseThrow().languages(), "en last: not sorted");
    }

    @Test
    void theThreeArgumentConstructorStillExistsForConsumersCompiledAgainstOlderApis() throws Exception {
        // A consumer built against API 1.0-1.4 links to ApiCountry(String, String, int); removing it would be a NoSuchMethodError while isCompatible(1004) is true.
        assertNotNull(ApiCountry.class.getConstructor(String.class, String.class, int.class));
        var old = new ApiCountry("x", "X", 0xABCDEF);
        assertEquals("x", old.id());
        assertEquals("X", old.displayName());
        assertEquals(0xABCDEF, old.colour());
        assertEquals(List.of(), old.languages());
        assertEquals(new ApiCountry("x", "X", 0xABCDEF, List.of()), old);
    }
    @Test
    void countriesAreListedById() {
        assertEquals(List.of("de", "fr", "uk"), fixture().countries().stream().map(ApiCountry::id).toList());
        assertEquals("France", fixture().country("fr").orElseThrow().displayName());
        assertEquals(List.of("en"), fixture().country("fr").orElseThrow().languages());
        assertThrows(UnsupportedOperationException.class, () -> fixture().country("fr").orElseThrow().languages().add("x"));
        assertEquals(List.of(), new ApiCountry("x", "X", 0, null).languages());
        assertTrue(fixture().country("xx").isEmpty());
    }

    @Test
    void regionsAreFilteredByDimension() {
        assertEquals(3, fixture().regions(OW).size());
        assertEquals(1, fixture().regions(NETHER).size());
        assertEquals(4, fixture().regions(null).size());
        ApiRegion r = fixture().regions(OW).get(0);
        assertEquals(new ApiRegion("r1", "fr", OW, 0, 0, 99, 99), r);
    }

    @Test
    void positionLookupIncludesEdgesAndStaysInsideItsDimension() {
        BorderView v = fixture();
        assertEquals("fr", v.countryAt(OW, 99, 99));
        assertEquals("uk", v.countryAt(OW, 100, 0));
        assertEquals("", v.countryAt(OW, 100, 100));
        assertEquals("", v.countryAt(OW, 250, 50));
        assertEquals("de", v.countryAt(NETHER, 10, 10));
        assertEquals("", v.countryAt(NETHER, 150, 50));
    }

    @Test
    void areaListsEveryCountryItTouches() {
        BorderView v = fixture();
        assertEquals(Set.of("fr", "uk"), v.countriesIn(OW, 99, 50, 100, 50));
        assertEquals(Set.of("fr", "uk", "de"), v.countriesIn(OW, 399, 99, 0, 0));
        assertEquals(Set.of(), v.countriesIn(OW, 200, 0, 299, 99));
        assertEquals(Set.of("de"), v.countriesIn(NETHER, 0, 0, 1000, 1000));
    }

    @Test
    void lineBetweenTouchingCountriesCrossesExactlyOnceAtTheSharedEdge() {
        List<BorderCrossing> c = fixture().crossings(OW, 10, 50, 190, 50);
        assertEquals(1, c.size());
        assertEquals("fr", c.get(0).fromCountryId());
        assertEquals("uk", c.get(0).toCountryId());
        assertTrue(c.get(0).betweenCountries());
        assertEquals(100.0, c.get(0).x(), 1e-9);
        assertEquals(50.5, c.get(0).z(), 1e-9);
    }

    @Test
    void lineAcrossOpenLandReportsLeavingAndEnteringCountries() {
        List<BorderCrossing> c = fixture().crossings(OW, 50, 50, 350, 50);
        assertEquals(List.of("fr>uk", "uk>", ">de"), c.stream().map(x -> x.fromCountryId() + ">" + x.toCountryId()).toList());
        assertTrue(c.get(0).betweenCountries());
        assertFalse(c.get(1).betweenCountries());
        assertTrue(c.get(0).t() < c.get(1).t() && c.get(1).t() < c.get(2).t());
        assertEquals(List.of("fr", "uk", "de"), fixture().countriesAlong(OW, 50, 50, 350, 50));
    }

    @Test
    void reverseLineGivesReverseOrder() {
        assertEquals(List.of("de", "uk", "fr"), fixture().countriesAlong(OW, 350, 50, 50, 50));
        List<BorderCrossing> c = fixture().crossings(OW, 190, 50, 10, 50);
        assertEquals("uk", c.get(0).fromCountryId());
        assertEquals("fr", c.get(0).toCountryId());
    }

    @Test
    void lineInsideOneCountryOrNoCountryHasNoCrossings() {
        assertTrue(fixture().crossings(OW, 1, 1, 98, 98).isEmpty());
        assertTrue(fixture().crossings(OW, 500, 500, 600, 700).isEmpty());
        assertEquals(List.of(), fixture().countriesAlong(OW, 500, 500, 600, 700));
        assertEquals(List.of("fr"), fixture().countriesAlong(OW, 1, 1, 98, 98));
    }

    @Test
    void singlePointLineIsOneStateAndNoCrossing() {
        assertTrue(fixture().crossings(OW, 5, 5, 5, 5).isEmpty());
        assertEquals(List.of("uk"), fixture().countriesAlong(OW, 150, 5, 150, 5));
    }

    @Test
    void diagonalThroughTheSharedCornerIsDeterministic() {
        // (95,95) fr -> (105,-5) is outside z range at the end; passes uk then leaves the northern edge.
        List<BorderCrossing> c = fixture().crossings(OW, 95, 5, 105, -5);
        assertEquals("fr", c.get(0).fromCountryId());
        assertEquals(c, fixture().crossings(OW, 95, 5, 105, -5));
        assertTrue(c.size() >= 1);
    }

    @Test
    void anotherDimensionIsIndependent() {
        assertTrue(fixture().crossings(NETHER, 0, 0, 40, 40).isEmpty());
        assertEquals(List.of("de"), fixture().countriesAlong(NETHER, 0, 0, 40, 40));
        assertEquals(List.of("de", ""), fixture().crossings(NETHER, 10, 10, 120, 10).stream().flatMap(x -> java.util.stream.Stream.of(x.fromCountryId(), x.toCountryId())).toList());
    }

    @Test
    void administratorsAreReportedPerCountry() {
        CountryAdmins admins = new CountryAdmins();
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        admins.add("fr", alice, "alice");
        admins.add("uk", alice, "alice");
        BorderView v = fixture(admins);
        assertEquals(Set.of("fr", "uk"), v.administeredBy(alice));
        assertTrue(v.isAdministrator(alice, "fr"));
        assertFalse(v.isAdministrator(alice, "de"));
        assertEquals(Set.of(), v.administeredBy(bob));
        assertFalse(v.isAdministrator(null, "fr"));
    }

    @Test
    void versionPolicy() {
        assertEquals(1005, BorderLinkApi.API_VERSION);
        assertTrue(BorderLinkApi.isCompatible(1000));
        assertTrue(BorderLinkApi.isCompatible(1001));
        assertTrue(BorderLinkApi.isCompatible(1002));
        assertTrue(BorderLinkApi.isCompatible(1003));
        assertTrue(BorderLinkApi.isCompatible(1004));
        assertTrue(BorderLinkApi.isCompatible(1005));
        assertFalse(BorderLinkApi.isCompatible(1006), "a consumer needing a newer minor than this build must not start");
        assertFalse(BorderLinkApi.isCompatible(2000));
        assertFalse(BorderLinkApi.isCompatible(999));
    }
}
