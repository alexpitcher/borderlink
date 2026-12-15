package io.github.alexpitcher.borderlink.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns datapack JSON into validated {@link Definitions}. Deliberately hand-written instead of codec-based: a server
 * owner editing a file needs "countries/aurelia.json: passport.validity_days must be >= 1", not a codec stack trace.
 * One bad file never prevents the others from loading; every problem is reported with the file id and field.
 *
 * <p>Files:
 * <pre>
 * data/&lt;ns&gt;/borderlink/countries/&lt;name&gt;.json
 * data/&lt;ns&gt;/borderlink/checkpoints/&lt;name&gt;.json
 * </pre>
 * The id of a definition is {@code &lt;ns&gt;:&lt;name&gt;}. See docs/admin-guide.md for the full schema.
 */
public final class DefinitionsParser {

    public static final int SCHEMA = 1;
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public record Result(Definitions definitions, List<String> errors, List<String> warnings) {}

    private DefinitionsParser() {}

    public static Result parse(Map<String, JsonElement> countryJson, Map<String, JsonElement> checkpointJson) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Map<String, Country> countries = new LinkedHashMap<>();
        Map<String, Checkpoint> checkpoints = new LinkedHashMap<>();

        for (var e : countryJson.entrySet()) {
            try {
                countries.put(e.getKey(), country(e.getKey(), e.getValue(), warnings));
            } catch (RuntimeException ex) {
                errors.add("countries/" + e.getKey() + ": " + ex.getMessage());
            }
        }
        for (var e : checkpointJson.entrySet()) {
            try {
                checkpoints.put(e.getKey(), checkpoint(e.getKey(), e.getValue(), warnings));
            } catch (RuntimeException ex) {
                errors.add("checkpoints/" + e.getKey() + ": " + ex.getMessage());
            }
        }

