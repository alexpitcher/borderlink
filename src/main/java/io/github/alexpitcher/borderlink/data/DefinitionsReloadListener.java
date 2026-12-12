package io.github.alexpitcher.borderlink.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import io.github.alexpitcher.borderlink.runtime.BorderLinkRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.Map;

/** Loads countries and checkpoints from datapacks on world load and on every {@code /reload}. */
public final class DefinitionsReloadListener extends SimplePreparableReloadListener<DefinitionsReloadListener.Raw> {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String COUNTRIES = "borderlink/countries";
    private static final String CHECKPOINTS = "borderlink/checkpoints";

    public record Raw(Map<String, JsonElement> countries, Map<String, JsonElement> checkpoints, Map<String, String> readErrors) {}

    @Override
    protected Raw prepare(ResourceManager rm, ProfilerFiller profiler) {
        Map<String, String> errors = new LinkedHashMap<>();
        return new Raw(read(rm, COUNTRIES, errors), read(rm, CHECKPOINTS, errors), errors);
    }

    private static Map<String, JsonElement> read(ResourceManager rm, String folder, Map<String, String> errors) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : rm.listResources(folder, rl -> rl.getPath().endsWith(".json")).entrySet()) {
            ResourceLocation rl = e.getKey();
            String path = rl.getPath().substring(folder.length() + 1, rl.getPath().length() - ".json".length());
            String id = rl.getNamespace() + ":" + path;
            try (Reader r = e.getValue().openAsReader()) {
                out.put(id, JsonParser.parseReader(r));
            } catch (Exception ex) {
                errors.put(folder + "/" + id, "not valid JSON: " + ex.getMessage());
            }
        }
        return out;
    }

    @Override
    protected void apply(Raw raw, ResourceManager rm, ProfilerFiller profiler) {
        DefinitionsParser.Result r = DefinitionsParser.parse(raw.countries(), raw.checkpoints());
        raw.readErrors().forEach((k, v) -> LOGGER.error("[BorderLink] {}: {}", k, v));
        r.errors().forEach(m -> LOGGER.error("[BorderLink] {}", m));
        r.warnings().forEach(m -> LOGGER.warn("[BorderLink] {}", m));
        BorderLinkRuntime.setDefinitions(r.definitions());
        LOGGER.info("[BorderLink] definitions loaded: {} countries, {} checkpoints ({} errors, {} warnings)",
                r.definitions().countries().size(), r.definitions().checkpoints().size(),
                r.errors().size() + raw.readErrors().size(), r.warnings().size());
    }
}
