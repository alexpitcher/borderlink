package io.github.alexpitcher.borderlink.client.pack;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.pack.OwnPackSelection;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Turns BorderLink's own resource packs on for instances that predate them. The modpack's options.txt only seeds a new
 * instance, so on an upgrade the packs sit unselected in the resourcepacks folder. Runs once per pack: after it has been
 * offered, switching it off in the Resource Packs screen is respected. Fires during mod loading, before Minecraft reads the
 * selected packs from {@code options.resourcePacks}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PackMigration {
    private static final Gson GSON = new Gson();

    private PackMigration() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;
        Path ledger = FMLPaths.CONFIGDIR.get().resolve("borderlink-packs.json");
        try {
            List<String> files = new ArrayList<>();
            Path dir = mc.getResourcePackDirectory();
            if (Files.isDirectory(dir)) {
                try (Stream<Path> s = Files.list(dir)) {
                    s.map(p -> p.getFileName().toString()).sorted().forEach(files::add);
                }
            }
            OwnPackSelection.Result r = OwnPackSelection.apply(mc.options.resourcePacks, files, readOffered(ledger));
            if (!r.changed()) return;
            mc.options.resourcePacks.clear();
            mc.options.resourcePacks.addAll(r.selected());
            mc.options.save();
            writeOffered(ledger, r.offered());
            Init.LOGGER.info("BorderLink resource packs selected: {}", r.selected());
        } catch (IOException | RuntimeException e) {
            Init.LOGGER.warn("BorderLink could not update the selected resource packs", e);
        }
    }

    private static Set<String> readOffered(Path file) {
        Set<String> out = new LinkedHashSet<>();
        if (!Files.isRegularFile(file)) return out;
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject o = GSON.fromJson(in, JsonObject.class);
            if (o != null && o.has("offered")) o.getAsJsonArray("offered").forEach(e -> out.add(e.getAsString()));
        } catch (IOException | RuntimeException e) {
            Init.LOGGER.warn("BorderLink ignoring unreadable {}", file, e);
        }
        return out;
    }

    private static void writeOffered(Path file, Set<String> offered) throws IOException {
        JsonArray arr = new JsonArray();
        offered.forEach(arr::add);
        JsonObject o = new JsonObject();
        o.add("offered", arr);
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(o, w);
        }
    }
}
