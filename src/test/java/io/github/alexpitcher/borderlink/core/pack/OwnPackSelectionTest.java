package io.github.alexpitcher.borderlink.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OwnPackSelectionTest {
    private static final List<String> ALL = OwnPackSelection.STEMS.stream().map(s -> s + "-0.1.0.zip").toList();

    @Test
    void upgradeAddsMissingPacksOnceAndKeepsOtherEntries() {
        List<String> before = List.of("vanilla", "mod_resources", "file/user-pack.zip", "file/borderlink-menu-0.1.0.zip", "file/borderlink-bta-fixes-0.1.0.zip");
        var r = OwnPackSelection.apply(before, ALL, Set.of());
        assertTrue(r.changed());
        assertEquals(before, r.selected().subList(0, 5));
        assertEquals(3 + ALL.size(), r.selected().size());
        assertTrue(r.selected().contains("file/borderlink-pids-0.1.0.zip"));
        assertTrue(r.selected().contains("file/borderlink-gbr-0.1.0.zip"));
        assertEquals(ALL.size(), r.offered().size());
    }

    @Test
    void packTurnedOffStaysOff() {
        var r = OwnPackSelection.apply(List.of("vanilla"), ALL, Set.copyOf(OwnPackSelection.STEMS));
        assertFalse(r.changed());
        assertEquals(List.of("vanilla"), r.selected());
    }

    @Test
    void newerVersionReplacesOlderInPlaceEvenIfOffered() {
        var r = OwnPackSelection.apply(List.of("vanilla", "file/borderlink-pids-0.1.0.zip", "file/x.zip"),
                List.of("borderlink-pids-0.2.0.zip"), Set.copyOf(OwnPackSelection.STEMS));
        assertEquals(List.of("vanilla", "file/borderlink-pids-0.2.0.zip", "file/x.zip"), r.selected());
        assertTrue(r.changed());
    }

    @Test
    void similarNamesAreIgnored() {
        assertNull(OwnPackSelection.stemOf("borderlink-pids-extra.zip"));
        assertNull(OwnPackSelection.stemOf("borderlink-pids-0.1.0.zip.bak"));
        assertNull(OwnPackSelection.stemOf("my-borderlink-pids-0.1.0.zip"));
        assertEquals("borderlink-pids", OwnPackSelection.stemOf("borderlink-pids-0.1.0.zip"));
    }

    @Test
    void secondRunIsANoOp() {
        var first = OwnPackSelection.apply(List.of("vanilla"), ALL, Set.of());
        var second = OwnPackSelection.apply(first.selected(), ALL, first.offered());
        assertFalse(second.changed());
        assertEquals(first.selected(), second.selected());
    }

    @Test
    void absentPacksAreNotOffered() {
        var r = OwnPackSelection.apply(List.of("vanilla"), List.of("borderlink-menu-0.1.0.zip"), Set.of());
        assertEquals(List.of("vanilla", "file/borderlink-menu-0.1.0.zip"), r.selected());
        assertEquals(Set.of("borderlink-menu"), r.offered());
    }
}