        // Cross-references: a checkpoint to a missing country is dropped (it could never decide anything).
        checkpoints.entrySet().removeIf(en -> {
            Checkpoint c = en.getValue();
            for (String ref : new String[] {c.fromCountryId(), c.toCountryId()}) {
                if (!countries.containsKey(ref)) {
                    errors.add("checkpoints/" + en.getKey() + ": references unknown country '" + ref + "'");
                    return true;
                }
            }
            for (String n : c.eligibleNationalities()) {
                if (!countries.containsKey(n)) {
                    warnings.add("checkpoints/" + en.getKey() + ": eligible_nationalities lists unknown country '" + n + "' (nobody can match it)");
                }
            }
            return false;
        });
        for (Country c : countries.values()) {
            for (String n : c.entry().visaFreeFrom()) {
                if (!countries.containsKey(n)) {
                    warnings.add("countries/" + c.id() + ": entry.visa_free_from lists unknown country '" + n + "'");
                }
            }
        }
        return new Result(new Definitions(countries, checkpoints), errors, warnings);
    }

    // ------------------------------------------------------------------ countries

    static Country country(String id, JsonElement el, List<String> warnings) {
        JsonObject o = object(el, "root");
        checkSchema(o);
        warnUnknown(o, Set.of("schema", "display_name", "demonym", "code", "passport", "entry", "colour", "languages", "flag"), "countries/" + id, warnings);
        String name = string(o, "display_name", null);
        String demonym = string(o, "demonym", name);
        String code = string(o, "code", null).toUpperCase(Locale.ROOT);

        JsonObject passport = o.has("passport") ? object(o.get("passport"), "passport") : new JsonObject();
        warnUnknown(passport, Set.of("validity_days", "self_service", "cover_colour", "header", "title", "word", "emblem", "biometric"), "countries/" + id + " passport", warnings);
        int validity = integer(passport, "validity_days", 30, 1, 36_500, "passport.validity_days");
        boolean selfService = bool(passport, "self_service", true);
        int coverColour = passport.has("cover_colour") ? colour(passport.get("cover_colour"), "passport.cover_colour") : io.github.alexpitcher.borderlink.core.model.PassportDesign.INHERIT_COLOUR;
        String coverHeader = string(passport, "header", "");
        String coverTitle = string(passport, "title", "");
        String coverWord = string(passport, "word", "");
        String embRaw = string(passport, "emblem", "flag").toUpperCase(Locale.ROOT);
        io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem emblem;
        try {
            emblem = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.valueOf(embRaw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("passport.emblem must be one of flag, crest, soviet, harp (got '" + embRaw.toLowerCase(Locale.ROOT) + "')");
        }
        boolean biometric = bool(passport, "biometric", false);
        var design = new io.github.alexpitcher.borderlink.core.model.PassportDesign(coverColour, coverHeader, coverTitle, coverWord, emblem, biometric);

        EntryPolicy entry = EntryPolicy.open();
        if (o.has("entry")) {
            JsonObject e = object(o.get("entry"), "entry");
            warnUnknown(e, Set.of("mode", "visa_free_from", "allow_own_nationals", "min_validity_days"), "countries/" + id + " entry", warnings);
            EntryPolicy.Mode mode;
            String m = string(e, "mode", "open").toLowerCase(Locale.ROOT);
            try {
                mode = EntryPolicy.Mode.valueOf(m.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("entry.mode must be one of open, nationals_only, agreements (got '" + m + "')");
            }
            Set<String> free = ids(e, "visa_free_from", "entry.visa_free_from");
            entry = new EntryPolicy(mode, free, bool(e, "allow_own_nationals", true),
                    integer(e, "min_validity_days", 0, 0, 36_500, "entry.min_validity_days"));
        }
        int colour = o.has("colour") ? colour(o.get("colour"), "colour") : Country.defaultColour(code);
        List<String> languages = o.has("languages") ? stringList(o.get("languages"), "languages") : List.of("en");
        Flag flag = o.has("flag") ? flag(o.get("flag")) : Flag.solid(colour);
        return new Country(id, name, demonym, code, validity, selfService, entry, colour, languages, flag, design);
    }

    /** {@code "#RRGGBB"} (case-insensitive). */
    static int colour(JsonElement e, String path) {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString() || !e.getAsString().matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(path + " must be a colour like \"#0055A4\"");
        }
        return Integer.parseInt(e.getAsString().substring(1), 16);
    }

    private static List<String> stringList(JsonElement e, String path) {
        if (!e.isJsonArray() || e.getAsJsonArray().isEmpty()) throw new IllegalArgumentException(path + " must be a non-empty array of strings");
        List<String> out = new ArrayList<>();
        for (JsonElement x : e.getAsJsonArray()) {
            if (!(x instanceof JsonPrimitive p) || !p.isString()) throw new IllegalArgumentException(path + " must contain only strings");
            out.add(p.getAsString());
        }
        return out;
    }

    private static Flag flag(JsonElement el) {
        JsonObject f = object(el, "flag");
        String pat = string(f, "pattern", "horizontal").toUpperCase(Locale.ROOT);
        Flag.Pattern pattern;
        try {
            pattern = Flag.Pattern.valueOf(pat);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("flag.pattern must be one of horizontal, vertical, cross, union, canton (got '" + pat.toLowerCase(Locale.ROOT) + "')");
        }
        if (!f.has("colours") || !f.get("colours").isJsonArray()) throw new IllegalArgumentException("flag.colours must be an array of colours");
        List<Integer> colours = new ArrayList<>();
        for (JsonElement c : f.getAsJsonArray("colours")) colours.add(colour(c, "flag.colours"));
        return new Flag(pattern, colours);
    }

    // ------------------------------------------------------------------ checkpoints

    static Checkpoint checkpoint(String id, JsonElement el, List<String> warnings) {
        JsonObject o = object(el, "root");
        checkSchema(o);
        warnUnknown(o, Set.of("schema", "display_name", "from", "to", "authority", "eligible_nationalities", "accessible"), "checkpoints/" + id, warnings);
        String from = string(o, "from", null);
        String to = string(o, "to", null);
        requireId(from, "from");
        requireId(to, "to");
        String authority = string(o, "authority", to);   // default: the destination runs entry control
        requireId(authority, "authority");
        return new Checkpoint(id, string(o, "display_name", id), from, to, authority,
                ids(o, "eligible_nationalities", "eligible_nationalities"), bool(o, "accessible", false));
    }

    // ------------------------------------------------------------------ helpers

    private static void checkSchema(JsonObject o) {
        if (o.has("schema")) {
            int v = integer(o, "schema", SCHEMA, 1, Integer.MAX_VALUE, "schema");
            if (v > SCHEMA) throw new IllegalArgumentException("schema " + v + " is newer than this BorderLink supports (" + SCHEMA + ")");
        }
    }

    private static JsonObject object(JsonElement el, String what) {
        if (el == null || !el.isJsonObject()) throw new IllegalArgumentException(what + " must be a JSON object");
        return el.getAsJsonObject();
    }

    private static String string(JsonObject o, String key, String dflt) {
        if (!o.has(key)) {
            if (dflt == null) throw new IllegalArgumentException("missing required field '" + key + "'");
            return dflt;
        }
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString() || e.getAsString().isBlank()) {
            throw new IllegalArgumentException("'" + key + "' must be a non-empty string");
        }
        return e.getAsString();
    }

    private static boolean bool(JsonObject o, String key, boolean dflt) {
        if (!o.has(key)) return dflt;
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("'" + key + "' must be true or false");
        return e.getAsBoolean();
    }

    private static int integer(JsonObject o, String key, int dflt, int min, int max, String path) {
        if (!o.has(key)) return dflt;
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(path + " must be a whole number");
        double d = e.getAsDouble();
        if (d != Math.rint(d)) throw new IllegalArgumentException(path + " must be a whole number");
        if (d < min || d > max) throw new IllegalArgumentException(path + " must be between " + min + " and " + max + " (got " + (long) d + ")");
        return (int) d;
    }

    private static Set<String> ids(JsonObject o, String key, String path) {
        Set<String> out = new LinkedHashSet<>();
        if (!o.has(key)) return out;
        JsonElement e = o.get(key);
        if (!e.isJsonArray()) throw new IllegalArgumentException(path + " must be an array of country ids");
        JsonArray a = e.getAsJsonArray();
        for (JsonElement x : a) {
            if (!(x instanceof JsonPrimitive p) || !p.isString()) throw new IllegalArgumentException(path + " must contain only strings");
            requireId(p.getAsString(), path);
            out.add(p.getAsString());
        }
        return out;
    }

    private static void requireId(String s, String path) {
        if (!ID.matcher(s).matches()) throw new IllegalArgumentException(path + " must be a namespaced id like 'namespace:name' (got '" + s + "')");
    }

    private static void warnUnknown(JsonObject o, Set<String> known, String where, List<String> warnings) {
        for (String k : o.keySet()) {
            if (!known.contains(k)) warnings.add(where + ": unknown field '" + k + "' ignored (typo?)");
        }
    }
}
