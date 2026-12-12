package io.github.alexpitcher.borderlink;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.gate.Status;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every status/denial key the core can emit is translated, identically shaped, in every shipped language. */
class LangCompletenessTest {

    private static final List<String> LANGS = List.of("en_us", "fr_fr", "de_de");

    private static JsonObject lang(String code) throws IOException {
        try (var in = LangCompletenessTest.class.getResourceAsStream("/assets/borderlink/lang/" + code + ".json")) {
            assertTrue(in != null, "missing lang file " + code);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static int placeholders(String s) {
        Matcher m = Pattern.compile("%s").matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    @Test
    void coreKeysAreTranslatedEverywhere() throws Exception {
        List<String> keys = new ArrayList<>();
        for (DenialReason r : DenialReason.values()) keys.add(r.translationKey());
        for (var f : Status.class.getDeclaredFields()) {
            if (f.getType() == String.class && java.lang.reflect.Modifier.isStatic(f.getModifiers())) keys.add((String) f.get(null));
        }
        for (String code : LANGS) {
            JsonObject l = lang(code);
            for (String k : keys) assertTrue(l.has(k), code + " lacks " + k);
        }
    }

    @Test
    void languagesHaveIdenticalKeysAndPlaceholders() throws Exception {
        JsonObject en = lang("en_us");
        Set<String> enKeys = new TreeSet<>(en.keySet());
        for (String code : LANGS) {
            JsonObject l = lang(code);
            assertEquals(enKeys, new TreeSet<>(l.keySet()), code + " keys differ from en_us");
            for (String k : enKeys) {
                assertEquals(placeholders(en.get(k).getAsString()), placeholders(l.get(k).getAsString()), code + " placeholder count differs for " + k);
            }
        }
    }
}
