package io.github.alexpitcher.borderlink;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Production-asset guard (issue #3): the committed models, blockstates, textures and Blockbench sources must be
 * consistent with each other and with the renderer's assumptions. Runs on the shipped resources, no Minecraft
 * classes, so it also runs in plain {@code ./gradlew test}. It never regenerates anything.
 */
class AssetValidationTest {

    private static final String ASSETS = "/assets/borderlink/";
    /** Models the client renderer fetches by name (RenderGateDoor.MODELS) plus every block/item model parent. */
    private static final List<String> RENDERER_MODELS = List.of("gate_leaf_l", "gate_leaf_r", "gate_indicator_open", "gate_indicator_closed", "gate_indicator_moving");

    private static JsonObject json(String path) throws IOException {
        try (InputStream in = AssetValidationTest.class.getResourceAsStream(ASSETS + path)) {
            assertNotNull(in, "missing resource " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream in = AssetValidationTest.class.getResourceAsStream(ASSETS + path)) {
            assertNotNull(in, "missing resource " + path);
            return in.readAllBytes();
        }
    }

    private static String name(String modelRef) {
        assertTrue(modelRef.startsWith("borderlink:"), "unexpected namespace in " + modelRef);
        return modelRef.substring("borderlink:".length());
    }

    @Test
    void blockstatesReferenceExistingModelsAndCoverEveryState() throws Exception {
        for (String block : List.of("gate_door", "gate_reader", "passport_kiosk", "country_admin", "border_management")) {
            JsonObject variants = json("blockstates/" + block + ".json").getAsJsonObject("variants");
            assertFalse(variants.entrySet().isEmpty(), block + " has no variants");
            for (Map.Entry<String, JsonElement> e : variants.entrySet()) {
                json("models/" + name(e.getValue().getAsJsonObject().get("model").getAsString()) + ".json");
            }
        }
        // gate_door: 4 facings x 4 phases; reader: 4 facings x 2 sides x 3 widths; kiosk: 4 facings
        assertEquals(16, json("blockstates/gate_door.json").getAsJsonObject("variants").size());
        assertEquals(192, json("blockstates/gate_reader.json").getAsJsonObject("variants").size());
        assertEquals(4, json("blockstates/passport_kiosk.json").getAsJsonObject("variants").size());
    }

    @Test
    void countryAdminTableIsComplete() throws Exception {
        assertEquals(4, json("blockstates/country_admin.json").getAsJsonObject("variants").size(), "four facings");
        try (InputStream in = AssetValidationTest.class.getResourceAsStream("/data/borderlink/loot_tables/blocks/country_admin.json")) {
            assertNotNull(in, "the table must drop itself");
            assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("borderlink:country_admin"));
        }
        try (InputStream in = AssetValidationTest.class.getResourceAsStream("/data/minecraft/tags/blocks/mineable/pickaxe.json")) {
            assertNotNull(in);
            assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("borderlink:country_admin"));
        }
    }

    @Test
    void borderManagementWorkstationIsComplete() throws Exception {
        assertEquals(4, json("blockstates/border_management.json").getAsJsonObject("variants").size(), "four facings");
        for (String path : List.of("/data/borderlink/loot_tables/blocks/border_management.json", "/data/minecraft/tags/blocks/mineable/pickaxe.json")) {
            try (InputStream in = AssetValidationTest.class.getResourceAsStream(path)) {
                assertNotNull(in, path);
                assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("borderlink:border_management"), path);
            }
        }
    }

    @Test
    void itemModelsResolve() throws Exception {
        for (String item : List.of("gate_door", "gate_reader", "passport_kiosk", "passport", "country_admin", "border_management", "booth_desk", "booth_counter", "booth_wall", "booth_wall_glass", "booth_canopy", "booth_fascia", "security_ceiling_light", "security_sounder", "security_beacon")) {
            JsonObject m = json("models/item/" + item + ".json");
            if (m.has("parent") && m.get("parent").getAsString().startsWith("borderlink:")) {
                json("models/" + name(m.get("parent").getAsString()) + ".json");
            }
        }
    }

    @Test
    void everyModelIsWellFormed() throws Exception {
        List<String> models = new ArrayList<>(RENDERER_MODELS);
        models.addAll(List.of("gate_door", "gate_door_display", "gate_reader", "passport_kiosk", "country_admin", "bms", "passport", "booth_desk", "booth_desk_glass", "booth_desk_item", "booth_counter", "booth_counter_glass", "booth_counter_item", "booth_wall", "booth_wall_glass", "booth_canopy", "booth_fascia", "security_ceiling_light", "security_ceiling_light_item", "security_sounder", "security_beacon", "security_beacon_item"));
        for (String model : models) {
            JsonObject m = json("models/block/" + model + ".json");
            JsonObject textures = m.getAsJsonObject("textures");
            String tex = textures.get("0").getAsString();
            assertEquals(tex, textures.get("particle").getAsString(), model + ": particle texture");
            var image = ImageIO.read(new java.io.ByteArrayInputStream(bytes("textures/" + name(tex) + ".png")));
            assertNotNull(image, model + ": texture is not a readable PNG");
            assertEquals(image.getWidth(), image.getHeight(), model + ": texture must be square");
            assertEquals(0, image.getWidth() & (image.getWidth() - 1), model + ": texture size must be a power of two");
            JsonArray elements = m.getAsJsonArray("elements");
            assertTrue(elements.size() > 0, model + " has no elements");
            for (JsonElement el : elements) {
                JsonObject e = el.getAsJsonObject();
                String id = model + "/" + e.get("name").getAsString();
                for (int axis = 0; axis < 3; axis++) {
                    double from = e.getAsJsonArray("from").get(axis).getAsDouble(), to = e.getAsJsonArray("to").get(axis).getAsDouble();
                    assertTrue(from <= to, id + ": from > to");
                    assertTrue(from >= -16 && to <= 32, id + ": outside Minecraft's -16..32 limit");
                }
                if (e.has("rotation")) {
                    double angle = e.getAsJsonObject("rotation").get("angle").getAsDouble();
                    assertTrue(Math.abs(angle) <= 45 && (angle / 22.5) == Math.rint(angle / 22.5), id + ": invalid rotation " + angle);
                }
                assertFalse(e.getAsJsonObject("faces").entrySet().isEmpty(), id + " has no faces");
                for (var f : e.getAsJsonObject("faces").entrySet()) {
                    JsonArray uv = f.getValue().getAsJsonObject().getAsJsonArray("uv");
                    for (int i = 0; i < 4; i++) {
                        double v = uv.get(i).getAsDouble();
                        assertTrue(v >= 0 && v <= 16, id + "." + f.getKey() + ": uv outside the texture (" + v + ")");
                    }
                    assertTrue(uv.get(0).getAsDouble() < uv.get(2).getAsDouble() && uv.get(1).getAsDouble() < uv.get(3).getAsDouble(),
                            id + "." + f.getKey() + ": empty or inverted uv");
                    assertEquals("#0", f.getValue().getAsJsonObject().get("texture").getAsString());
                }
            }
        }
    }

    @Test
    void screenIconsAndPixelExist() throws Exception {
        var icons = ImageIO.read(new java.io.ByteArrayInputStream(bytes("textures/screen/icons.png")));
        assertEquals(512, icons.getWidth());
        assertEquals(512, icons.getHeight());
        assertNotNull(ImageIO.read(new java.io.ByteArrayInputStream(bytes("textures/screen/pixel.png"))));
    }

    /** The committed Blockbench sources are the truth: their embedded texture must be byte-identical to the shipped PNG. */
    @Test
    void blockbenchSourcesMatchShippedTextures() throws Exception {
        Path dir = Path.of("assets-src", "blockbench");
        assertTrue(Files.isDirectory(dir), "assets-src/blockbench must be committed (run tests from the repo root)");
        int n = 0;
        try (var files = Files.list(dir)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".bbmodel")).toList()) {
                JsonObject doc = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                String tex = doc.getAsJsonObject("borderlink").get("texture").getAsString();
                String src = doc.getAsJsonArray("textures").get(0).getAsJsonObject().get("source").getAsString();
                byte[] embedded = Base64.getDecoder().decode(src.substring(src.indexOf(',') + 1));
                assertArrayEquals(embedded, bytes("textures/block/" + tex + ".png"), p.getFileName() + ": shipped texture differs from the embedded source texture (run scripts/export_assets.py)");
                for (String out : doc.getAsJsonObject("borderlink").getAsJsonObject("outputs").keySet()) json("models/block/" + out + ".json");
                n++;
            }
        }
        assertEquals(18, n, "expected e-gate booth, booth desk, booth counter, booth cubicle, gate, gate variants, reader, kiosk, admin table, BMS, passport, queue, floor, overhead, flag, security ceiling light, security sounder and security beacon sources");
    }

    /** The renderer draws on the glass the model actually has: keep ReaderGeometry and gate_reader.json in step. */
    @Test
    void readerGeometryMatchesTheModel() throws Exception {
        JsonObject head = null;
        for (JsonElement el : json("models/block/gate_reader.json").getAsJsonArray("elements")) {
            if (el.getAsJsonObject().get("name").getAsString().equals("head/glass")) head = el.getAsJsonObject();
        }
        assertNotNull(head, "head/glass element");
        double eps = 1e-3;
        assertEquals(ReaderGeometry.GLASS_X0, head.getAsJsonArray("from").get(0).getAsDouble(), eps);
        assertEquals(ReaderGeometry.GLASS_Y0, head.getAsJsonArray("from").get(1).getAsDouble(), eps);
        assertEquals(ReaderGeometry.GLASS_X1, head.getAsJsonArray("to").get(0).getAsDouble(), eps);
        assertEquals(ReaderGeometry.GLASS_Y1, head.getAsJsonArray("to").get(1).getAsDouble(), eps);
        // the glass sits 0.1 behind the model-space surface plane the renderer draws on
        assertEquals(ReaderGeometry.GLASS_Z, head.getAsJsonArray("to").get(2).getAsDouble(), eps);
        JsonObject rot = head.getAsJsonObject("rotation");
        assertEquals("x", rot.get("axis").getAsString());
        assertEquals(ReaderGeometry.TILT, rot.get("angle").getAsDouble(), eps);
        assertEquals(ReaderGeometry.PIVOT_X, rot.getAsJsonArray("origin").get(0).getAsDouble(), eps);
        assertEquals(ReaderGeometry.PIVOT_Y, rot.getAsJsonArray("origin").get(1).getAsDouble(), eps);
        assertEquals(ReaderGeometry.PIVOT_Z, rot.getAsJsonArray("origin").get(2).getAsDouble(), eps);
    }

    /** The overhead renderer draws on the glass of checkpoint_display.json, and the reader's deck overlay sits on its pad. */
    @Test
    void overheadAndDeckGeometryMatchTheModels() throws Exception {
        double eps = 1e-3;
        JsonObject glass = null;
        for (JsonElement el : json("models/block/checkpoint_display.json").getAsJsonArray("elements")) {
            if (el.getAsJsonObject().get("name").getAsString().equals("head/glass")) glass = el.getAsJsonObject();
        }
        assertNotNull(glass, "head/glass element");
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_X0, glass.getAsJsonArray("from").get(0).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_Y0, glass.getAsJsonArray("from").get(1).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_X1, glass.getAsJsonArray("to").get(0).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_Y1, glass.getAsJsonArray("to").get(1).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.GLASS_Z, glass.getAsJsonArray("to").get(2).getAsDouble(), eps);
        for (int span : new int[]{1, 3}) {
            JsonObject g = null;
            String file = "models/block/checkpoint_display_" + span + ".json";
            for (JsonElement el : json(file).getAsJsonArray("elements")) if (el.getAsJsonObject().get("name").getAsString().endsWith("head/glass")) g = el.getAsJsonObject();
            assertNotNull(g, file + " glass");
            assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.glassX0(span), g.getAsJsonArray("from").get(0).getAsDouble(), eps);
            assertEquals(io.github.alexpitcher.borderlink.client.OverheadGeometry.glassX1(span), g.getAsJsonArray("to").get(0).getAsDouble(), eps);
        }
        JsonObject pad = null;
        for (JsonElement el : json("models/block/gate_reader.json").getAsJsonArray("elements")) {
            if (el.getAsJsonObject().get("name").getAsString().equals("deck/pad")) pad = el.getAsJsonObject();
        }
        assertNotNull(pad, "deck/pad element");
        assertEquals(ReaderGeometry.DECK_X0, pad.getAsJsonArray("from").get(0).getAsDouble(), eps);
        assertEquals(ReaderGeometry.DECK_X1, pad.getAsJsonArray("to").get(0).getAsDouble(), eps);
        assertEquals(ReaderGeometry.DECK_Z0, pad.getAsJsonArray("from").get(2).getAsDouble(), eps);
        assertEquals(ReaderGeometry.DECK_Z1, pad.getAsJsonArray("to").get(2).getAsDouble(), eps);
        assertEquals(ReaderGeometry.DECK_Y, pad.getAsJsonArray("to").get(1).getAsDouble(), 0.06, "overlay must sit on the pad top");
    }

    /** Minecraft refuses to load a model whose elements leave -16..32 (the real client rejected the flag rod at x=33 once). */
    @Test
    void everyModelElementIsInsideMinecraftsLimits() throws Exception {
        try (var files = Files.list(Path.of("src/main/resources/assets/borderlink/models/block"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                var doc = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!doc.has("elements")) continue;
                for (JsonElement el : doc.getAsJsonArray("elements")) {
                    for (String k : new String[]{"from", "to"}) for (JsonElement v : el.getAsJsonObject().getAsJsonArray(k)) {
                        double d = v.getAsDouble();
                        assertTrue(d >= -16 && d <= 32, p.getFileName() + " " + el.getAsJsonObject().get("name") + "." + k + " = " + d + " is outside -16..32");
                    }
                }
            }
        }
    }

    /** A tall flagstaff is a stack of blocks: every facing x height of the base, and every facing x top/mid of a segment, must resolve to a model. */
    @Test
    void flagstaffStackBlockstatesCoverEveryState() throws Exception {
        JsonObject pole = json("blockstates/flag_pole.json").getAsJsonObject("variants");
        for (String f : new String[]{"north", "south", "east", "west"}) {
            for (int h = 1; h <= io.github.alexpitcher.borderlink.block.FlagStack.MAX_HEIGHT; h++) {
                String key = "facing=" + f + ",height=" + h;
                assertTrue(pole.has(key), "flag_pole blockstate lacks " + key);
                assertEquals(h == 1 ? "borderlink:block/flag_pole" : "borderlink:block/flag_pole_base", pole.getAsJsonObject(key).get("model").getAsString());
            }
            JsonObject seg = json("blockstates/flag_segment.json").getAsJsonObject("variants");
            assertEquals("borderlink:block/flag_pole_top", seg.getAsJsonObject("facing=" + f + ",top=true").get("model").getAsString());
            assertEquals("borderlink:block/flag_pole_mid", seg.getAsJsonObject("facing=" + f + ",top=false").get("model").getAsString());
        }
        for (String m : new String[]{"flag_pole_base", "flag_pole_mid", "flag_pole_top"}) assertTrue(json("models/block/" + m + ".json").has("elements"), m);
    }

    /** The stack's pieces must join: the top piece carries the same finial and rod height as the single-block pole, so the cloth geometry holds. */
    @Test
    void flagstaffTopPieceMatchesTheSingleBlockPoleAboveItsShaft() throws Exception {
        JsonObject single = null, top = null;
        for (JsonElement el : json("models/block/flag_pole.json").getAsJsonArray("elements")) if (el.getAsJsonObject().get("name").getAsString().equals("pole/rod_top")) single = el.getAsJsonObject();
        for (JsonElement el : json("models/block/flag_pole_top.json").getAsJsonArray("elements")) if (el.getAsJsonObject().get("name").getAsString().equals("seg_top/rod_top")) top = el.getAsJsonObject();
        assertNotNull(single); assertNotNull(top);
        assertEquals(single.get("from"), top.get("from"));
        assertEquals(single.get("to"), top.get("to"));
    }

    /** The flag renderer hangs the cloth where the models' rods are: the pole's flying rod spans the cloth width, the wall flag sits under its rod. */
    @Test
    void flagClothGeometryMatchesTheModels() throws Exception {
        double eps = 1e-3;
        JsonObject rod = null, wallRod = null;
        for (JsonElement el : json("models/block/flag_pole.json").getAsJsonArray("elements")) if (el.getAsJsonObject().get("name").getAsString().equals("pole/rod_top")) rod = el.getAsJsonObject();
        for (JsonElement el : json("models/block/flag_wall.json").getAsJsonArray("elements")) if (el.getAsJsonObject().get("name").getAsString().equals("wall/rod")) wallRod = el.getAsJsonObject();
        assertNotNull(rod, "pole/rod_top");
        assertNotNull(wallRod, "wall/rod");
        assertEquals(io.github.alexpitcher.borderlink.client.FlagGeometry.POLE_X1, rod.getAsJsonArray("to").get(0).getAsDouble(), eps, "cloth ends where the rod ends");
        assertEquals(io.github.alexpitcher.borderlink.client.FlagGeometry.POLE_Y1, rod.getAsJsonArray("to").get(1).getAsDouble(), 0.4, "cloth hangs from the rod");
        assertEquals(io.github.alexpitcher.borderlink.client.FlagGeometry.POLE_Z, (rod.getAsJsonArray("from").get(2).getAsDouble() + rod.getAsJsonArray("to").get(2).getAsDouble()) / 2, eps, "cloth is in the rod's plane");
        assertTrue(io.github.alexpitcher.borderlink.client.FlagGeometry.WALL_Y1 >= wallRod.getAsJsonArray("from").get(1).getAsDouble() && io.github.alexpitcher.borderlink.client.FlagGeometry.WALL_Y1 <= wallRod.getAsJsonArray("to").get(1).getAsDouble(), "wall cloth is wrapped over its rod");
        assertTrue(io.github.alexpitcher.borderlink.client.FlagGeometry.WALL_Z >= wallRod.getAsJsonArray("from").get(2).getAsDouble() - eps && io.github.alexpitcher.borderlink.client.FlagGeometry.WALL_Z <= wallRod.getAsJsonArray("to").get(2).getAsDouble() + eps, "wall cloth is within the rod's depth");
    }

    /** The kiosk renderer draws on the screen the model actually has: keep KioskGeometry and passport_kiosk.json in step. */
    @Test
    void kioskGeometryMatchesTheModel() throws Exception {
        JsonObject screen = null;
        for (JsonElement el : json("models/block/passport_kiosk.json").getAsJsonArray("elements")) {
            if (el.getAsJsonObject().get("name").getAsString().equals("head/screen")) screen = el.getAsJsonObject();
        }
        assertNotNull(screen, "head/screen element");
        double eps = 1e-3;
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.SCREEN_X0, screen.getAsJsonArray("from").get(0).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.SCREEN_Y0, screen.getAsJsonArray("from").get(1).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.SCREEN_X1, screen.getAsJsonArray("to").get(0).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.SCREEN_Y1, screen.getAsJsonArray("to").get(1).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.SCREEN_Z, screen.getAsJsonArray("to").get(2).getAsDouble(), eps);
        JsonObject rot = screen.getAsJsonObject("rotation");
        assertEquals("x", rot.get("axis").getAsString());
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.TILT, rot.get("angle").getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.PIVOT_X, rot.getAsJsonArray("origin").get(0).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.PIVOT_Y, rot.getAsJsonArray("origin").get(1).getAsDouble(), eps);
        assertEquals(io.github.alexpitcher.borderlink.client.KioskGeometry.PIVOT_Z, rot.getAsJsonArray("origin").get(2).getAsDouble(), eps);
    }

    /** The door renderer swings each leaf about a hinge inside its housing: the models must actually put the hinge there. */
    @Test
    void leafModelsHingeWhereTheRendererPivots() throws Exception {
        for (String side : List.of("l", "r")) {
            double hinge = side.equals("l") ? 1.0 : 15.0;
            boolean found = false;
            for (JsonElement el : json("models/block/gate_leaf_" + side + ".json").getAsJsonArray("elements")) {
                JsonObject e = el.getAsJsonObject();
                if (!e.get("name").getAsString().endsWith("hinge_stile")) continue;
                double a = e.getAsJsonArray("from").get(0).getAsDouble(), b = e.getAsJsonArray("to").get(0).getAsDouble();
                found = Math.abs((side.equals("l") ? a : b) - hinge) < 1e-3;
            }
            assertTrue(found, "gate_leaf_" + side + ": hinge stile must start at the renderer's pivot x=" + hinge);
        }
    }

    /**
     * Two cuboids with a face on (or within 0.05 px of) the same plane, facing the same way, over an overlapping area are drawn at the same depth and the GPU
     * alternates between them as the camera moves (the flicker seen on the gate pillars). Fix with scripts/fix_coplanar.py.
     */
    @Test
    void noCoplanarSameDirectionFacesOverlap() throws Exception {
        String[] dirs = {"west", "east", "down", "up", "north", "south"};
        int[] axis = {0, 0, 1, 1, 2, 2};
        int[] sign = {-1, 1, -1, 1, -1, 1};
        List<String> problems = new ArrayList<>();
        for (String model : List.of("gate_door", "gate_door_display", "gate_leaf_l", "gate_leaf_r", "gate_indicator_open", "gate_indicator_closed", "gate_indicator_moving", "gate_reader", "passport_kiosk", "bms", "booth_desk", "booth_desk_glass", "booth_desk_item", "booth_counter", "booth_counter_glass", "booth_counter_item", "booth_wall", "booth_wall_glass", "booth_canopy", "booth_fascia", "country_admin", "glass_partition_arm", "glass_partition_core", "security_ceiling_light", "security_ceiling_light_item", "security_sounder", "security_beacon", "security_beacon_item")) {
            JsonArray els = json("models/block/" + model + ".json").getAsJsonArray("elements");
            if (model.startsWith("gate_indicator")) { // overlays are drawn on top of the housing
                JsonArray both = json("models/block/gate_door.json").getAsJsonArray("elements").deepCopy();
                both.addAll(els);
                els = both;
            }
            problems.addAll(zFight(model, els));
        }
        assertTrue(problems.isEmpty(), "z-fighting faces: " + problems);
    }

    /** Same-direction faces on one plane that overlap, between any two (unrotated) elements: the flicker described above. */
    private static List<String> zFight(String label, JsonArray els) {
        String[] dirs = {"west", "east", "down", "up", "north", "south"};
        int[] axis = {0, 0, 1, 1, 2, 2};
        int[] sign = {-1, 1, -1, 1, -1, 1};
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < els.size(); i++) {
            for (int k = i + 1; k < els.size(); k++) {
                JsonObject a = els.get(i).getAsJsonObject(), b = els.get(k).getAsJsonObject();
                if (a.has("rotation") || b.has("rotation")) continue;
                for (int d = 0; d < 6; d++) {
                    if (!a.getAsJsonObject("faces").has(dirs[d]) || !b.getAsJsonObject("faces").has(dirs[d])) continue;
                    double[] fa = coords(a, "from"), ta = coords(a, "to"), fb = coords(b, "from"), tb = coords(b, "to");
                    double pa = sign[d] > 0 ? ta[axis[d]] : fa[axis[d]], pb = sign[d] > 0 ? tb[axis[d]] : fb[axis[d]];
                    if (Math.abs(pa - pb) >= 0.049) continue;
                    double overlap = 1;
                    for (int ax = 0; ax < 3; ax++) {
                        if (ax == axis[d]) continue;
                        overlap *= Math.max(0, Math.min(ta[ax], tb[ax]) - Math.max(fa[ax], fb[ax]));
                    }
                    if (overlap > 0.001) problems.add(label + ": elements " + i + " and " + k + " share a " + dirs[d] + " face");
                }
            }
        }
        return problems;
    }

    /**
     * A glass partition is 1.5 blocks tall, so stacking one on another used to overlap their upper/lower halves in the same plane
     * and the glass flickered. With another piece above or below, the block picks the lo / mid / hi variant; a lo + mid + hi stack
     * (and a lo + hi pair) must have no coplanar overlapping faces, for the post and for the arm.
     */
    @Test
    void stackedGlassPartitionsDoNotZFight() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String part : List.of("core", "arm")) {
            for (String[] stack : new String[][]{{"lo", "hi"}, {"lo", "mid", "hi"}, {"lo", "mid", "mid", "hi"}}) {
                JsonArray all = new JsonArray();
                for (int level = 0; level < stack.length; level++) {
                    for (var el : json("models/block/glass_partition_" + part + "_" + stack[level] + ".json").getAsJsonArray("elements")) {
                        JsonObject c = el.getAsJsonObject().deepCopy();
                        for (String key : List.of("from", "to")) {
                            JsonArray arr = c.getAsJsonArray(key);
                            arr.set(1, new com.google.gson.JsonPrimitive(arr.get(1).getAsDouble() + 16.0 * level));
                        }
                        all.add(c);
                    }
                }
                problems.addAll(zFight(part + " " + String.join("+", stack), all));
            }
        }
        assertTrue(problems.isEmpty(), "stacked partitions z-fight: " + problems);
    }

    private static double[] coords(JsonObject el, String key) {
        JsonArray arr = el.getAsJsonArray(key);
        return new double[]{arr.get(0).getAsDouble(), arr.get(1).getAsDouble(), arr.get(2).getAsDouble()};
    }
}
