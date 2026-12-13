package io.github.alexpitcher.borderlink.core.immigration;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PolicySummaryTest {
    static String name(String id) { return id.substring(2).toUpperCase(); }

    @Test void everyPresetReadsAsPlainLinesWithoutRawIds() {
        for (Preset p : Preset.values()) {
            var lines = PolicySummary.of(ImmigrationPolicy.preset(p, "t:fr"), PolicySummaryTest::name);
            assertFalse(lines.isEmpty());
            for (var l : lines) {
                assertTrue(l.key().startsWith("borderlink.imm.sum."));
                for (String a : l.args()) assertFalse(a.contains("t:"), "no raw ids in " + l);
            }
        }
    }

    @Test void theSummaryStatesRulesGroupsFallbackAndOffers() {
        var p = ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, "t:fr")
                .withGroups(List.of(new Group("g", "Friends", Set.of("t:de", "t:es"))))
                .withRows(List.of(new Row(Subject.group("g"), Rule.of(Access.VISA_FREE, 30)), new Row(Subject.country("t:us"), Rule.of(Access.PROHIBITED))));
        var keys = PolicySummary.of(p, PolicySummaryTest::name).stream().map(PolicySummary.Line::key).toList();
        assertTrue(keys.contains("borderlink.imm.sum.group"));
        assertTrue(keys.contains("borderlink.imm.sum.row_group"));
        assertTrue(keys.contains("borderlink.imm.sum.row_country"));
        assertTrue(keys.contains("borderlink.imm.sum.fallback"));
        assertTrue(keys.contains("borderlink.imm.sum.offer"));
        var group = PolicySummary.of(p, PolicySummaryTest::name).stream().filter(l -> l.key().endsWith(".group")).findFirst().orElseThrow();
        assertEquals("DE, ES", group.args().get(1), "members are named, sorted");
    }

    @Test void theSameSummaryForTheSamePolicy() {
        var p = ImmigrationPolicy.preset(Preset.REGIONAL_UNION, "t:fr");
        assertEquals(PolicySummary.of(p, PolicySummaryTest::name), PolicySummary.of(p, PolicySummaryTest::name));
    }

    @Test void editingBackToAPresetsRulesShowsItsNameAgain() {
        var base = ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, "t:fr");
        var edited = base.withFallback(Rule.of(Access.PROHIBITED)).customised();
        assertEquals(Preset.CUSTOM, edited.relabelled("t:fr").preset());
        assertEquals(Preset.PASSPORT_CONTROL, edited.withFallback(Rule.of(Access.VISA_FREE)).relabelled("t:fr").preset());
        assertEquals(Preset.CUSTOM, ImmigrationPolicy.preset(Preset.REGIONAL_UNION, "t:fr").withRows(List.of()).relabelled("t:fr").preset());
    }
}
