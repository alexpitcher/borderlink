package io.github.alexpitcher.borderlink.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** The bundled fictional example countries/lanes. Imported on request (never silently) into the world data. */
public final class ExampleData {

    private static final String BASE = "/data/borderlink_example/borderlink/";
    private static final String NS = "borderlink_example:";
    private static final String[] COUNTRIES = {"aurelia", "borealis"};
    private static final String[] CHECKPOINTS = {"aurelia_to_borealis", "borealis_to_aurelia", "aurelia_citizens_only", "aurelia_accessible"};

    private ExampleData() {}

    public static DefinitionsParser.Result load() {
        try {
            return DefinitionsParser.parse(read("countries/", COUNTRIES), read("checkpoints/", CHECKPOINTS));
        } catch (IOException e) {
            throw new IllegalStateException("bundled example data missing: " + e.getMessage(), e);
        }
    }

    private static Map<String, JsonElement> read(String dir, String[] names) throws IOException {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (String n : names) {
            try (InputStream in = ExampleData.class.getResourceAsStream(BASE + dir + n + ".json")) {
                if (in == null) throw new IOException(BASE + dir + n + ".json");
                out.put(NS + n, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        }
        return out;
    }
}
