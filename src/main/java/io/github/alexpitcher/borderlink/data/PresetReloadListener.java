package io.github.alexpitcher.borderlink.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.api.event.RegisterCountryPresetsEvent;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.common.MinecraftForge;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rebuilds the preset catalog on server start and on every {@code /reload}: addon registrations first, then the datapack
 * layer ({@code data/<ns>/borderlink/presets/*.json}) on top. All merge rules live in the pure {@link PresetCatalog}.
 */
public final class PresetReloadListener extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "borderlink/presets";

    public PresetReloadListener() {
        super(new Gson(), DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        PresetCatalog.Builder builder = PresetCatalog.builder();

        RegisterCountryPresetsEvent event = new RegisterCountryPresetsEvent();
        try {
            MinecraftForge.EVENT_BUS.post(event);
        } catch (RuntimeException e) { // a broken addon must not stop the datapack presets from loading
            builder.problem("error: a RegisterCountryPresetsEvent listener failed: " + e);
        }
        event.registered().forEach(builder::addon);

        Map<String, JsonElement> byId = new LinkedHashMap<>();
        files.forEach((loc, json) -> byId.put(loc.toString(), json));
        PresetJson.into(builder, PresetJson.parse(byId, "datapack"));

        PresetCatalog catalog = builder.build();
        catalog.problems().forEach(p -> Init.LOGGER.warn("[BorderLink] presets: {}", p));
        Init.LOGGER.info("[BorderLink] {} country presets available", catalog.all().size());
        BorderLinkServices.setPresets(catalog);
    }
}
