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

    /** The reader's screen is small: every status/denial has a short display form, in every language, that fits. */
    @Test
    void everyStatusHasAShortDisplayForm() throws Exception {
        List<String> keys = new ArrayList<>();
        for (DenialReason r : DenialReason.values()) keys.add(r.translationKey());
        for (var f : Status.class.getDeclaredFields()) {
            if (f.getType() == String.class && java.lang.reflect.Modifier.isStatic(f.getModifiers())) keys.add((String) f.get(null));
        }
        for (String code : LANGS) {
            JsonObject l = lang(code);
            for (String k : keys) {
                String shortKey = k.startsWith("borderlink.denial.") ? "borderlink.display.denial." + k.substring("borderlink.denial.".length())
                        : "borderlink.display." + k.substring("borderlink.status.".length());
                assertTrue(l.has(shortKey), code + " lacks display form " + shortKey + " for " + k);
                assertTrue(l.get(shortKey).getAsString().length() <= 24, code + " display form too long for the screen: " + shortKey);
            }
            assertTrue(l.has("borderlink.display.header") && l.has("borderlink.display.denied"), code + " lacks display header strings");
        }
    }

    /** Russian ships the passenger-facing strings only (screens, signs, passport fields); everything else falls back to English. */
    @Test
    void russianCoversEverythingAPassengerSees() throws Exception {
        JsonObject en = lang("en_us"), ru = lang("ru_ru");
        List<String> keys = new ArrayList<>();
        for (DenialReason r : DenialReason.values()) keys.add(r.translationKey());
        for (var f : Status.class.getDeclaredFields()) {
            if (f.getType() == String.class && java.lang.reflect.Modifier.isStatic(f.getModifiers())) keys.add((String) f.get(null));
        }
        for (String k : en.keySet()) {
            if (k.startsWith("borderlink.display.") || k.startsWith("borderlink.overhead.") || k.startsWith("borderlink.pass.f.")
                    || k.equals("borderlink.welcome") || k.equals("borderlink.booth.sign")) keys.add(k);
        }
        for (String k : keys) assertTrue(ru.has(k), "ru_ru lacks " + k);
        for (String k : ru.keySet()) {
            assertTrue(en.has(k), "ru_ru has a key en_us does not: " + k);
            assertEquals(placeholders(en.get(k).getAsString()), placeholders(ru.get(k).getAsString()), "ru_ru placeholder count differs for " + k);
            String v = ru.get(k).getAsString();
            if (k.startsWith("borderlink.display.") && !k.startsWith("borderlink.display.kiosk_")) assertTrue(v.length() <= 24, "ru_ru display form too long: " + k);
            if (k.startsWith("borderlink.overhead.") && !k.contains(".category.")) assertTrue(v.length() <= 10 && v.split(" ").length <= 2, "ru_ru overhead word too long: " + k);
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
