package io.github.alexpitcher.borderlink.data;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The presets that ship in the jar are ordinary datapack files; they must parse cleanly and obey the default-policy rule. */
class BundledPresetsTest {

    private static final Path DIR = Path.of("src/main/resources/data/borderlink/borderlink/presets");

    private static PresetJson.Parsed parseAll() throws IOException {
        Map<String, JsonElement> files = new LinkedHashMap<>();
        try (Stream<Path> s = Files.list(DIR)) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                String name = p.getFileName().toString().replace(".json", "");
                files.put("borderlink:" + name, JsonParser.parseString(Files.readString(p)));
            }
        }
        return PresetJson.parse(files, "datapack");
    }

    @Test
    void allBundledPresetsParseWithNoErrorsOrWarnings() throws IOException {
        var parsed = parseAll();
        assertEquals(List.of(), parsed.errors());
        assertEquals(List.of(), parsed.warnings());
        assertEquals(List.of("borderlink:austria", "borderlink:belgium", "borderlink:france", "borderlink:germany", "borderlink:ireland", "borderlink:luxembourg", "borderlink:russia", "borderlink:soviet_union", "borderlink:united_kingdom"),
                parsed.presets().stream().map(CountryPreset::id).toList());
    }

    @Test
    void presetsUseTheIssuesLanguageOrderAndPassportControlAsTheDefaultPolicy() throws IOException {
        var byId = new LinkedHashMap<String, CountryPreset>();
        parseAll().presets().forEach(p -> byId.put(p.id(), p));
        assertEquals(List.of("fr", "en"), byId.get("borderlink:france").country().languages(), "France: FR/EN");
        assertEquals(List.of("de", "en"), byId.get("borderlink:germany").country().languages(), "Germany: DE/EN");
        assertEquals(List.of("en"), byId.get("borderlink:united_kingdom").country().languages(), "UK: English only");
        assertEquals(List.of("ru", "en"), byId.get("borderlink:russia").country().languages(), "Russia: RU/EN");
        assertEquals("SUN", byId.get("borderlink:soviet_union").country().code(), "USSR is its own historical jurisdiction, not Russia renamed");
        for (CountryPreset p : byId.values()) {
            EntryPolicy e = p.country().entry();
            assertEquals(EntryPolicy.Mode.OPEN, e.mode(), p.id() + ": Passport Control = a valid passport only, no ETA/visa by default");
            assertTrue(e.allowOwnNationals());
            assertEquals(0, e.minValidityDays());
            assertTrue(p.country().selfServiceIssuance(), p.id() + ": ordinary issuance needs no staff");
        }
    }

    @Test
    void thereIsNoEuCountryPresetBecauseTheEuIsAGroupNotACountry() throws IOException {
        assertTrue(parseAll().presets().stream().noneMatch(p -> p.id().toLowerCase().contains("eu")
                || p.country().displayName().toLowerCase().contains("european union")));
    }
}
