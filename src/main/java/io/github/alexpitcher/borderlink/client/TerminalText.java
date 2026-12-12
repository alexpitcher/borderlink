package io.github.alexpitcher.borderlink.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.Init;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks up terminal text in a <em>specific</em> language, independent of the player's own language setting, so a
 * French-first, English-second sign reads the same for everyone. Reads {@code assets/borderlink/lang/<code>.json}
 * from the resource manager (so resource packs can add or override languages) and reloads with resource packs.
 * Unknown keys fall back to en_us, then to the key itself, so a missing translation is visible rather than blank.
 */
public final class TerminalText implements ResourceManagerReloadListener {

    public static final TerminalText INSTANCE = new TerminalText();
    private static final String FALLBACK = "en_us";

    private volatile Map<String, Map<String, String>> languages = Map.of();
    private volatile ResourceManager manager;

    private TerminalText() {}

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        this.manager = manager;
        Map<String, Map<String, String>> loaded = new java.util.concurrent.ConcurrentHashMap<>();
        // readAllResources merges every pack that provides the file, so add-on packs can extend a language.
        for (String code : List.of("en_us", "fr_fr", "de_de")) {
            loaded.put(code, load(manager, code));
        }
        languages = loaded;
    }

    private Map<String, String> load(ResourceManager manager, String code) {
        Map<String, String> out = new HashMap<>();
        ResourceLocation id = new ResourceLocation(Init.MOD_ID, "lang/" + code + ".json");
        for (var res : manager.getResourceStack(id)) { // lowest priority first, so later packs override
            try (var in = new InputStreamReader(res.open(), StandardCharsets.UTF_8)) {
                JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
                for (var e : o.entrySet()) {
                    JsonElement v = e.getValue();
                    if (v.isJsonPrimitive()) out.put(e.getKey(), v.getAsString());
                }
            } catch (IOException | RuntimeException e) {
                Init.LOGGER.warn("[BorderLink] ignoring unreadable language file {} from {}: {}", id, res.sourcePackId(), e.toString());
            }
        }
        return out;
    }

    /** Text for {@code key} in {@code code}, with {@code %s} filled from {@code args}. Never throws. */
    public String translate(String code, String key, List<String> args) {
        String raw = lookup(code, key);
        if (raw == null) raw = lookup(FALLBACK, key);
        if (raw == null) return key;
        try {
            return String.format(raw, args.toArray());
        } catch (RuntimeException badFormat) {
            return raw;
        }
    }

    private String lookup(String code, String key) {
        Map<String, String> l = languages.get(code);
        if (l == null && manager != null && languages instanceof java.util.concurrent.ConcurrentHashMap<String, Map<String, String>> live
                && code.matches("[a-z]{2,3}_[a-z]{2,3}")) {
            // A country may use a language beyond the three bundled ones: load its file once, on first use (a resource pack supplies it).
            l = live.computeIfAbsent(code, c -> load(manager, c));
        }
        return l == null ? null : l.get(key);
    }
}
