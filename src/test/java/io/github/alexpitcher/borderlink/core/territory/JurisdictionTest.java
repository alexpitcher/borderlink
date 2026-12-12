package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JurisdictionTest {

    private static final String OW = "minecraft:overworld";
    private static final Set<String> COUNTRIES = Set.of("fr", "uk", "de");

    private static TerritoryRegistry map() {
        TerritoryRegistry t = new TerritoryRegistry();
        t.applyBatch(List.of(new Edit.Add("fr", OW, new Rect(0, 0, 99, 99)), new Edit.Add("uk", OW, new Rect(100, 0, 199, 99))), 0, COUNTRIES::contains);
        return t;
    }

    private static Equipment gate() { return new Equipment(UUID.randomUUID(), Equipment.Kind.GATE, OW, 99, 64, 50); }

    /** A gate whose lane runs from (ex, ez) to (xx, xz). */
    private static Equipment gate(int ex, int ez, int xx, int xz) { return gate().withApproach(ex, ez, xx, xz); }

    private static Equipment gate(Equipment e, int ex, int ez, int xx, int xz) { return e.withApproach(ex, ez, xx, xz); }

    @Test
    void gateBetweenTwoCountriesIsABorderInTheDirectionOfTravel() {
        var r = Jurisdiction.gate(map(), gate(95, 50, 104, 50), COUNTRIES::contains);
        assertEquals(Jurisdiction.Kind.BORDER, r.kind());
        assertEquals("fr", r.from());
        assertEquals("uk", r.to());
        var back = Jurisdiction.gate(map(), gate(104, 50, 95, 50), COUNTRIES::contains);
        assertEquals("uk", back.from());
        assertEquals("fr", back.to());
    }

    @Test
    void gateInsideOneCountryIsDomesticNotABorder() {
        var r = Jurisdiction.gate(map(), gate(10, 50, 20, 50), COUNTRIES::contains);
        assertEquals(Jurisdiction.Kind.DOMESTIC, r.kind());
        assertFalse(r.isBorder());
    }

    @Test
    void gateOutsideEverythingIsOutside() {
        assertEquals(Jurisdiction.Kind.OUTSIDE, Jurisdiction.gate(map(), gate(500, 500, 510, 500), COUNTRIES::contains).kind());
    }

    @Test
    void gateWithOnlyOneSideClaimedIsAmbiguousAndSaysWhichSide() {
        var entryKnown = Jurisdiction.gate(map(), gate(95, 50, 300, 50), COUNTRIES::contains);
        assertEquals(Jurisdiction.Kind.AMBIGUOUS, entryKnown.kind());
        assertTrue(entryKnown.knownIsEntrySide());
        assertEquals("fr", entryKnown.from());
        var exitKnown = Jurisdiction.gate(map(), gate(300, 50, 104, 50), COUNTRIES::contains);
        assertEquals(Jurisdiction.Kind.AMBIGUOUS, exitKnown.kind());
        assertFalse(exitKnown.knownIsEntrySide());
        assertEquals("uk", exitKnown.from());
    }

    @Test
    void anAdminOverrideResolvesAnAmbiguousGate() {
        Equipment g = gate().withOverride("fr", "de");
        var r = Jurisdiction.gate(map(), gate(g, 95, 50, 300, 50), COUNTRIES::contains);
        assertEquals(Jurisdiction.Kind.BORDER, r.kind());
        assertEquals("de", r.to());
        assertTrue(r.byOverride());
    }

    @Test
    void anOverrideNamingAMissingCountryOrTheSameCountryIsIgnored() {
        assertEquals(Jurisdiction.Kind.AMBIGUOUS, Jurisdiction.gate(map(), gate(gate().withOverride("fr", "zz"), 95, 50, 300, 50), COUNTRIES::contains).kind());
        assertEquals(Jurisdiction.Kind.AMBIGUOUS, Jurisdiction.gate(map(), gate(gate().withOverride("fr", "fr"), 95, 50, 300, 50), COUNTRIES::contains).kind());
    }

    @Test
    void kioskJurisdictionIsTheCountryItStandsIn() {
        assertEquals("uk", Jurisdiction.countryAt(map(), OW, 150, 5).orElseThrow());
        assertTrue(Jurisdiction.countryAt(map(), OW, 150, 500).isEmpty());
    }
}
