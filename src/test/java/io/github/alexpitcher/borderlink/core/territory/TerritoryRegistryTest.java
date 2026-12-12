package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TerritoryRegistryTest {

    private static final String OW = "minecraft:overworld";
    private static final Set<String> COUNTRIES = Set.of("fr", "uk", "de");

    private static TerritoryRegistry.Outcome apply(TerritoryRegistry t, long rev, Edit... edits) {
        return t.applyBatch(List.of(edits), rev, COUNTRIES::contains);
    }

    private static Edit.Add add(String c, int x1, int z1, int x2, int z2) {
        return new Edit.Add(c, OW, Rect.ofCorners(x1, z1, x2, z2));
    }

    @Test
    void rectNormalisesCornersAndIsInclusive() {
        Rect r = Rect.ofCorners(10, 20, -5, 3);
        assertEquals(new Rect(-5, 3, 10, 20), r);
        assertEquals(16, r.width());
        assertTrue(r.contains(-5, 3) && r.contains(10, 20));
        assertFalse(r.contains(11, 20));
        assertThrows(IllegalArgumentException.class, () -> new Rect(5, 0, 4, 0));
    }

    @Test
    void addAssignsStableIdsAndBumpsRevisionOnce() {
        TerritoryRegistry t = new TerritoryRegistry();
        var o = apply(t, 0, add("fr", 0, 0, 99, 99), add("uk", 200, 0, 299, 99));
        assertTrue(o.ok());
        assertEquals(1, t.revision());
        assertEquals(List.of("r1", "r2"), o.added().stream().map(Region::id).toList());
        assertEquals("fr", t.countryAt(OW, 50, 50).orElseThrow());
        assertEquals("uk", t.countryAt(OW, 250, 5).orElseThrow());
        assertTrue(t.countryAt(OW, 150, 5).isEmpty());
        assertTrue(t.countryAt("minecraft:the_nether", 50, 50).isEmpty(), "regions never apply across dimensions");
    }

    @Test
    void idsAreNeverReusedAfterRemoval() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 9, 9));
        apply(t, 1, new Edit.Remove("r1"));
        var o = apply(t, 2, add("fr", 0, 0, 9, 9));
        assertEquals("r2", o.added().get(0).id());
    }

    @Test
    void staleEditsAreRejectedAndChangeNothing() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 9, 9));
        var o = apply(t, 0, add("uk", 100, 100, 120, 120));
        assertEquals(Rejection.STALE_REVISION, o.rejection());
        assertEquals(1, t.revision());
        assertEquals(1, t.regions().size());
    }

    @Test
    void overlapWithAnotherCountryIsRejectedButSameCountryMayOverlap() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 99, 99));
        var clash = apply(t, 1, add("uk", 50, 50, 150, 150));
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY, clash.rejection());
        assertTrue(clash.detail().contains("r1"));
        assertTrue(apply(t, 1, add("fr", 50, 50, 150, 150)).ok(), "one country may claim overlapping rectangles");
        assertTrue(apply(t, 2, add("uk", 100, 0, 199, 99)).rejection() == Rejection.OVERLAPS_OTHER_COUNTRY, "touching blocks still overlap (inclusive)");
        assertTrue(apply(t, 2, add("uk", 151, 0, 199, 99)).ok(), "adjacent, not overlapping, is fine");
    }

    @Test
    void overlapIsOnlyPerDimension() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 99, 99));
        assertTrue(apply(t, 1, new Edit.Add("uk", "minecraft:the_nether", Rect.ofCorners(0, 0, 99, 99))).ok());
    }

    @Test
    void aBatchIsAtomic() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 99, 99));
        var o = apply(t, 1, add("uk", 500, 500, 600, 600), add("uk", 50, 50, 70, 70));
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY, o.rejection());
        assertEquals(1, o.editIndex());
        assertEquals(1, t.regions().size(), "the valid first edit must not have been kept");
        assertEquals(1, t.revision());
    }

    @Test
    void laterEditsInABatchSeeEarlierOnes() {
        TerritoryRegistry t = new TerritoryRegistry();
        var o = apply(t, 0, add("fr", 0, 0, 99, 99), add("uk", 50, 50, 70, 70));
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY, o.rejection());
    }

    @Test
    void reshapeMovesAndResizesAndChecksOverlap() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 99, 99), add("uk", 200, 0, 299, 99));
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY,
                apply(t, 1, new Edit.Reshape("r1", Rect.ofCorners(0, 0, 250, 99))).rejection());
        var ok = apply(t, 1, new Edit.Reshape("r1", Rect.ofCorners(0, 0, 150, 120)));
        assertTrue(ok.ok());
        assertEquals(1, ok.changed().size());
        assertEquals(121, t.region("r1").orElseThrow().rect().depth());
        assertEquals(Rejection.UNKNOWN_REGION, apply(t, 2, new Edit.Reshape("r9", Rect.ofCorners(0, 0, 5, 5))).rejection());
    }

    @Test
    void unknownCountryBadSizeAndWorldLimitsAreRejected() {
        TerritoryRegistry t = new TerritoryRegistry();
        assertEquals(Rejection.UNKNOWN_COUNTRY, apply(t, 0, add("xx", 0, 0, 9, 9)).rejection());
        assertEquals(Rejection.BAD_SIZE, apply(t, 0, add("fr", 0, 0, 0, 0)).rejection(), "a stray click is not a region");
        assertEquals(Rejection.BAD_SIZE, apply(t, 0, add("fr", 0, 0, TerritoryRegistry.MAX_SPAN, 9)).rejection());
        assertEquals(Rejection.OUT_OF_WORLD, apply(t, 0, add("fr", 0, 0, 30_000_000, 9)).rejection());
        assertEquals(Rejection.BAD_DIMENSION, apply(t, 0, new Edit.Add("fr", "overworld", Rect.ofCorners(0, 0, 9, 9))).rejection());
        assertEquals(0, t.revision(), "nothing above may have changed state");
    }

    @Test
    void emptyAndOversizedBatchesAreRejected() {
        TerritoryRegistry t = new TerritoryRegistry();
        assertEquals(Rejection.EMPTY_BATCH, t.applyBatch(List.of(), 0, COUNTRIES::contains).rejection());
        var many = new java.util.ArrayList<Edit>();
        for (int i = 0; i < TerritoryRegistry.MAX_BATCH + 1; i++) many.add(add("fr", i * 10, 0, i * 10 + 5, 5));
        assertEquals(Rejection.TOO_MANY_EDITS, t.applyBatch(many, 0, COUNTRIES::contains).rejection());
    }

    @Test
    void removingACountryDropsItsRegionsInOneRevision() {
        TerritoryRegistry t = new TerritoryRegistry();
        apply(t, 0, add("fr", 0, 0, 9, 9), add("fr", 100, 0, 109, 9), add("uk", 300, 0, 309, 9));
        long before = t.revision();
        assertEquals(2, t.removeCountry("fr").size());
        assertEquals(before + 1, t.revision());
        assertEquals(1, t.regions().size());
        assertTrue(t.removeCountry("fr").isEmpty());
        assertEquals(before + 1, t.revision(), "removing nothing is not a change");
    }

    @Test
    void restoredRegistryContinuesIdsAfterTheHighestStoredOne() {
        var stored = List.of(new Region("r7", "fr", OW, new Rect(0, 0, 9, 9)));
        TerritoryRegistry t = new TerritoryRegistry(12, 3, stored);
        assertEquals(12, t.revision());
        assertEquals("r8", apply(t, 12, add("uk", 100, 0, 110, 10)).added().get(0).id());
    }
}
