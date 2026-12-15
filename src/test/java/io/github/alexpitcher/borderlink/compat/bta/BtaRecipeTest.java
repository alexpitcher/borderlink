package io.github.alexpitcher.borderlink.compat.bta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;

class BtaRecipeTest {

    private static JsonObject recipe() throws Exception {
        return JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/borderlink/bta_completion.json"))).getAsJsonObject();
    }

    /** The two official BTA jars, which scripts/bta_completion/build_recipe.py downloads (hash-checked) into build/bta. */
    private static ZipFile jar(JsonObject r, String key) throws Exception {
        Path p = Path.of("build/bta", Path.of(r.getAsJsonObject(key).get("file").getAsString()).getFileName().toString());
        assumeTrue(Files.isRegularFile(p), "run scripts/bta_completion/build_recipe.py first to fetch " + p);
        return new ZipFile(p.toFile());
    }

    private static BtaRecipe open(JsonObject r, ZipFile bta, ZipFile legacy) {
        return new BtaRecipe(r, bta, legacy, p -> {
            try {
                return new FileInputStream(Path.of("src/main/resources", p).toFile());
            } catch (Exception e) {
                return null;
            }
        });
    }

    /** A turned variant is the base model plus a Forge root transform, in the direction BTA's own hand-turned signs use. */
    @Test
    void turnsFollowBtasOwnAngledSigns() throws Exception {
        JsonObject r = recipe();
        try (ZipFile bta = jar(r, "bta"); ZipFile legacy = jar(r, "legacy")) {
            BtaRecipe x = open(r, bta, legacy);
            for (String[] c : new String[][] {{"22_5", "22.5"}, {"45", "45"}, {"67_5", "67.5"}}) {
                JsonObject theirs = x.model("assets/jta/models/block/black_speed_30_" + c[0] + ".json");
                double plate = Double.NaN;
                for (JsonElement el : theirs.getAsJsonArray("elements")) {
                    JsonObject e = el.getAsJsonObject();
                    if (e.getAsJsonArray("from").get(2).getAsDouble() == e.getAsJsonArray("to").get(2).getAsDouble())
                        plate = e.getAsJsonObject("rotation").get("angle").getAsDouble();
                }
                JsonObject ours = BtaRecipe.rotate("jta:block/black_speed_30", Double.parseDouble(c[1]));
                assertEquals("jta:block/black_speed_30", ours.get("parent").getAsString());
                assertEquals(plate, ours.getAsJsonObject("transform").getAsJsonObject("rotation").get("y").getAsDouble(), 1e-9, c[0]);
                assertEquals("center", ours.getAsJsonObject("transform").get("origin").getAsString());
            }
        }
    }

    /** BTA's roadwork barriers' angled models only re-point at the unturned base: the recipe turns them for real. */
    @Test
    void roadworkBarrierAnglesAreTurned() throws Exception {
        JsonObject r = recipe();
        try (ZipFile bta = jar(r, "bta"); ZipFile legacy = jar(r, "legacy")) {
            BtaRecipe x = open(r, bta, legacy);
            for (String colour : new String[] {"red", "orange", "blue"}) {
                JsonObject m = x.model("assets/jta/models/block/" + colour + "_roadwork_barrier_45.json");
                assertEquals("jta:block/" + colour + "_roadwork_barrier", m.get("parent").getAsString());
                assertEquals(-45.0, m.getAsJsonObject("transform").getAsJsonObject("rotation").get("y").getAsDouble());
            }
        }
    }

