package io.github.alexpitcher.borderlink.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How a country presents itself on the equipment it governs: the name, short code, colour accent, flag, and the languages
 * its screens use, first language first. Derived from the {@link Country}; equipment copies it so a screen can draw it
 * without knowing anything else about the world.
 */
public record Look(String name, String code, int colour, List<String> languages, Flag flag) {

    public Look {
        languages = List.copyOf(languages);
        if (languages.isEmpty()) languages = List.of("en");
    }

    public static Look of(Country c) {
        return new Look(c.displayName(), c.code(), c.colour(), c.languages(), c.flag());
    }

    /**
     * The terminal language-file codes ({@code fr_fr}) for this country's languages ({@code fr}). Minecraft's own
     * language files use language_REGION; for the three bundled languages that is fixed, and for any other language code
     * {@code xx} the file {@code xx_xx.json} is looked up (a resource pack or addon supplies it). English is always the last
     * resort of the text lookup, so a missing translation shows English rather than nothing.
     */
    public List<String> terminalLanguages() {
        List<String> out = new ArrayList<>();
        for (String l : languages) {
            String code = switch (l.toLowerCase(Locale.ROOT)) {
                case "en" -> "en_us";
                case "fr" -> "fr_fr";
                case "de" -> "de_de";
                default -> l.toLowerCase(Locale.ROOT) + "_" + l.toLowerCase(Locale.ROOT);
            };
            if (!out.contains(code)) out.add(code);
        }
        return out;
    }
}
