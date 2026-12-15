package io.github.alexpitcher.borderlink;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Validates BorderLink's Great British Railways (`borderlink-gbr`) rolling stock pack structure, searchability and textures (#80). */
class GbrPackValidationTest {

    private static final Path PACK = Path.of("resourcepacks", "borderlink-gbr");
    private static final Gson GSON = new Gson();

    @Test
    void gbrPackDefinesCohesiveSearchableIntercityRegionalAndCommuterFleet() throws Exception {
        Path mcmetaPath = PACK.resolve("pack.mcmeta");
        assertTrue(Files.isRegularFile(mcmetaPath), "pack.mcmeta must exist");
        JsonObject mcmeta = GSON.fromJson(Files.readString(mcmetaPath, StandardCharsets.UTF_8), JsonObject.class);
        assertEquals(15, mcmeta.getAsJsonObject("pack").get("pack_format").getAsInt());

        Path resPath = PACK.resolve("assets/mtr/mtr_custom_resources.json");
        assertTrue(Files.isRegularFile(resPath), "mtr_custom_resources.json must exist");
        JsonObject root = GSON.fromJson(Files.readString(resPath, StandardCharsets.UTF_8), JsonObject.class);
        var vehicles = root.getAsJsonArray("vehicles");
        assertEquals(18, vehicles.size(), "expected 18 GBR vehicles across Class 800, Class 387 and Class 730");

        Set<String> ids = new HashSet<>();
        boolean has800 = false, has387 = false, has730 = false;
        for (JsonElement el : vehicles) {
            JsonObject v = el.getAsJsonObject();
            String id = v.get("id").getAsString();
            String name = v.get("name").getAsString();
            String desc = v.get("description").getAsString();
            assertTrue(ids.add(id), "duplicate vehicle id: " + id);
            assertFalse(id.startsWith("class_387_gbr_southern"), "must preserve third-party vehicle ids without collision");

            // MTR's selector searches `name` only: every vehicle must match United Kingdom and GBR, with Great British Railways in description
            assertTrue(name.contains("United Kingdom"), "title must include country for search: " + name);
            assertTrue(name.contains("GBR"), "title must include GBR for search: " + name);
            assertTrue(desc.contains("Great British Railways") && desc.contains("MIT"), "description must explain class, GBR branding and MIT base: " + id);

            if (id.contains("_800_")) has800 = true;
            if (id.contains("_387_")) has387 = true;
            if (id.contains("_730_")) has730 = true;

            for (JsonElement mEl : v.getAsJsonArray("models")) {
                String texRef = mEl.getAsJsonObject().get("textureResource").getAsString();
                assertTrue(texRef.startsWith("mtr:borderlink_gbr/"), "expected BorderLink GBR texture ref: " + texRef);
                Path texFile = PACK.resolve("assets/mtr").resolve(texRef.substring("mtr:".length()));
                assertTrue(Files.isRegularFile(texFile), "missing texture file: " + texFile);
                var img = ImageIO.read(texFile.toFile());
                assertNotNull(img, "unreadable PNG: " + texFile);
                assertTrue(img.getWidth() >= 1472 && img.getWidth() == img.getHeight(), "unexpected texture size: " + texFile);
            }
        }
        assertTrue(has800 && has387 && has730, "all three GBR tiers (800 Intercity, 387 Regional, 730 Commuter) must be present");
    }
}
