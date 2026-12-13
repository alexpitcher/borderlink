package io.github.alexpitcher.borderlink.core.territory;

import io.github.alexpitcher.borderlink.core.territory.FacilityPlanner.Member;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class FacilityTest {

    private static final String FR = "fr", UK = "uk", OW = "minecraft:overworld";

    private static Supplier<UUID> ids() {
        AtomicInteger n = new AtomicInteger();
        return () -> new UUID(0, n.incrementAndGet());
    }

    private static UUID gate(int n) { return new UUID(1, n); }

    @Test
    void lanesGetTheLowestFreeNumberAndKeepItUniqueInTheirFacility() {
        var r = new FacilityRegistry();
        var f = r.create(FR, OW, r.nextAutoName(FR), true, ids());
        assertEquals(1, r.join(gate(1), f.id()).orElseThrow().number());
        assertEquals(2, r.join(gate(2), f.id()).orElseThrow().number());
        assertEquals(3, r.join(gate(3), f.id()).orElseThrow().number());
        r.leave(gate(2));
        assertEquals(2, r.join(gate(4), f.id()).orElseThrow().number(), "a freed number is reused, never duplicated");
        assertEquals(List.of(gate(1), gate(4), gate(3)), r.membersOf(f.id()));
    }

    @Test
    void joiningAgainKeepsTheNumberAndOneLaneIsInOneFacility() {
        var r = new FacilityRegistry();
        var a = r.create(FR, OW, "A", false, ids());
        var b = r.create(FR, OW, "B", false, ids());
        var m = r.join(gate(1), a.id()).orElseThrow();
        assertEquals(m, r.join(gate(1), a.id()).orElseThrow());
        r.join(gate(1), b.id());
        assertEquals(b.id(), r.membershipOf(gate(1)).orElseThrow().facility());
        assertTrue(r.membersOf(a.id()).isEmpty());
    }

    @Test
    void anAutomaticFacilityDisappearsWithItsLastLaneButANamedOneStays() {
        var r = new FacilityRegistry();
        var auto = r.create(FR, OW, r.nextAutoName(FR), true, ids());
        r.join(gate(1), auto.id());
        r.leave(gate(1));
        assertTrue(r.get(auto.id()).isEmpty());

        var kept = r.create(FR, OW, r.nextAutoName(FR), true, ids());
        r.join(gate(2), kept.id());
        assertTrue(r.rename(kept.id(), "Gare du Nord arrivals"));
        r.leave(gate(2));
        assertTrue(r.get(kept.id()).isPresent(), "a renamed facility is an administrator's decision and stays");
        assertTrue(r.delete(kept.id()));
        assertTrue(r.get(kept.id()).isEmpty());
    }

    @Test
    void namesAreCleanAndUniquePerCountry() {
        var r = new FacilityRegistry();
        var a = r.create(FR, OW, "North", false, ids());
        var b = r.create(FR, OW, "South", false, ids());
        assertFalse(r.rename(b.id(), " north "), "same name in the same country (case-insensitive)");
        assertFalse(r.rename(b.id(), ""));
        assertFalse(r.rename(b.id(), "x".repeat(FacilityRegistry.MAX_NAME + 1)));
        assertFalse(r.rename(b.id(), "bad\u0007name"));
        assertTrue(r.rename(b.id(), "  East   hall "));
        assertEquals("East hall", r.get(b.id()).orElseThrow().name());
        var uk = r.create(UK, OW, "North", false, ids());
        assertNotNull(uk, "another country may use the same name");
        assertEquals("Checkpoint 1", r.nextAutoName(FR));
        r.create(FR, OW, "Checkpoint 1", true, ids());
        assertEquals("Checkpoint 2", r.nextAutoName(FR));
        assertTrue(r.rename(a.id(), "North"), "keeping its own name is fine");
    }

    @Test
    void renumberingRefusesATakenOrOutOfRangeNumber() {
        var r = new FacilityRegistry();
        var f = r.create(FR, OW, "A", false, ids());
        r.join(gate(1), f.id());
        r.join(gate(2), f.id());
        assertFalse(r.renumber(gate(2), 1));
        assertFalse(r.renumber(gate(2), 0));
        assertFalse(r.renumber(gate(2), FacilityRegistry.MAX_NUMBER + 1));
        assertTrue(r.renumber(gate(2), 7));
        assertEquals(7, r.membershipOf(gate(2)).orElseThrow().number());
        assertFalse(r.renumber(gate(9), 3), "not a member");
    }

    @Test
    void aFacilityWithLanesCannotBeDeleted() {
        var r = new FacilityRegistry();
        var f = r.create(FR, OW, "A", false, ids());
        r.join(gate(1), f.id());
        assertFalse(r.delete(f.id()));
    }

    @Test
    void theRegistryReportsChangesSoPersistenceCanFollow() {
        var r = new FacilityRegistry();
        int[] calls = {0};
        r.setChangeListener(() -> calls[0]++);
        var f = r.create(FR, OW, "A", false, ids());
        r.join(gate(1), f.id());
        r.join(gate(1), f.id());                    // no change
        r.renumber(gate(1), 1);                      // no change
        assertEquals(2, calls[0]);
        assertEquals(2, r.version());
    }

    // ------------------------------------------------------------------ planner

    @Test
    void aFirstLaneCreatesAFacilityAndANeighbourJoinsIt() {
        UUID f = new UUID(5, 5);
        List<Member> members = List.of(new Member(f, FR, OW, 100, 64, 100));
        assertEquals(new FacilityPlanner.Create(), FacilityPlanner.plan(FR, OW, 0, 64, 0, List.of()));
        assertEquals(new FacilityPlanner.Join(f), FacilityPlanner.plan(FR, OW, 100 + FacilityPlanner.REACH, 64, 100 - FacilityPlanner.REACH, members));
        assertEquals(new FacilityPlanner.Create(), FacilityPlanner.plan(FR, OW, 100 + FacilityPlanner.REACH + 1, 64, 100, members));
        assertEquals(new FacilityPlanner.Create(), FacilityPlanner.plan(FR, OW, 100, 64 + FacilityPlanner.VERTICAL + 1, 100, members), "another storey is another facility");
    }

    @Test
    void anotherCountryOrDimensionNeverCounts() {
        UUID f = new UUID(5, 5);
        List<Member> members = List.of(new Member(f, FR, OW, 0, 64, 0));
        assertEquals(new FacilityPlanner.Create(), FacilityPlanner.plan(UK, OW, 1, 64, 1, members), "a foreign-run checkpoint on shared soil is its own facility");
        assertEquals(new FacilityPlanner.Create(), FacilityPlanner.plan(FR, "minecraft:the_nether", 1, 64, 1, members));
    }

    @Test
    void twoFacilitiesInReachAreNeverGuessed() {
        UUID a = new UUID(5, 1), b = new UUID(5, 2);
        List<Member> members = List.of(new Member(a, FR, OW, 0, 64, 0), new Member(b, FR, OW, 20, 64, 0), new Member(b, FR, OW, 22, 64, 0));
        var plan = FacilityPlanner.plan(FR, OW, 10, 64, 0, members);
        assertEquals(new FacilityPlanner.Ambiguous(java.util.Set.of(a, b)), plan);
    }
}