    /**
     * What the game's model baker does, for every BTA blockstate (the ones BorderLink registers and BTA's own): every model its
     * blockstate and item use exists, and every face's texture variable resolves to a texture that exists inside the block atlas.
     */
    @Test
    void everyBlockBakesWithoutMissingModelsOrTextures() throws Exception {
        JsonObject r = recipe();
        try (ZipFile bta = jar(r, "bta"); ZipFile legacy = jar(r, "legacy")) {
            BtaRecipe x = open(r, bta, legacy);
            assertTrue(r.getAsJsonObject("blocks").size() > 1300, "BTA ships about 1,370 unregistered blockstates");
            List<String> broken = new ArrayList<>();
            int states = 0;
            for (var en = bta.entries(); en.hasMoreElements(); ) {
                String n = en.nextElement().getName();
                if (!n.matches("assets/jta/blockstates/[a-z0-9_/]+\\.json")) continue;
                states++;
                String name = n.substring("assets/jta/blockstates/".length(), n.length() - 5);
                byte[] raw = x.paths().contains(n) ? x.get(n) : bta.getInputStream(bta.getEntry(n)).readAllBytes();   // the pack's override wins
                Set<String> models = new LinkedHashSet<>();
                collect(JsonParser.parseString(new String(raw)), models);
                models.add("jta:item/" + name);
                for (String m : models) bake(x, bta, m, broken, name);
            }
            assertTrue(states > 1500, "blockstates " + states);
            assertEquals(List.of(), broken.subList(0, Math.min(20, broken.size())), broken.size() + " problems");
            for (String p : x.paths()) {
                assertTrue(p.matches("[a-z0-9/._-]+"), "not a valid resource location (would break the resource reload): " + p);
                assertNotNull(x.get(p), p);
            }
        }
    }

    /**
     * Every state of every block (BTA's own, with the properties the game reports for them, and BorderLink's, with the properties
     * {@link BtaCompletion#property} gives them) gets at least one model, and no condition names a property the block lacks.
     */
    @Test
    void everyStateHasAModel() throws Exception {
        JsonObject r = recipe();
        JsonObject registered = JsonParser.parseString(Files.readString(Path.of("scripts/bta_completion/bta_registered_states.json"))).getAsJsonObject().getAsJsonObject("blocks");
        try (ZipFile bta = jar(r, "bta"); ZipFile legacy = jar(r, "legacy")) {
            BtaRecipe x = open(r, bta, legacy);
            List<String> broken = new ArrayList<>();
            Map<String, Map<String, List<String>>> blocks = new HashMap<>();
            for (var e : registered.entrySet()) blocks.put(e.getKey(), values(e.getValue().getAsJsonObject()));
            for (var e : r.getAsJsonObject("blocks").entrySet()) {
                Map<String, List<String>> props = new HashMap<>();
                for (var p : values(e.getValue().getAsJsonObject().getAsJsonObject("props")).entrySet()) {
                    List<String> v = p.getValue();
                    if (p.getKey().equals("type") && v.containsAll(List.of("bottom", "double", "top"))) {
                        props.put("type", v);
                        props.put("waterlogged", List.of("false", "true"));
                    } else if (List.of("false", "true").containsAll(v)) props.put(p.getKey(), List.of("false", "true"));
                    else if (v.size() > 1) props.put(p.getKey(), v);
                }
                blocks.put(e.getKey(), props);
            }
            for (var b : blocks.entrySet()) {
                String n = "assets/jta/blockstates/" + b.getKey() + ".json";
                byte[] raw = x.paths().contains(n) ? x.get(n) : bta.getEntry(n) == null ? null : bta.getInputStream(bta.getEntry(n)).readAllBytes();
                if (raw == null) {
                    broken.add(b.getKey() + ": no blockstate");
                    continue;
                }
                JsonObject bs = JsonParser.parseString(new String(raw)).getAsJsonObject();
                List<Map<String, String>> states = new ArrayList<>();
                states.add(new HashMap<>());
                for (var p : b.getValue().entrySet()) {
                    List<Map<String, String>> next = new ArrayList<>();
                    for (var st : states) for (String v : p.getValue()) { var c = new HashMap<>(st); c.put(p.getKey(), v); next.add(c); }
                    states = next;
                }
                List<JsonObject> conds = new ArrayList<>();
                if (bs.has("variants")) {
                    for (String key : bs.getAsJsonObject("variants").keySet()) {
                        JsonObject c = new JsonObject();
                        for (String kv : key.split(",")) if (kv.contains("=")) c.addProperty(kv.split("=")[0], kv.split("=")[1]);
                        conds.add(c);
                    }
                } else {
                    for (JsonElement part : bs.getAsJsonArray("multipart"))
                        conds.add(part.getAsJsonObject().has("when") ? part.getAsJsonObject().getAsJsonObject("when") : new JsonObject());
                }
                for (JsonObject c : conds) for (String k : keys(c)) if (!b.getValue().containsKey(k)) broken.add(b.getKey() + ": condition on unknown property " + k);
                for (var st : states) if (conds.stream().noneMatch(c -> holds(c, st))) { broken.add(b.getKey() + ": no model for " + st); break; }
            }
            assertEquals(List.of(), broken.subList(0, Math.min(20, broken.size())), broken.size() + " problems");
        }
    }

