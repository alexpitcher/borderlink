package io.github.alexpitcher.borderlink.compat.bta;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.ZipFile;

/**
 * Executes {@code data/borderlink/bta_completion.json}'s asset recipe: produces each model or texture British Transport Addon references
 * but does not ship, from the player's own copies of the official BTA jars (the installed mod and the client-only legacy
 * 1.0.0-alpha.7-h3 file the modpack downloads) or from BorderLink's own art. Plain Java (Gson and zip) so it is unit-tested offline.
 */
public final class BtaRecipe {

    private final JsonObject assets;
    private final JsonObject fixes;
    private final Set<String> paths = new java.util.TreeSet<>();
    private final ZipFile bta;
    private final ZipFile legacy;
    private final Function<String, InputStream> own;
    private final Map<String, byte[]> cache = new HashMap<>();

    /** @param legacy may be null (then recipes that need it are skipped); @param own opens BorderLink's own resources by path */
    public BtaRecipe(JsonObject recipe, ZipFile bta, ZipFile legacy, Function<String, InputStream> own) {
        this.assets = recipe.getAsJsonObject("assets");
        this.fixes = recipe.has("fixes") ? recipe.getAsJsonObject("fixes") : new JsonObject();
        paths.addAll(assets.keySet());
        paths.addAll(fixes.keySet());
        this.bta = bta;
        this.legacy = legacy;
        this.own = own;
    }

    /** Every path the pack serves: files BTA lacks, and BTA files it corrects. */
    public Set<String> paths() { return paths; }

    /** The bytes for a recipe path, or null when it cannot be produced (legacy jar absent). */
    public synchronized byte[] get(String path) {
        if (cache.containsKey(path)) return cache.get(path);
        byte[] b = assets.has(path) ? make(path) : read(bta, path);
        if (b == null && !assets.has(path)) b = read(legacy, path);
        if (b != null && fixes.has(path)) b = bytes(patch(parse(b), fixes.getAsJsonObject(path)));
        cache.put(path, b);
        return b;
    }

    private byte[] make(String path) {
        JsonObject r = assets.has(path) ? assets.getAsJsonObject(path) : null;
        if (r == null) return null;
        if (r.has("copy")) return read("legacy".equals(r.get("from").getAsString()) ? legacy : bta, r.get("copy").getAsString());
        if (r.has("own")) {
            try (InputStream in = own.apply(r.get("own").getAsString())) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (r.has("json")) return bytes(r.get("json"));
        if (r.has("lower")) {
            byte[] b = read("legacy".equals(r.get("from").getAsString()) ? legacy : bta, r.get("lower").getAsString());
            if (b == null) return null;
            var m = java.util.regex.Pattern.compile("\"jta:[^\"]*\"").matcher(new String(b, StandardCharsets.UTF_8));
            return m.replaceAll(x -> java.util.regex.Matcher.quoteReplacement(x.group().toLowerCase(java.util.Locale.ROOT))).getBytes(StandardCharsets.UTF_8);
        }
        if (r.has("clone")) {
            JsonObject j = model(r.get("clone").getAsString());
            if (j == null) return null;
            j = j.deepCopy();
            JsonObject swap = r.getAsJsonObject("textures");
            if (j.has("textures")) {
                JsonObject t = j.getAsJsonObject("textures");
                for (String k : Set.copyOf(t.keySet())) {
                    String v = t.get(k).getAsString();
                    if (swap.has(v)) t.addProperty(k, swap.get(v).getAsString());
                }
            }
            return bytes(j);
        }
        if (r.has("rotate")) {
            String base = r.get("rotate").getAsString();   // assets/jta/models/<p>.json
            return bytes(rotate("jta:" + base.substring("assets/jta/models/".length(), base.length() - ".json".length()), r.get("angle").getAsDouble()));
        }
        return null;
    }

    /** A model as the game will see it: from the installed BTA jar, else from the recipe, else from the legacy jar. */
    public JsonObject model(String path) {
        byte[] b = paths.contains(path) ? get(path) : bta.getEntry(path) != null ? read(bta, path) : read(legacy, path);
        return b == null ? null : parse(b);
    }

    private static JsonObject parse(byte[] b) { return JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); }

    /** A correction on top of a model: set texture variables, replace texture values, re-point faces, complete rotations to the axis and origin Minecraft requires (build_recipe.py's patch). */
    static JsonObject patch(JsonObject j, JsonObject f) {
        JsonObject t = j.has("textures") ? j.getAsJsonObject("textures") : new JsonObject();
        if (f.has("retex"))
            for (var e : f.getAsJsonObject("retex").entrySet())
                for (String k : Set.copyOf(t.keySet())) if (t.get(k).getAsString().equals(e.getKey())) t.add(k, e.getValue());
        if (f.has("textures")) f.getAsJsonObject("textures").entrySet().forEach(e -> t.add(e.getKey(), e.getValue()));
        j.add("textures", t);
        if (f.has("rotation") && j.has("elements")) {
            for (JsonElement el : j.getAsJsonArray("elements")) {
                JsonObject rot = el.getAsJsonObject().getAsJsonObject("rotation");
                if (rot == null) continue;
                if (!rot.has("axis")) rot.addProperty("axis", "y");
                if (!rot.has("origin")) {
                    var o = new com.google.gson.JsonArray();
                    o.add(8); o.add(8); o.add(8);
                    rot.add("origin", o);
                }
            }
        }
        if (f.has("faces") && j.has("elements")) {
            JsonObject faces = f.getAsJsonObject("faces");
            for (JsonElement el : j.getAsJsonArray("elements")) {
                JsonObject fs = el.getAsJsonObject().getAsJsonObject("faces");
                if (fs == null) continue;
                for (var fc : fs.entrySet()) {
                    JsonObject face = fc.getValue().getAsJsonObject();
                    if (face.has("texture") && faces.has(face.get("texture").getAsString())) face.add("texture", faces.get(face.get("texture").getAsString()));
                }
            }
        }
        return j;
    }

    /**
     * BTA's angled variants: the base model turned about the vertical axis by {@code -22.5} (_22_5), {@code -45} (_45) or {@code +22.5}
     * (_67_5, whose blockstate adds the remaining quarter turn), the convention BTA's own angled models use. Done with Forge's model root
     * transform, which turns the whole baked model (elements tilted about x or z included) exactly; a per-element turn cannot.
     */
    public static JsonObject rotate(String baseModel, double angle) {
        double delta = switch ((int) Math.round(angle * 10)) {
            case 225 -> -22.5;
            case 450 -> -45;
            case 675 -> 22.5;
            default -> throw new IllegalArgumentException("angle " + angle);
        };
        JsonObject out = new JsonObject();
        out.addProperty("parent", baseModel);
        JsonObject t = new JsonObject(), rot = new JsonObject();
        rot.addProperty("y", delta);
        t.add("rotation", rot);
        t.addProperty("origin", "center");
        out.add("transform", t);
        return out;
    }

    private static byte[] bytes(JsonElement j) { return j.toString().getBytes(StandardCharsets.UTF_8); }

    private static byte[] read(ZipFile z, String path) {
        if (z == null) return null;
        var e = z.getEntry(path);
        if (e == null) return null;
        try (InputStream in = z.getInputStream(e)) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
