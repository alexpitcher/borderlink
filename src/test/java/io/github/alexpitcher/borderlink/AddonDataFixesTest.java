package io.github.alexpitcher.borderlink;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The built-in data pack that repairs third-party tags and loot tables (see AddonDataFixes). */
class AddonDataFixesTest {

    private static final Path ROOT = Path.of("src", "main", "resources", "addon_fixes");
    private static final Gson GSON = new Gson();

    private static JsonObject read(String rel) throws Exception {
        Path p = ROOT.resolve(rel);
        assertTrue(Files.isRegularFile(p), rel + " must exist");
        return GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), JsonObject.class);
    }

    @Test
    void packIsADataPackForMinecraft1_20_1() throws Exception {
        assertEquals(15, read("pack.mcmeta").getAsJsonObject("pack").get("pack_format").getAsInt());
    }

    @Test
    void brokenTagsAreReplacedAndOnlyOptionalEntriesRemain() throws Exception {
        JsonObject metroDeco = read("data/fabric/tags/blocks/needs_tool_level_1.json");
        assertTrue(metroDeco.get("replace").getAsBoolean());
        assertEquals(0, metroDeco.getAsJsonArray("values").size());

        JsonObject lights = read("data/forge/tags/blocks/traffic_lights.json");
        assertTrue(lights.get("replace").getAsBoolean());
        assertFalse(lights.getAsJsonArray("values").isEmpty());
        for (JsonElement e : lights.getAsJsonArray("values")) {
            JsonObject entry = e.getAsJsonObject();
            assertTrue(entry.get("id").getAsString().startsWith("saros_road_signs_mod:"));
            assertFalse(entry.get("required").getAsBoolean(), "an unregistered block must not void the tag");
        }
    }

    @Test
    void cargoLootTablesParseWithoutNamingAnyItem() throws Exception {
        for (String n : new String[] {"train_cargo_loader", "train_cargo_unloader"}) {
            JsonObject t = read("data/mtr/loot_tables/blocks/" + n + ".json");
            assertEquals("minecraft:block", t.get("type").getAsString());
            assertEquals(0, t.getAsJsonArray("pools").size());
        }
    }
}
