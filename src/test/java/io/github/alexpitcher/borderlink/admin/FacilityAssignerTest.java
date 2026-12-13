package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Facilities form around gates by where they stand, with no configuration, using the real registries and the real territory assignment. */
class FacilityAssignerTest {

    private static final String OW = "minecraft:overworld";
    private static final String FR = "borderlink:france", UK = "borderlink:united_kingdom";
    private static final TerritoryService.Actor ADMIN = new TerritoryService.Actor(UUID.randomUUID(), "Admin", true);

    private BorderLinkData data;

    private static Country country(String id, String name, String code) {
        return new Country(id, name, name + "n", code, 30, true, EntryPolicy.open());
    }

    @BeforeEach
    void setUp() {
        data = new BorderLinkData();
        data.setDefinitions(new Definitions(java.util.Map.of(FR, country(FR, "France", "FRA"), UK, country(UK, "United Kingdom", "GBR")), java.util.Map.of()));
        var r = TerritoryService.applyEdits(data, ADMIN, data.territory().map().revision(),
                List.of(new Edit.Add(FR, OW, Rect.ofCorners(0, 0, 500, 500)), new Edit.Add(UK, OW, Rect.ofCorners(1000, 0, 1500, 500))), 1L);
        assertTrue(r.ok(), String.valueOf(r));
    }

    /** A gate arrival setting, registered at x,y,z; returns it with its assignment. */
    private Equipment gate(int x, int y, int z, String foreign, String authority) {
        var e = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, x, y, z, UUID::randomUUID)
                .withSetting(new GateSetting(Direction.ARRIVAL, foreign, authority, LaneMode.ALL));
        data.territory().equipment().update(e);
        return e;
    }

    private FacilityAssigner.Outcome assign(Equipment e) {
        Assignment a = BuiltinEquipmentTypes.GATE_TYPE.assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        return FacilityAssigner.assign(data, e, a);
    }

    @Test
    void theFirstGateCreatesAFacilityAndNeighboursJoinWithTheirOwnNumbers() {
        var a = gate(10, 64, 10, UK, ""); var b = gate(13, 64, 10, UK, ""); var c = gate(16, 64, 10, UK, "");
        assertEquals(FacilityAssigner.Outcome.CREATED, assign(a));
        assertEquals(FacilityAssigner.Outcome.JOINED, assign(b));
        assertEquals(FacilityAssigner.Outcome.JOINED, assign(c));
        var fac = data.territory().facilities();
        assertEquals(1, fac.all().size());
        assertEquals("Checkpoint 1", fac.all().iterator().next().name());
        assertEquals(List.of(1, 2, 3), List.of(fac.membershipOf(a.id()).orElseThrow().number(), fac.membershipOf(b.id()).orElseThrow().number(), fac.membershipOf(c.id()).orElseThrow().number()));
        assertEquals(FacilityAssigner.Outcome.UNCHANGED, assign(b), "a lane keeps its number");
    }

    @Test
    void aDistantGateIsAFacilityOfItsOwn() {
        var a = gate(10, 64, 10, UK, ""); var far = gate(200, 64, 10, UK, "");
        assign(a);
        assertEquals(FacilityAssigner.Outcome.CREATED, assign(far));
        assertEquals(2, data.territory().facilities().all().size());
        assertEquals(List.of("Checkpoint 1", "Checkpoint 2"), data.territory().facilities().all().stream().map(f -> f.name()).sorted().toList());
    }

    @Test
    void aGateThatIsNotACrossingIsInNoFacilityAndLeavingFreesItsNumber() {
        var a = gate(10, 64, 10, UK, ""); var b = gate(12, 64, 10, UK, "");
        assign(a); assign(b);
        // the administrator clears b's direction: it is no longer a crossing
        data.territory().equipment().update(b.withSetting(GateSetting.NONE));
        assertEquals(FacilityAssigner.Outcome.LEFT, assign(data.territory().equipment().get(b.id()).orElseThrow()));
        assertTrue(data.territory().facilities().membershipOf(b.id()).isEmpty());
        var c = gate(14, 64, 10, UK, "");
        assign(c);
        assertEquals(2, data.territory().facilities().membershipOf(c.id()).orElseThrow().number());
    }

    @Test
    void aGateThatChangesHandsMovesToItsNewAuthoritysFacility() {
        var a = gate(10, 64, 10, UK, "");                 // France is the authority (it stands in France)
        assign(a);
        var before = data.territory().facilities().facilityOf(a.id()).orElseThrow();
        assertEquals(FR, before.country());
        // run by the United Kingdom on French soil (juxtaposed control): a different authority, so a different facility
        data.territory().equipment().update(a.withSetting(new GateSetting(Direction.DEPARTURE, UK, UK, LaneMode.ALL)));
        assertEquals(FacilityAssigner.Outcome.CREATED, assign(data.territory().equipment().get(a.id()).orElseThrow()));
        var after = data.territory().facilities().facilityOf(a.id()).orElseThrow();
        assertEquals(UK, after.country());
        assertNotEquals(before.id(), after.id());
        assertTrue(data.territory().facilities().get(before.id()).isEmpty(), "the empty automatic facility is gone");
    }

    @Test
    void twoFacilitiesInReachAreNeverGuessed() {
        var a = gate(10, 64, 10, UK, ""); var b = gate(50, 64, 10, UK, ""); var middle = gate(30, 64, 10, UK, "");
        assign(a); assign(b);                              // 40 apart: two facilities
        assertEquals(FacilityAssigner.Outcome.AMBIGUOUS, assign(middle));
        assertTrue(data.territory().facilities().membershipOf(middle.id()).isEmpty());
    }

    @Test
    void aCopyHasItsOwnIdentityAndSoItsOwnNumber() {
        var original = gate(10, 64, 10, UK, "");
        assign(original);
        // what a paste does: the same remembered identity at another position gets a fresh one from the registry
        var copy = data.territory().equipment().register(original.id(), BuiltinEquipmentTypes.GATE, OW, 12, 64, 10, UUID::randomUUID)
                .withSetting(original.setting());
        data.territory().equipment().update(copy);
        assertNotEquals(original.id(), copy.id());
        assign(copy);
        var m1 = data.territory().facilities().membershipOf(original.id()).orElseThrow();
        var m2 = data.territory().facilities().membershipOf(copy.id()).orElseThrow();
        assertEquals(m1.facility(), m2.facility());
        assertEquals(1, m1.number());
        assertEquals(2, m2.number(), "no number is ever shared");
    }

    @Test
    void forgettingAGateRemovesItFromItsFacility() {
        var a = gate(10, 64, 10, UK, "");
        assign(a);
        EquipmentSync.forget(data, a.id());
        assertTrue(data.territory().facilities().all().isEmpty());
    }
}
