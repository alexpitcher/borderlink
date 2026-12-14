package io.github.alexpitcher.borderlink;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** sounds.json, the registered sound events, the shipped .ogg files and the subtitles all name the same sounds. */
class SoundAssetsTest {

    private static final Path ROOT = Path.of("src/main/resources/assets/borderlink");

    private static JsonObject json(Path p) throws IOException {
        try (var in = new InputStreamReader(Files.newInputStream(p), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    @Test
    void everySoundIsRegisteredShippedAndSubtitled() throws IOException {
        JsonObject sounds = json(ROOT.resolve("sounds.json"));
        Set<String> declared = new TreeSet<>(sounds.keySet());

        Set<String> files = new TreeSet<>();
        try (Stream<Path> s = Files.list(ROOT.resolve("sounds"))) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".ogg")).forEach(n -> files.add(n.substring(0, n.length() - 4)));
        }
        assertEquals(files, declared, "sounds.json entries and sounds/*.ogg differ");

        Set<String> registered = new TreeSet<>();
        Matcher m = Pattern.compile("sound\\(\"([a-z_]+)\"\\)").matcher(Files.readString(Path.of("src/main/java/io/github/alexpitcher/borderlink/BorderLinkSounds.java")));
        while (m.find()) registered.add(m.group(1));
        assertEquals(registered, declared, "BorderLinkSounds and sounds.json differ");

        for (Map.Entry<String, JsonElement> e : sounds.entrySet()) {
            String subtitle = e.getValue().getAsJsonObject().get("subtitle").getAsString();
            for (String lang : List.of("en_us", "fr_fr", "de_de")) {
                assertTrue(json(ROOT.resolve("lang/" + lang + ".json")).has(subtitle), lang + " lacks subtitle " + subtitle);
            }
        }
    }
}
