package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Look;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OverheadInfoTest {

    private static final Look UK = new Look("United Kingdom", "GBR", 0x123456, List.of("en"), null);

    @Test
    void categoryComesOnlyFromTheConfiguredEligibility() {
        assertEquals(OverheadInfo.Category.ALL, OverheadInfo.of(new Checkpoint("c", "C", "a", "b"), id -> UK, "").category());
        var one = OverheadInfo.of(new Checkpoint("c", "C", "a", "b", Set.of("gb"), false), id -> id.equals("gb") ? UK : null, "");
        assertEquals(OverheadInfo.Category.COUNTRY, one.category());
        assertEquals(UK, one.eligible());
        assertEquals(OverheadInfo.Category.GROUP, OverheadInfo.of(new Checkpoint("c", "C", "a", "b", Set.of("gb", "fr"), false), id -> UK, "").category());
        // a configured country that cannot be resolved is never shown as someone else's flag
        var gone = OverheadInfo.of(new Checkpoint("c", "C", "a", "b", Set.of("zz"), false), id -> null, "");
        assertEquals(OverheadInfo.Category.GROUP, gone.category());
        assertNull(gone.eligible());
        assertEquals(OverheadInfo.Category.NONE, OverheadInfo.of(null, id -> UK, "").category());
    }

    @Test
    void optionalDocumentsDoNotAdvertiseRestrictivePassportCategories() {
        var cp = new Checkpoint("c", "C", "a", "b", Set.of("gb"), false);
        var info = OverheadInfo.of(cp, id -> UK, "B2", false);
        assertEquals(OverheadInfo.Category.NONE, info.category());
        assertNull(info.eligible());
        assertEquals("B2", info.lane());
        assertEquals(OverheadInfo.Category.COUNTRY, OverheadInfo.of(cp, id -> UK, "B2", true).category());
    }

    @Test
    void laneLabelsAreShortAndPlain() {
        assertEquals("01", OverheadInfo.cleanLabel(" 01 "));
        assertEquals("B2", OverheadInfo.cleanLabel("b2"));
        assertNull(OverheadInfo.cleanLabel("1234"));
        assertNull(OverheadInfo.cleanLabel(""));
        assertNull(OverheadInfo.cleanLabel("a b"));
        assertNull(OverheadInfo.cleanLabel("§1"));
        assertNull(OverheadInfo.cleanLabel(null));
    }
}