    private static Map<String, List<String>> values(JsonObject o) {
        Map<String, List<String>> m = new HashMap<>();
        for (var e : o.entrySet()) { List<String> v = new ArrayList<>(); e.getValue().getAsJsonArray().forEach(x -> v.add(x.getAsString())); m.put(e.getKey(), v); }
        return m;
    }

    private static Set<String> keys(JsonObject c) {
        Set<String> out = new LinkedHashSet<>();
        for (var e : c.entrySet()) {
            if (e.getKey().equals("OR") || e.getKey().equals("AND")) e.getValue().getAsJsonArray().forEach(x -> out.addAll(keys(x.getAsJsonObject())));
            else out.add(e.getKey());
        }
        return out;
    }

    private static boolean holds(JsonObject c, Map<String, String> st) {
        if (c.has("OR")) { for (JsonElement x : c.getAsJsonArray("OR")) if (holds(x.getAsJsonObject(), st)) return true; return false; }
        if (c.has("AND")) { for (JsonElement x : c.getAsJsonArray("AND")) if (!holds(x.getAsJsonObject(), st)) return false; return true; }
        for (var e : c.entrySet()) if (!List.of(e.getValue().getAsString().split("\\|")).contains(st.get(e.getKey()))) return false;
        return true;
    }

    private static void collect(JsonElement e, Set<String> out) {
        if (e.isJsonObject()) {
            for (var kv : e.getAsJsonObject().entrySet()) {
                if (kv.getKey().equals("model")) out.add(kv.getValue().getAsString());
                else collect(kv.getValue(), out);
            }
        } else if (e.isJsonArray()) {
            e.getAsJsonArray().forEach(c -> collect(c, out));
        }
    }

    private static void bake(BtaRecipe x, ZipFile bta, String ref, List<String> broken, String block) {
        List<JsonObject> chain = new ArrayList<>();
        for (String cur = ref; cur != null && cur.startsWith("jta:") && chain.size() < 10; ) {
            JsonObject m = x.model("assets/jta/models/" + cur.substring(4) + ".json");
            if (m == null) {
                broken.add(block + ": no model " + cur);
                return;
            }
            chain.add(m);
            cur = m.has("parent") ? m.get("parent").getAsString() : null;
        }
        Map<String, String> tex = new HashMap<>();
        for (int i = chain.size() - 1; i >= 0; i--)
            if (chain.get(i).has("textures")) chain.get(i).getAsJsonObject("textures").entrySet().forEach(e -> tex.put(e.getKey(), e.getValue().getAsString()));
        JsonObject owner = chain.stream().filter(m -> m.has("elements")).findFirst().orElse(null);
        if (owner == null) return;
        for (JsonElement el : owner.getAsJsonArray("elements")) {
            JsonObject rot = el.getAsJsonObject().getAsJsonObject("rotation");
            if (rot != null && (!rot.has("origin") || !rot.has("axis"))) broken.add(block + ": " + ref + " has an element rotation without an origin or axis (Minecraft rejects the model)");
            JsonObject faces = el.getAsJsonObject().getAsJsonObject("faces");
            if (faces == null) continue;
            for (var f : faces.entrySet()) {
                String v = f.getValue().getAsJsonObject().get("texture").getAsString();
                for (int i = 0; i < 10 && v != null && v.startsWith("#"); i++) v = tex.get(v.substring(1));
                if (v == null) {
                    broken.add(block + ": " + ref + " face texture " + f.getValue().getAsJsonObject().get("texture").getAsString() + " is never set");
                } else if (v.startsWith("jta:")) {
                    String p = v.substring(4);
                    if (!p.startsWith("block/") && !p.startsWith("item/")) broken.add(block + ": " + v + " is outside the block atlas");
                    else if (bta.getEntry("assets/jta/textures/" + p + ".png") == null && !x.paths().contains("assets/jta/textures/" + p + ".png"))
                        broken.add(block + ": no texture " + v);
                }
            }
        }
    }
}
