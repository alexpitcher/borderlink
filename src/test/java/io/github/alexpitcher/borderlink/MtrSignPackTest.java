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
    void everySignAndObjectFollowsMtrCustomResourceSchema() throws Exception {
        JsonObject root = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/mtr_custom_resources.json"))).getAsJsonObject();
        JsonObject lang = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/lang/en_us.json"))).getAsJsonObject();
        assertEquals(672, root.getAsJsonArray("signs").size());
        assertEquals(128, root.getAsJsonArray("objects").size());

        Set<String> ids = new HashSet<>();
        int iconOnly = 0, compact = 0;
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
            if (s.get("small").getAsBoolean()) compact++;
            String key = s.get("customText").getAsString();
            if (key.isEmpty()) {
                iconOnly++;
            } else {
                assertTrue(lang.has(key), "missing lang key " + key);
                String[] parts = lang.get(key).getAsString().split("\\|");
                assertEquals(2, parts.length, key + " is first|second");
                assertFalse(parts[0].isBlank() || parts[1].isBlank());
            }
            assertEquals("173A63", s.get("backgroundColor").getAsString().toUpperCase());
        }
        assertEquals(112, iconOnly, "56 square pictograms + 56 compact pictograms");
        assertEquals(168, compact, "56 compact pictograms + 112 compact bilingual signs");

        for (var el : root.getAsJsonArray("objects")) {
            JsonObject o = el.getAsJsonObject();
            String id = o.get("id").getAsString();
            assertTrue(id.startsWith("borderlink_"), id);
            assertTrue(ids.add(id), "duplicate object id " + id);
            assertTrue(o.get("flipTextureV").getAsBoolean(), id + " must set flipTextureV=true for OBJ V coordinates");
            String nameKey = o.get("name").getAsString();
            assertTrue(lang.has(nameKey) && !lang.get(nameKey).getAsString().isBlank(), "missing object lang " + nameKey);
            String modelRef = o.get("modelResource").getAsString();
            Path objPath = PACK.resolve("assets/borderlink_signs/" + modelRef.substring("borderlink_signs:".length()));
            assertTrue(Files.isRegularFile(objPath) && Files.size(objPath) > 64, "missing model " + objPath);
            String texRef = o.get("textureResource").getAsString();
            Path texPath = PACK.resolve("assets/borderlink_signs/" + texRef.substring("borderlink_signs:".length()));
            var oimg = ImageIO.read(texPath.toFile());
            assertNotNull(oimg, "unreadable texture " + texPath);
            assertTrue(oimg.getWidth() >= 96 && oimg.getHeight() >= 112, texPath.toString());
        }
    }

    @Test
    void flippedSignsMoveTheirTextButNeverMirrorTheIcon() throws Exception {
        // MTR's flipTexture mirrors the whole icon: a "_right" arrow would point left and flags would read backwards (found on a real client).
        JsonObject root = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/mtr_custom_resources.json"))).getAsJsonObject();
        int flipped = 0, textBearing = 0;
        for (var el : root.getAsJsonArray("signs")) {
            JsonObject s = el.getAsJsonObject();
            String id = s.get("id").getAsString();
            assertFalse(s.get("flipTexture").getAsBoolean(), id + " must not mirror its icon");
            assertEquals(id.endsWith("_flipped"), s.get("flipCustomText").getAsBoolean(), id);
            if (!s.get("customText").getAsString().isEmpty()) textBearing++;
            if (id.endsWith("_flipped")) flipped++;
        }
        assertEquals(560, textBearing, "448 standard + 112 compact bilingual signs");
        assertEquals(textBearing / 2, flipped);
    }

    @Test
    void territoryOrderIsFrenchFirstEnglishFirstGermanFirst() throws Exception {
        JsonObject lang = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/lang/fr_fr.json"))).getAsJsonObject();
        assertEquals("Contrôle des passeports|Passport control", lang.get("sign.borderlink.passport_control_fr").getAsString());
        assertEquals("Passport control|Contrôle des passeports", lang.get("sign.borderlink.passport_control_uk").getAsString());
        assertEquals("Passkontrolle|Passport control", lang.get("sign.borderlink.passport_control_de").getAsString());
        assertEquals("Паспортный контроль|Passport control", lang.get("sign.borderlink.passport_control_ru").getAsString());
        JsonObject ru = JsonParser.parseString(Files.readString(PACK.resolve("assets/mtr/lang/ru_ru.json"))).getAsJsonObject();
        assertEquals(lang, ru, "every client language file carries the same sign texts");
        Set<String> ids = new HashSet<>();
        assertTrue(Files.exists(PACK.resolve("pack.mcmeta")));
        assertEquals(15, JsonParser.parseString(Files.readString(PACK.resolve("pack.mcmeta"))).getAsJsonObject().getAsJsonObject("pack").get("pack_format").getAsInt());
    }
}
