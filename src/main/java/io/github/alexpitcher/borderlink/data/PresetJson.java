package io.github.alexpitcher.borderlink.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parses the datapack preset files {@code data/<ns>/borderlink/presets/<name>.json} into a catalog layer. Same country
 * schema as everywhere else (see {@link DefinitionsParser}); a file that only contains {@code {"disabled": true}} hides the
 * preset of that id. One bad file never blocks the others; every problem names the file.
 */
public final class PresetJson {

    public record Parsed(List<CountryPreset> presets, Set<String> disabled, List<String> errors, List<String> warnings) {}

    private PresetJson() {}

    /** @param files map of {@code <ns>:<name>} to the parsed JSON of that file */
    public static Parsed parse(Map<String, JsonElement> files, String source) {
        List<CountryPreset> presets = new ArrayList<>();
        Set<String> disabled = new LinkedHashSet<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (var e : files.entrySet()) {
            String id = e.getKey();
            try {
                JsonElement el = e.getValue();
                if (el.isJsonObject() && isDisableMarker(el.getAsJsonObject())) {
                    disabled.add(id);
                    continue;
                }
                presets.add(new CountryPreset(DefinitionsParser.country(id, el, warnings), source));
            } catch (RuntimeException ex) {
                errors.add("presets/" + id + ": " + ex.getMessage());
            }
        }
        return new Parsed(presets, disabled, errors, warnings);
    }

    /** {@code {"disabled": true}} with at most a {@code schema} next to it. */
    private static boolean isDisableMarker(JsonObject o) {
        if (!o.has("disabled") || !o.get("disabled").isJsonPrimitive() || !o.get("disabled").getAsJsonPrimitive().isBoolean()) return false;
        if (!o.get("disabled").getAsBoolean()) return false;
        for (String k : o.keySet()) if (!k.equals("disabled") && !k.equals("schema")) return false;
        return true;
    }

    /** Fold a parsed datapack layer into a catalog builder. */
    public static void into(PresetCatalog.Builder b, Parsed p) {
        p.presets().forEach(b::datapack);
        p.disabled().forEach(b::disable);
        p.errors().forEach(m -> b.problem("error: " + m));
        p.warnings().forEach(m -> b.problem("warning: " + m));
    }
}
