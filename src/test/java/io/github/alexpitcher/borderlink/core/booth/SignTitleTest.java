package io.github.alexpitcher.borderlink.core.booth;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A booth sign title may carry several wordings separated by a bar; they are trimmed, and the limits hold per wording. */
class SignTitleTest {

    @Test
    void wordingsAreSplitOnTheBarAndTrimmed() {
        assertEquals(List.of(), SignTitle.wordings(""));
        assertEquals(List.of(), SignTitle.wordings("  | "));
        assertEquals(List.of("Arrivals"), SignTitle.wordings("Arrivals"));
        assertEquals(List.of("Border Control", "Contrôle aux frontières"), SignTitle.wordings(" Border Control | Contrôle aux frontières "));
        assertEquals(List.of("A", "B"), SignTitle.wordings("A||B"), "empty wordings are dropped");
    }

    @Test
    void limitsApplyPerWordingAndToTheWholeTitle() {
        assertTrue(SignTitle.acceptable(""));
        assertTrue(SignTitle.acceptable("x".repeat(SignTitle.MAX_WORDING)));
        assertFalse(SignTitle.acceptable("x".repeat(SignTitle.MAX_WORDING + 1)));
        assertTrue(SignTitle.acceptable("a|b|c"));
        assertFalse(SignTitle.acceptable("a|b|c|d"), "at most " + SignTitle.MAX_WORDINGS + " wordings");
        assertFalse(SignTitle.acceptable("a\nb"));
        assertTrue(SignTitle.acceptable("x".repeat(SignTitle.MAX_WORDING) + " | " + "y".repeat(SignTitle.MAX_WORDING) + " | " + "z".repeat(SignTitle.MAX_WORDING)),
                "three full wordings with spaced separators fit the stored length");
    }

    @Test
    void theSettingsAcceptAndRejectTheSameTitles() {
        assertEquals(null, new BoothSettings("", "Border Control | Contrôle", true, 0, 0).problem());
        assertEquals("borderlink.dash.err.booth_title", new BoothSettings("", "a|b|c|d", true, 0, 0).problem());
    }
}
