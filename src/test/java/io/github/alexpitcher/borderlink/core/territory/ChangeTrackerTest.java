package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.api.event.BorderLinkChangedEvent;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Kind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChangeTrackerTest {

    private static final String OW = "minecraft:overworld";

    private static Country country(String id, String name, int colour) {
        return new Country(id, name, name, id.toUpperCase().substring(0, 2), 30, true, EntryPolicy.open(), colour, List.of("en"), Flag.solid(colour), null);
    }

    private final Map<String, Country> countries = new HashMap<>(Map.of("fr", country("fr", "France", 1), "uk", country("uk", "UK", 2)));
    private final TerritoryRegistry map = new TerritoryRegistry();
    private final CountryAdmins admins = new CountryAdmins();
    private final ChangeTracker tracker = new ChangeTracker();

    private List<Change> diff() { return tracker.diff(countries, map.regions(), admins); }

    private void edit(Edit... e) {
        var o = map.applyBatch(List.of(e), map.revision(), countries.keySet()::contains);
        assertTrue(o.ok(), String.valueOf(o.detail()));
    }

    @Test
    void nothingChangedReportsNothingAndBaselineIsSilent() {
        edit(new Edit.Add("fr", OW, new Rect(0, 0, 9, 9)));
        tracker.baseline(countries, map.regions(), admins);
        assertEquals(List.of(), diff());
    }

    @Test
    void countryLifecycle() {
        tracker.baseline(countries, map.regions(), admins);
        countries.put("de", country("de", "Germany", 3));
        assertEquals(List.of(new Change(Kind.COUNTRY_CREATED, "de", "")), diff());
        countries.put("de", country("de", "Deutschland", 3));
        assertEquals(List.of(new Change(Kind.COUNTRY_UPDATED, "de", "")), diff());
        countries.put("de", country("de", "Deutschland", 4));
        assertEquals(List.of(new Change(Kind.COUNTRY_UPDATED, "de", "")), diff());
        countries.remove("de");
        assertEquals(List.of(new Change(Kind.COUNTRY_DELETED, "de", "")), diff());
        assertEquals(List.of(), diff(), "a change is reported once");
    }

    @Test
    void borderAddChangeRemove() {
        tracker.baseline(countries, map.regions(), admins);
        edit(new Edit.Add("fr", OW, new Rect(0, 0, 9, 9)));
        assertEquals(List.of(new Change(Kind.BORDER_ADDED, "fr", "r1")), diff());
        var region = map.region("r1").orElseThrow();
        edit(new Edit.Reshape(region.id(), new Rect(0, 0, 19, 19)));
        assertEquals(List.of(new Change(Kind.BORDER_CHANGED, "fr", "r1")), diff());
        edit(new Edit.Remove("r1"));
        assertEquals(List.of(new Change(Kind.BORDER_REMOVED, "fr", "r1")), diff());
    }

    @Test
    void deletingACountryReportsItsBordersAndAdmins() {
        UUID a = UUID.randomUUID();
        edit(new Edit.Add("uk", OW, new Rect(0, 0, 9, 9)));
        admins.add("uk", a, "a");
        tracker.baseline(countries, map.regions(), admins);
        countries.remove("uk");
        map.removeCountry("uk");
        admins.removeCountry("uk");
        assertEquals(List.of(new Change(Kind.BORDER_REMOVED, "uk", "r1"), new Change(Kind.COUNTRY_DELETED, "uk", ""), new Change(Kind.ADMINS_CHANGED, "uk", "")).stream()
                .map(Change::kind).sorted().toList(), diff().stream().map(Change::kind).sorted().toList());
    }

    @Test
    void administratorsAddedAndRemoved() {
        tracker.baseline(countries, map.regions(), admins);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        admins.add("fr", a, "a");
        assertEquals(List.of(new Change(Kind.ADMINS_CHANGED, "fr", "")), diff());
        admins.add("fr", b, "b");
        assertEquals(List.of(new Change(Kind.ADMINS_CHANGED, "fr", "")), diff());
        admins.remove("fr", a);
        admins.remove("fr", b);
        assertEquals(List.of(new Change(Kind.ADMINS_CHANGED, "fr", "")), diff());
        assertEquals(List.of(), diff());
    }

    @Test
    void several_changes_in_one_step_are_each_reported_in_a_stable_order() {
        tracker.baseline(countries, map.regions(), admins);
        countries.put("de", country("de", "Germany", 3));
        edit(new Edit.Add("uk", OW, new Rect(0, 0, 9, 9)), new Edit.Add("fr", OW, new Rect(100, 0, 109, 9)));
        admins.add("fr", UUID.randomUUID(), "x");
        assertEquals(List.of(new Change(Kind.COUNTRY_CREATED, "de", ""), new Change(Kind.BORDER_ADDED, "fr", "r2"), new Change(Kind.ADMINS_CHANGED, "fr", ""),
                new Change(Kind.BORDER_ADDED, "uk", "r1")), diff());
    }

    @Test
    void everyKindHasAPublicEventKind() {
        for (Kind k : Kind.values()) assertNotNull(BorderLinkChangedEvent.Kind.valueOf(k.name()));
        assertEquals(Set.of(Kind.values().length), Set.of(BorderLinkChangedEvent.Kind.values().length));
    }
}
