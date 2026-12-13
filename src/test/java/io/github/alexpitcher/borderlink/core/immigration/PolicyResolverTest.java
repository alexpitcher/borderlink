package io.github.alexpitcher.borderlink.core.immigration;

import static io.github.alexpitcher.borderlink.core.immigration.ImmFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PolicyResolverTest {

    private static ImmigrationPolicy base() { return ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR); }

    @Test void anExplicitCountryRuleBeatsAGroupRule() {
        ImmigrationPolicy p = base().withGroups(List.of(new Group("union", "Union", Set.of(DE, ES))))
                .withRows(List.of(new Row(Subject.group("union"), Rule.of(Access.FREE_MOVEMENT)), new Row(Subject.country(DE), Rule.of(Access.PROHIBITED))));
        var m = PolicyResolver.match(p, DE);
        assertEquals(PolicyResolver.Source.COUNTRY_RULE, m.source());
        assertEquals(Access.PROHIBITED, m.rule().access());
        assertEquals(Access.FREE_MOVEMENT, PolicyResolver.match(p, ES).rule().access(), "a member without its own row still gets the group's");
    }

    @Test void theFirstListedGroupWinsAndTheOtherIsReportedAsOverridden() {
        ImmigrationPolicy p = base().withGroups(List.of(new Group("union", "Union", Set.of(DE, ES)), new Group("watch", "Watchlist", Set.of(DE))))
                .withRows(List.of(new Row(Subject.group("union"), Rule.of(Access.FREE_MOVEMENT)), new Row(Subject.group("watch"), Rule.of(Access.VISA_REQUIRED))));
        var m = PolicyResolver.match(p, DE);
        assertEquals("union", m.key());
        assertEquals(List.of("watch"), m.overriddenGroups());
        assertEquals(List.of(new PolicyResolver.Conflict(DE, List.of("union", "watch"))), PolicyResolver.conflicts(p, List.of(DE, ES, US, UK)));
        // reordering the groups changes the winner, and nothing else does
        ImmigrationPolicy swapped = p.withGroups(List.of(p.groups().get(1), p.groups().get(0)));
        assertEquals("watch", PolicyResolver.match(swapped, DE).key());
        assertEquals(Access.VISA_REQUIRED, PolicyResolver.match(swapped, DE).rule().access());
    }

    @Test void groupsWithTheSameRuleAreNotAConflict() {
        ImmigrationPolicy p = base().withGroups(List.of(new Group("a", "A", Set.of(DE)), new Group("b", "B", Set.of(DE))))
                .withRows(List.of(new Row(Subject.group("a"), Rule.of(Access.VISA_FREE, 30)), new Row(Subject.group("b"), Rule.of(Access.VISA_FREE, 30))));
        assertTrue(PolicyResolver.conflicts(p, List.of(DE)).isEmpty());
        assertTrue(PolicyResolver.match(p, DE).overriddenGroups().isEmpty());
    }

    @Test void aCountryRowRemovesTheConflictBecauseItAlreadyDecides() {
        ImmigrationPolicy p = base().withGroups(List.of(new Group("a", "A", Set.of(DE)), new Group("b", "B", Set.of(DE))))
                .withRows(List.of(new Row(Subject.group("a"), Rule.of(Access.FREE_MOVEMENT)), new Row(Subject.group("b"), Rule.of(Access.VISA_REQUIRED)), new Row(Subject.country(DE), Rule.of(Access.ETA_REQUIRED))));
        assertTrue(PolicyResolver.conflicts(p, List.of(DE)).isEmpty());
        assertEquals(PolicyResolver.Source.COUNTRY_RULE, PolicyResolver.match(p, DE).source());
    }

    @Test void theFallbackCoversEveryoneElse() {
        var m = PolicyResolver.match(base(), US);
        assertEquals(PolicyResolver.Source.FALLBACK, m.source());
        assertEquals(Access.VISA_FREE, m.rule().access());
    }

    @Test void memberInsertionOrderNeverChangesAnAnswer() {
        Group g1 = new Group("g", "G", new java.util.LinkedHashSet<>(List.of(US, DE, ES)));
        Group g2 = new Group("g", "G", new java.util.LinkedHashSet<>(List.of(ES, US, DE)));
        assertEquals(g1, g2);
        assertEquals(List.of(DE, ES, US), List.copyOf(g1.members()));
    }

    @Test void aRowForAnUnknownGroupOrTwoRowsForOneSubjectAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> base().withRows(List.of(new Row(Subject.group("nope"), Rule.of(Access.VISA_FREE)))));
        assertThrows(IllegalArgumentException.class, () -> base().withRows(List.of(new Row(Subject.country(DE), Rule.of(Access.VISA_FREE)), new Row(Subject.country(DE), Rule.of(Access.PROHIBITED)))));
    }
}
