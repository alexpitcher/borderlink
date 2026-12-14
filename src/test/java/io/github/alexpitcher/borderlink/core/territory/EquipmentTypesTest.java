package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.Clearance;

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

    private static Equipment configured(Equipment e, Direction d, String foreign, String authority, LaneMode lane) {
        return e.withSetting(new GateSetting(d, foreign, authority, lane));
    }

    @Test
    void aGateStandingInOneCountryInheritsItsJurisdictionButNeedsADirection() {
        Equipment inFrance = new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50).withApproach(10, 50, 20, 50);
        var a = assign(inFrance);
        assertEquals(new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, "fr"), a);
        assertTrue(a.needsAdminChoice());
    }

    @Test
    void anArrivalGateInsideFranceIsFrenchEntryControlFromTheChosenCountry() {
        Equipment g = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50), Direction.ARRIVAL, "uk", "", LaneMode.ALL);
        var c = (Assignment.Crossing) assign(g);
        assertEquals("fr", c.location());
        assertEquals("fr", c.authority());
        assertEquals(Clearance.ENTRY, c.clearance());
        assertEquals("uk", c.origin());
        assertEquals("fr", c.destination());
        assertFalse(c.foreignControlled());
    }

    @Test
    void aDepartureGateInsideTheSameStationIsFrenchDepartureControlToTheChosenCountry() {
        Equipment g = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 16, 64, 50), Direction.DEPARTURE, "uk", "", LaneMode.ALL);
        var c = (Assignment.Crossing) assign(g);
        assertEquals("fr", c.location());
        assertEquals("fr", c.authority());
        assertEquals(Clearance.DEPARTURE, c.clearance());
        assertEquals("fr", c.origin());
        assertEquals("uk", c.destination());
    }

    @Test
    void aForeignControlledGateStandsInOneCountryAndIsRunByTheOther() {
        // British officers posted in a French station: stands in France, travellers going to the UK, UK entry control.
        Equipment g = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50), Direction.DEPARTURE, "uk", "uk", LaneMode.ALL);
        var c = (Assignment.Crossing) assign(g);
        assertEquals("fr", c.location());
        assertEquals("uk", c.authority());
        assertEquals(Clearance.ENTRY, c.clearance());
        assertTrue(c.foreignControlled());
        assertEquals("fr", c.origin());
        assertEquals("uk", c.destination());
    }

    @Test
    void aSettingThatNoLongerFitsDisablesTheGateInsteadOfGuessing() {
        Equipment gone = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50), Direction.ARRIVAL, "zz", "", LaneMode.ALL);
        assertEquals(Assignment.Reason.INVALID_SETTING, ((Assignment.Unassigned) assign(gone)).reason());
        Equipment same = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50), Direction.ARRIVAL, "fr", "", LaneMode.ALL);
        assertEquals(Assignment.Reason.INVALID_SETTING, ((Assignment.Unassigned) assign(same)).reason(), "the foreign country cannot be the country it stands in");
        Equipment badAuthority = configured(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 15, 64, 50), Direction.ARRIVAL, "uk", "de", LaneMode.ALL);
        assertEquals(Assignment.Reason.INVALID_SETTING, ((Assignment.Unassigned) assign(badAuthority)).reason(), "the authority must be one end of the journey");
    }

    @Test
    void aLaneWhoseTwoEndsAreInTwoCountriesIsACrossingTheMapCanInferAlone() {
        var c = (Assignment.Crossing) assign(gate(95, 50, 104, 50));
        assertEquals(Assignment.Basis.STRADDLES_BOUNDARY, c.basis());
        assertEquals("fr", c.origin());
        assertEquals("uk", c.destination());
        assertEquals(Clearance.ENTRY, c.clearance());
        var back = (Assignment.Crossing) assign(gate(104, 50, 95, 50));
        assertEquals("uk", back.origin());
    }

    @Test
    void gateOutsideEverythingIsOutside() {
        Equipment far = new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.GATE, OW, 500, 64, 500);
        assertEquals(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ((Assignment.Unassigned) assign(far)).reason());
        assertEquals(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ((Assignment.Unassigned) assign(configured(far, Direction.ARRIVAL, "uk", "", LaneMode.ALL))).reason());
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
                    .orElse(new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ""));
        }
    };

    @Test
    void anAddonTypeRegistersAndIsAssignedLikeABuiltInOne() {
        types.register(ADDON_TERMINAL);
        Equipment t = new Equipment(UUID.randomUUID(), "mymod:terminal", OW, 20, 64, 20);
        assertEquals(new Assignment.Home("fr"), assign(t));
        assertEquals(6, types.all().size(), "built-ins (gate, kiosk, security light, sounder and beacon) plus the addon");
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
