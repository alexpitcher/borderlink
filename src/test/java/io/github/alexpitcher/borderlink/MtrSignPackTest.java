package io.github.alexpitcher.borderlink;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The optional MTR border-sign pack (resourcepacks/borderlink-mtr-signs) follows MTR 4.0.5's custom-sign schema and is internally consistent. */
class MtrSignPackTest {

    private static final Path PACK = Path.of("resourcepacks", "borderlink-mtr-signs");

    @Test
    void everySignHasAUniqueIdAnExistingSquareTextureAndBilingualText() throws Exception {
        JsonObject root = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/mtr_custom_resources.json"))).getAsJsonObject();
        JsonObject lang = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/lang/en_us.json"))).getAsJsonObject();
        assertTrue(root.getAsJsonArray("signs").size() >= 16 * 3 * 2);
        Set<String> ids = new HashSet<>();
        for (var el : root.getAsJsonArray("signs")) {
            JsonObject s = el.getAsJsonObject();
            String id = s.get("id").getAsString();
            assertTrue(id.startsWith("borderlink_") && !id.startsWith("!"), id);
            assertTrue(ids.add(id), "duplicate id " + id);
            String tex = s.get("textureResource").getAsString();
            assertTrue(tex.startsWith("borderlink_signs:textures/sign/"), tex);
            Path png = PACK.resolve("assets/borderlink_signs/textures/sign/" + tex.substring(tex.lastIndexOf('/') + 1));
            var img = ImageIO.read(png.toFile());
            assertEquals(128, img.getWidth(), png.toString());
            assertEquals(128, img.getHeight(), png.toString());
            String key = s.get("customText").getAsString();
            assertTrue(lang.has(key), "missing lang key " + key);
            String[] parts = lang.get(key).getAsString().split("\\|");
            assertEquals(2, parts.length, key + " is first|second");
            assertFalse(parts[0].isBlank() || parts[1].isBlank());
            assertEquals("173A63", s.get("backgroundColor").getAsString().toUpperCase());
        }
    }

    @Test
    void territoryOrderIsFrenchFirstEnglishFirstGermanFirst() throws Exception {
        JsonObject lang = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/lang/fr_fr.json"))).getAsJsonObject();
        assertEquals("Contrôle des passeports|Passport control", lang.get("sign.borderlink.passport_control_fr").getAsString());
        assertEquals("Passport control|Contrôle des passeports", lang.get("sign.borderlink.passport_control_uk").getAsString());
        assertEquals("Passkontrolle|Passport control", lang.get("sign.borderlink.passport_control_de").getAsString());
        Set<String> ids = new HashSet<>();
        assertTrue(Files.exists(PACK.resolve("pack.mcmeta")));
        assertEquals(15, JsonParser.parseString(Files.readString(PACK.resolve("pack.mcmeta"))).getAsJsonObject().getAsJsonObject("pack").get("pack_format").getAsInt());
    }
}
