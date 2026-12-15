package io.github.alexpitcher.borderlink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The blocks-atlas filter (assets/minecraft/atlases/blocks.json) keeps the modpack's atlas inside a 16384-pixel GPU limit. A pattern that
 * fails to compile would break every resource reload, so check the file's shape and that each pattern is anchored (Minecraft matches
 * with find(), so an unanchored one would filter far more than listed).
 */
class AtlasFilterTest {

    private static JsonArray sources() throws IOException {
        try (Reader in = new InputStreamReader(AtlasFilterTest.class.getResourceAsStream("/assets/minecraft/atlases/blocks.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("sources");
        }
    }

    @Test
    void everyFilterIsAnAnchoredCompilablePattern() throws IOException {
        JsonArray sources = sources();
        assertFalse(sources.isEmpty());
        sources.forEach(e -> {
            JsonObject s = e.getAsJsonObject();
            assertEquals("minecraft:filter", s.get("type").getAsString());
            JsonObject p = s.getAsJsonObject("pattern");
            for (String key : new String[] {"namespace", "path"}) {
                String regex = p.get(key).getAsString();
                assertTrue(regex.startsWith("^") && regex.endsWith("$"), key + " must be anchored: " + regex);
                Pattern.compile(regex);
            }
        });
    }

    @Test
    void filtersLeaveSpritesOfOtherNamespacesAlone() throws IOException {
        JsonObject first = sources().get(0).getAsJsonObject().getAsJsonObject("pattern");
        Pattern ns = Pattern.compile(first.get("namespace").getAsString());
        assertFalse(ns.matcher("minecraft").find());
        assertFalse(ns.matcher("borderlink").find());
    }
}
