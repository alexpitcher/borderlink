package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.Rejection;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class DraftMapTest {

    private static final String OW = "minecraft:overworld";
    private static final Predicate<String> EXISTS = id -> id.equals("a") || id.equals("b");

    private static Region r(String id, String country, Rect rect) { return new Region(id, country, OW, rect); }

    private static DraftMap draft(Region... regions) { return new DraftMap(7, List.of(regions)); }

    @Test
    void startsCleanAndCancelRestoresTheOriginal() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        assertFalse(d.dirty());
        assertTrue(d.reshape("r1", new Rect(0, 0, 20, 20)));
        assertTrue(d.add("b", OW, new Rect(100, 100, 120, 120)).isPresent());
        assertTrue(d.remove("r1"));
        assertEquals(2, d.pendingCount(), "the reshape is superseded by the removal: one removal + one addition");
        d.discard();
        assertFalse(d.dirty());
        assertEquals(new Rect(0, 0, 9, 9), d.item("r1").orElseThrow().rect());
        assertEquals(1, d.items().size());
    }

    @Test
    void validationIsTheServersOwn() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        assertEquals(Rejection.BAD_SIZE, d.check(null, "b", OW, new Rect(50, 50, 50, 50)).orElseThrow().rejection());
        assertEquals(Rejection.BAD_SIZE, d.check(null, "b", OW, new Rect(0, 0, TerritoryRegistry.MAX_SPAN + 5, 10)).orElseThrow().rejection());
        assertEquals(Rejection.OUT_OF_WORLD, d.check(null, "b", OW, new Rect(Rect.WORLD_LIMIT - 1, 0, Rect.WORLD_LIMIT + 5, 5)).orElseThrow().rejection());
        assertEquals(Rejection.OVERLAPS_OTHER_COUNTRY, d.check(null, "b", OW, new Rect(5, 5, 20, 20)).orElseThrow().rejection());
        assertTrue(d.check(null, "a", OW, new Rect(5, 5, 20, 20)).isEmpty(), "a country may overlap itself");
        assertTrue(d.check(null, "b", "minecraft:the_nether", new Rect(5, 5, 20, 20)).isEmpty(), "other dimension");
        assertTrue(d.check(null, "b", OW, new Rect(10, 0, 20, 9)).isEmpty(), "touching is not overlapping");
    }

    @Test
    void invalidChangesAreRefusedAndLeaveTheDraftAlone() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(20, 0, 29, 9)));
        assertFalse(d.reshape("r1", new Rect(0, 0, 25, 9)));
        assertTrue(d.add("a", OW, new Rect(25, 0, 40, 9)).isEmpty());
        assertFalse(d.dirty());
        assertFalse(d.reshape("missing", new Rect(0, 0, 5, 5)));
    }

    @Test
    void planOrdersRemovalsThenMovesThenAdds() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.remove("r2");
        d.reshape("r1", new Rect(0, 0, 49, 9));
        String t = d.add("b", OW, new Rect(60, 0, 80, 9)).orElseThrow();
        var plan = d.plan(EXISTS);
        assertTrue(plan.ok());
        assertEquals(List.of(new Edit.Remove("r2"), new Edit.Reshape("r1", new Rect(0, 0, 49, 9)), new Edit.Add("b", OW, new Rect(60, 0, 80, 9))), plan.edits());
        assertNotNull(t);
    }

    @Test
    void planRetriesAMoveBlockedOnlyByAnotherPendingMove() {
        // r1 (a) wants r2's (b) old place and r2 wants to go elsewhere: fine as a final state, wrong in file order.
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(20, 0, 29, 9)));
        assertTrue(d.reshape("r2", new Rect(40, 0, 49, 9)));
        assertTrue(d.reshape("r1", new Rect(20, 0, 29, 9)));
        var plan = d.plan(EXISTS);
        assertTrue(plan.ok(), String.valueOf(plan.problem()));
        // The plan must really be acceptable to the server's registry.
        TerritoryRegistry server = new TerritoryRegistry(7, 1, List.of(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(20, 0, 29, 9))));
        for (Edit e : plan.edits()) assertTrue(server.applyBatch(List.of(e), server.revision(), EXISTS).ok(), "step " + e);
    }

    @Test
    void planReportsAGenuineConflictInsteadOfSendingIt() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        assertTrue(d.add("b", OW, new Rect(20, 0, 29, 9)).isPresent());
        var plan = new DraftMap(7, List.of()).plan(EXISTS);
        assertEquals(Rejection.EMPTY_BATCH, plan.problem().rejection());
        assertTrue(d.plan(id -> id.equals("a")).problem() != null, "unknown country must be caught before sending");
        assertEquals(Rejection.UNKNOWN_COUNTRY, d.plan(id -> id.equals("a")).problem().rejection());
    }

    @Test
    void movingBackToTheOriginalIsNotAChange() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.reshape("r1", new Rect(5, 5, 14, 14));
        d.reshape("r1", new Rect(0, 0, 9, 9));
        assertFalse(d.dirty());
    }

    @Test
    void anUnsavedRegionCanBeEditedAndRemovedWithoutTheServerEverHearingOfIt() {
        DraftMap d = draft();
        String t = d.add("a", OW, new Rect(0, 0, 9, 9)).orElseThrow();
        assertTrue(d.reshape(t, new Rect(0, 0, 19, 19)));
        assertEquals(new Edit.Add("a", OW, new Rect(0, 0, 19, 19)), d.plan(EXISTS).edits().get(0));
        assertTrue(d.remove(t));
        assertFalse(d.dirty());
    }

    // ------------------------------------------------------------------ somebody else saved first

    @Test
    void rebaseKeepsMyChangesWhenTheyStillMakeSense() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.add("b", OW, new Rect(200, 0, 210, 9));
        // meanwhile another admin added a far-away region
        int dropped = d.rebase(8, List.of(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)), r("r3", "a", new Rect(500, 0, 520, 9))));
        assertEquals(0, dropped);
        assertEquals(8, d.baseRevision());
        assertEquals(new Rect(0, 0, 19, 9), d.item("r1").orElseThrow().rect());
        assertEquals(2, d.pendingCount());
        assertEquals(4, d.items().size());
    }

    @Test
    void rebaseDropsChangesThatLostToSomeoneElse() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));            // I grew r1
        d.add("b", OW, new Rect(30, 0, 40, 9));            // and added a b region east of it
        // the other admin moved r1 and claimed land my new region wanted
        int dropped = d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30)), r("r2", "b", new Rect(100, 0, 109, 9)), r("r3", "a", new Rect(35, 0, 45, 9))));
        assertEquals(2, dropped, "my r1 change (they changed it) and my overlapping add");
        assertEquals(new Rect(0, 0, 9, 30), d.item("r1").orElseThrow().rect());
        assertFalse(d.dirty());
    }

    @Test
    void rebaseKeepsMyRemovalButNotOverSomeoneElsesEdit() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.remove("r1");
        d.remove("r2");
        int dropped = d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 119, 9))));
        assertEquals(1, dropped, "r2 was changed by someone else, so my removal of it is not applied blindly");
        assertTrue(d.item("r1").isEmpty());
        assertTrue(d.item("r2").isPresent());
    }

    // ------------------------------------------------------------------ resolving conflicts

    @Test
    void aClashingRebaseListsEachLostChangeAsAConflict() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.add("b", OW, new Rect(30, 0, 40, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30)), r("r2", "b", new Rect(100, 0, 109, 9)), r("r3", "a", new Rect(35, 0, 45, 9))));
        var cs = d.conflicts();
        assertEquals(2, cs.size());
        var both = cs.stream().filter(c -> c.kind() == DraftMap.ConflictKind.BOTH_CHANGED).findFirst().orElseThrow();
        assertEquals(new Rect(0, 0, 19, 9), both.mine());
        assertEquals(new Rect(0, 0, 9, 30), both.theirs());
        var blocked = cs.stream().filter(c -> c.kind() == DraftMap.ConflictKind.BLOCKED).findFirst().orElseThrow();
        assertTrue(blocked.isNew());
    }

    @Test
    void takingTheirsClosesTheConflictAndKeepsTheServersMap() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30))));
        d.useTheirs(d.conflicts().get(0).id());
        assertTrue(d.conflicts().isEmpty());
        assertEquals(new Rect(0, 0, 9, 30), d.item("r1").orElseThrow().rect());
        assertFalse(d.dirty());
    }

    @Test
    void keepingMineAppliesMyShapeOverTheirsWhenItIsLegal() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30))));
        assertTrue(d.keepMine(d.conflicts().get(0).id()).isEmpty());
        assertTrue(d.conflicts().isEmpty());
        assertEquals(new Rect(0, 0, 19, 9), d.item("r1").orElseThrow().rect());
        assertEquals(1, d.pendingCount());
    }

    @Test
    void keepingMineIsRefusedWhileItStillOverlapsAnotherCountry() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.add("a", OW, new Rect(30, 0, 40, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 9)), r("r3", "b", new Rect(35, 0, 45, 9))));
        var c = d.conflicts().get(0);
        var bad = d.keepMine(c.id());
        assertTrue(bad.isPresent());
        assertEquals(1, d.conflicts().size(), "still unresolved");
    }

    @Test
    void aRegionSomeoneRemovedCanBeRestoredAsMine() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)), r("r2", "b", new Rect(100, 0, 109, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.rebase(9, List.of(r("r2", "b", new Rect(100, 0, 109, 9))));
        var c = d.conflicts().get(0);
        assertEquals(DraftMap.ConflictKind.THEY_REMOVED, c.kind());
        assertTrue(d.keepMine(c.id()).isEmpty());
        assertEquals(1, d.items().stream().filter(DraftMap.Item::isNew).count());
        assertEquals(new Rect(0, 0, 19, 9), d.items().stream().filter(DraftMap.Item::isNew).findFirst().orElseThrow().rect());
    }

    @Test
    void myRemovalOfARegionTheyChangedIsAConflictAndCanBeKept() {
        DraftMap d = draft(r("r2", "b", new Rect(100, 0, 109, 9)));
        d.remove("r2");
        d.rebase(9, List.of(r("r2", "b", new Rect(100, 0, 119, 9))));
        var c = d.conflicts().get(0);
        assertEquals(DraftMap.ConflictKind.I_REMOVED, c.kind());
        assertTrue(d.item("r2").isPresent());
        assertTrue(d.keepMine(c.id()).isEmpty());
        assertTrue(d.item("r2").isEmpty());
    }

    @Test
    void unresolvedConflictsSurviveAnotherRebase() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30))));
        d.rebase(10, List.of(r("r1", "a", new Rect(0, 0, 9, 30))));
        assertEquals(1, d.conflicts().size());
    }

    @Test
    void aConflictClearsItselfWhenTheyEndUpWhereIWanted() {
        DraftMap d = draft(r("r1", "a", new Rect(0, 0, 9, 9)));
        d.reshape("r1", new Rect(0, 0, 19, 9));
        d.rebase(9, List.of(r("r1", "a", new Rect(0, 0, 9, 30))));
        d.rebase(10, List.of(r("r1", "a", new Rect(0, 0, 19, 9))));
        assertTrue(d.conflicts().isEmpty());
    }
}
