package io.github.alexpitcher.borderlink.client.gbr;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.pack.FleetPackActivation;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Ensures pinned third-party GBR/UK train packs (including {@code pack_format != 15} zips such as
 * {@code mtr4_great_british_railways_387_pack_hotfix.zip}) are offered once on existing client instances without overwriting
 * unrelated {@code options.txt} preferences (#80).
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GbrFleetActivation {

    private static final Gson GSON = new Gson();
    private static final String LEDGER_FILE = "borderlink-gbr-packs.json";

    private GbrFleetActivation() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;
        Path ledger = FMLPaths.CONFIGDIR.get().resolve(LEDGER_FILE);
        try {
            Map<String, Integer> formats = scanManagedPacks(mc.getResourcePackDirectory());
            if (formats.isEmpty()) return;
            FleetPackActivation.Result r = FleetPackActivation.apply(
                    mc.options.resourcePacks,
                    mc.options.incompatibleResourcePacks,
                    formats,
                    readOffered(ledger)
            );
            if (!r.changed()) return;
            // Count what this pass changed, not the whole list: options.txt may already hold other incompatible entries (#254).
            long addedIncompatible = r.incompatible().stream().filter(e -> !mc.options.incompatibleResourcePacks.contains(e)).count();
            mc.options.resourcePacks.clear();
            mc.options.resourcePacks.addAll(r.selected());
            mc.options.incompatibleResourcePacks.clear();
            mc.options.incompatibleResourcePacks.addAll(r.incompatible());
            mc.options.save();
            writeOffered(ledger, r.offered());
            Init.LOGGER.info("[BorderLink] Activated GBR rolling-stock packs (selected={}, incompatibleListSize={}, addedIncompatible={})",
                    r.selected().size(), r.incompatible().size(), addedIncompatible);
        } catch (IOException | RuntimeException e) {
            Init.LOGGER.warn("[BorderLink] Could not update GBR rolling-stock pack selection", e);
        }
    }

    static Map<String, Integer> scanManagedPacks(Path resourcePackDir) throws IOException {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!Files.isDirectory(resourcePackDir)) return out;
        try (Stream<Path> s = Files.list(resourcePackDir)) {
            for (Path p : s.sorted().toList()) {
                if (!Files.isRegularFile(p)) continue;
                String name = p.getFileName().toString();
                // The general PackMigration hook owns BorderLink's own versioned packs.
                if (FleetPackActivation.keyOf(name) == null || name.startsWith(FleetPackActivation.OWN_GBR_PREFIX)) continue;
                out.put(name, readPackFormat(p));
            }
        }
        return out;
    }

    static int readPackFormat(Path zipPath) {
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            ZipEntry mcmeta = zf.getEntry("pack.mcmeta");
            if (mcmeta == null) return FleetPackActivation.MC_1_20_1_PACK_FORMAT;
            try (Reader r = new InputStreamReader(zf.getInputStream(mcmeta), StandardCharsets.UTF_8)) {
                JsonObject root = GSON.fromJson(r, JsonObject.class);
                if (root != null && root.has("pack") && root.getAsJsonObject("pack").has("pack_format")) {
                    return root.getAsJsonObject("pack").get("pack_format").getAsInt();
                }
            }
        } catch (IOException | RuntimeException e) {
            Init.LOGGER.warn("[BorderLink] Could not read pack.mcmeta from {}", zipPath.getFileName(), e);
        }
        return FleetPackActivation.MC_1_20_1_PACK_FORMAT;
    }

    private static Set<String> readOffered(Path file) {
        Set<String> out = new LinkedHashSet<>();
        if (!Files.isRegularFile(file)) return out;
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject o = GSON.fromJson(in, JsonObject.class);
            if (o != null && o.has("offered")) {
                o.getAsJsonArray("offered").forEach(e -> out.add(e.getAsString()));
            }
        } catch (IOException | RuntimeException e) {
            Init.LOGGER.warn("[BorderLink] Ignoring unreadable {}", file, e);
        }
        return out;
    }

    private static void writeOffered(Path file, Set<String> offered) throws IOException {
        Files.createDirectories(file.getParent());
        JsonArray arr = new JsonArray();
        offered.forEach(arr::add);
        JsonObject o = new JsonObject();
        o.add("offered", arr);
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(o, w);
        }
    }
}
