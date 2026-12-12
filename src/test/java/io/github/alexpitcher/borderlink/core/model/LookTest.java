package io.github.alexpitcher.borderlink.core.model;

import static io.github.alexpitcher.borderlink.core.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class LookTest {
    @Test
    void copiesTheCountrysPresentation() {
        Look l = Look.of(BOREALIS);
        assertEquals(BOREALIS.displayName(), l.name());
        assertEquals(BOREALIS.code(), l.code());
        assertEquals(BOREALIS.colour(), l.colour());
        assertEquals(BOREALIS.languages(), l.languages());
        assertEquals(BOREALIS.flag(), l.flag());
    }

    @Test
    void bundledLanguagesMapToTheirTerminalFiles() {
        assertEquals(List.of("fr_fr", "en_us"), new Look("x", "XX", 0, List.of("fr", "en"), BOREALIS.flag()).terminalLanguages());
        assertEquals(List.of("de_de", "en_us"), new Look("x", "XX", 0, List.of("DE", "en"), BOREALIS.flag()).terminalLanguages());
    }

    @Test
    void unknownLanguagesAndDuplicatesAreHandled() {
        Look l = new Look("x", "XX", 0, List.of("it", "en", "en"), BOREALIS.flag());
        assertEquals(List.of("it_it", "en_us"), l.terminalLanguages());
    }

    @Test
    void noLanguagesFallsBackToEnglish() {
        assertEquals(List.of("en"), new Look("x", "XX", 0, List.of(), BOREALIS.flag()).languages());
    }
}
