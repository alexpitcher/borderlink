package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class EquipmentTypesTest {

    private static final String OW = "minecraft:overworld";
    private static final Set<String> COUNTRIES = Set.of("fr", "uk", "de");
    private static final Predicate<String> EXISTS = COUNTRIES::contains;
    private final EquipmentTypes types = EquipmentTypes.withBuiltins();

    private static TerritoryRegistry map() {
        TerritoryRegistry t = new TerritoryRegistry();
        t.applyBatch(List.of(new Edit.Add("fr", OW, new Rect(0, 0, 99, 99)), new Edit.Add("uk", OW, new Rect(100, 0, 199, 99))), 0, EXISTS);
        return t;
    }

    /** A gate whose lane runs from (ex, ez) to (xx, xz). */
    private static Equipment gate(int ex, int ez, int xx, int xz) {
        return new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 99, 64, 50).withApproach(ex, ez, xx, xz);
    }

    private Assignment assign(Equipment e) { return types.assign(map(), e, EXISTS); }

    @Test
    void gateBetweenTwoCountriesIsABorderInTheDirectionOfTravel() {
        assertEquals(new Assignment.Border("fr", "uk", false), assign(gate(95, 50, 104, 50)));
        assertEquals(new Assignment.Border("uk", "fr", false), assign(gate(104, 50, 95, 50)));
    }

    @Test
    void gateInsideOneCountryIsNotABorder() {
        var a = assign(gate(10, 50, 20, 50));
        assertEquals(new Assignment.Unassigned(Assignment.Reason.NOT_A_BORDER, "fr", true), a);
        assertFalse(a.assigned());
        assertFalse(a.needsAdminChoice(), "nothing an admin could choose: the gate is simply in the wrong place");
    }

    @Test
    void gateOutsideEverythingIsOutside() {
        assertEquals(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ((Assignment.Unassigned) assign(gate(500, 500, 510, 500))).reason());
    }

    @Test
    void oneSidedGateNeedsADirectionAndSaysWhichSideItKnows() {
        var entryKnown = (Assignment.Unassigned) assign(gate(95, 50, 300, 50));
        assertTrue(entryKnown.knownIsEntrySide());
        assertEquals("fr", entryKnown.knownCountry());
        assertTrue(entryKnown.needsAdminChoice());
        var exitKnown = (Assignment.Unassigned) assign(gate(300, 50, 104, 50));
        assertFalse(exitKnown.knownIsEntrySide());
        assertEquals("uk", exitKnown.knownCountry());
    }

    @Test
    void anAdminOverrideResolvesAnAmbiguousGate() {
        var a = assign(gate(95, 50, 300, 50).withOverride("fr", "de"));
        assertEquals(new Assignment.Border("fr", "de", true), a);
    }

    @Test
    void anOverrideNamingAMissingCountryOrTheSameCountryIsIgnored() {
        assertTrue(assign(gate(95, 50, 300, 50).withOverride("fr", "zz")).needsAdminChoice());
        assertTrue(assign(gate(95, 50, 300, 50).withOverride("fr", "fr")).needsAdminChoice());
    }

    @Test
    void kioskBelongsToTheCountryItStandsIn() {
        Equipment inUk = new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.KIOSK, OW, 150, 64, 5);
        Equipment nowhere = new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.KIOSK, OW, 150, 64, 500);
        assertEquals(new Assignment.Home("uk"), assign(inUk));
        assertEquals(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ((Assignment.Unassigned) assign(nowhere)).reason());
    }

    // ---- the extension contract: an addon type needs no change to core code

    private static final EquipmentType ADDON_TERMINAL = new EquipmentType() {
        @Override public String id() { return "mymod:terminal"; }
        @Override public Assignment assign(TerritoryRegistry map, Equipment e, Predicate<String> exists) {
            return map.countryAt(e.dimension(), e.x(), e.z()).<Assignment>map(Assignment.Home::new)
                    .orElse(new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, "", true));
        }
    };

    @Test
    void anAddonTypeRegistersAndIsAssignedLikeABuiltInOne() {
        types.register(ADDON_TERMINAL);
        Equipment t = new Equipment(UUID.randomUUID(), "mymod:terminal", OW, 20, 64, 20);
        assertEquals(new Assignment.Home("fr"), assign(t));
        assertEquals(3, types.all().size(), "built-ins plus the addon");
    }

    @Test
    void equipmentOfAnUninstalledTypeIsReportedNotDropped() {
        Equipment ghost = new Equipment(UUID.randomUUID(), "removedmod:thing", OW, 20, 64, 20);
        var a = (Assignment.Unassigned) assign(ghost);
        assertEquals(Assignment.Reason.UNKNOWN_TYPE, a.reason());
        assertFalse(a.needsAdminChoice());
    }

    @Test
    void twoAddonsCannotSilentlyShadowEachOtherOrABuiltIn() {
        types.register(ADDON_TERMINAL);
        assertThrows(IllegalArgumentException.class, () -> types.register(ADDON_TERMINAL));
        assertThrows(IllegalArgumentException.class, () -> types.register(BuiltinEquipmentTypes.GATE_TYPE));
        assertThrows(IllegalArgumentException.class, () -> types.register(new EquipmentType() {
            @Override public String id() { return "NoNamespace"; }
            @Override public Assignment assign(TerritoryRegistry m, Equipment e, Predicate<String> x) { return null; }
        }));
    }
}
