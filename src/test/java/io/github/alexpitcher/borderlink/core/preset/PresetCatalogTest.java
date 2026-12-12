package io.github.alexpitcher.borderlink.core.preset;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.data.PresetJson;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PresetCatalogTest {

    private static Country c(String id, String name, String code) {
        return new Country(id, name, name + "n", code, 30, true, EntryPolicy.open());
    }

    private static CountryPreset p(String id, String name, String code, String source) {
        return new CountryPreset(c(id, name, code), source);
    }

    @Test
    void presetsAreListedByDisplayName() {
        var cat = PresetCatalog.builder().datapack(p("a:zed", "Zedland", "ZED", "dp")).datapack(p("a:alp", "Alpia", "ALP", "dp")).build();
        assertEquals(List.of("a:alp", "a:zed"), cat.all().stream().map(CountryPreset::id).toList());
    }

    @Test
    void aDatapackOverridesAnAddonPresetWithTheSameId() {
        var cat = PresetCatalog.builder()
                .addon(p("a:fr", "France (addon)", "FRA", "My Mod"))
                .datapack(p("a:fr", "France (server)", "FRA", "dp")).build();
        assertEquals("France (server)", cat.get("a:fr").orElseThrow().country().displayName());
    }

    @Test
    void aDatapackCanHideAnyPreset() {
        var cat = PresetCatalog.builder().addon(p("a:x", "X", "XXX", "My Mod")).datapack(p("a:y", "Y", "YYY", "dp"))
                .disable("a:x").disable("a:y").build();
        assertTrue(cat.all().isEmpty());
    }

    @Test
    void twoAddonsWithTheSameIdFirstWinsAndTheClashIsReported() {
        var cat = PresetCatalog.builder().addon(p("a:x", "First", "XXX", "Mod A")).addon(p("a:x", "Second", "XXX", "Mod B")).build();
        assertEquals("First", cat.get("a:x").orElseThrow().country().displayName());
        assertEquals(1, cat.problems().size());
        assertTrue(cat.problems().get(0).contains("Mod B") && cat.problems().get(0).contains("Mod A"));
    }

    // ---- datapack JSON layer

    private static Map<String, JsonElement> files(String... idAndJson) {
        Map<String, JsonElement> m = new LinkedHashMap<>();
        for (int i = 0; i < idAndJson.length; i += 2) m.put(idAndJson[i], JsonParser.parseString(idAndJson[i + 1]));
        return m;
    }

    @Test
    void jsonLayerParsesPresetsDisableMarkersAndReportsBadFilesWithoutBlockingTheOthers() {
        var parsed = PresetJson.parse(files(
                "ns:good", "{\"display_name\":\"Good\",\"code\":\"GOD\",\"languages\":[\"de\",\"en\"],\"colour\":\"#112233\"}",
                "ns:bad_code", "{\"display_name\":\"Bad\",\"code\":\"x\"}",
                "ns:bad_colour", "{\"display_name\":\"Bad\",\"code\":\"BAD\",\"colour\":\"red\"}",
                "ns:gone", "{\"schema\":1,\"disabled\":true}",
                "ns:not_a_marker", "{\"disabled\":true,\"display_name\":\"Hmm\",\"code\":\"HMM\"}",
                "ns:typo", "{\"display_name\":\"Typo\",\"code\":\"TYP\",\"colur\":\"#000000\"}"), "datapack");
        assertEquals(List.of("ns:good", "ns:not_a_marker", "ns:typo"), parsed.presets().stream().map(CountryPreset::id).toList());
        assertEquals(java.util.Set.of("ns:gone"), parsed.disabled());
        assertEquals(2, parsed.errors().size());
        assertTrue(parsed.errors().stream().anyMatch(e -> e.startsWith("presets/ns:bad_code")));
        assertTrue(parsed.errors().stream().anyMatch(e -> e.startsWith("presets/ns:bad_colour") && e.contains("#")));
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("colur")), "a typo'd field is flagged, not silently ignored");
        var good = parsed.presets().get(0).country();
        assertEquals(List.of("de", "en"), good.languages());
        assertEquals(0x112233, good.colour());
    }

    @Test
    void foldingAJsonLayerIntoACatalogAppliesDisablesAndKeepsProblemsVisible() {
        var b = PresetCatalog.builder().addon(p("ns:gone", "Gone", "GON", "My Mod"));
        PresetJson.into(b, PresetJson.parse(files("ns:gone", "{\"disabled\":true}", "ns:bad", "{}"), "datapack"));
        var cat = b.build();
        assertTrue(cat.all().isEmpty());
        assertEquals(1, cat.problems().size());
        assertTrue(cat.problems().get(0).startsWith("error: presets/ns:bad"));
    }
}
