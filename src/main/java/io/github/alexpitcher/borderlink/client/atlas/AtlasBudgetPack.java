package io.github.alexpitcher.borderlink.client.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.atlas.AtlasBudget;
import io.github.alexpitcher.borderlink.core.atlas.AtlasBudget.Plan;
import io.github.alexpitcher.borderlink.core.atlas.AtlasBudget.Sprite;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the blocks atlas inside the GPU's maximum texture size however much content the pack grows to hold.
 *
 * <p>Minecraft puts every PNG under textures/block and textures/item in the blocks atlas whether or not anything uses it, and when the
 * sprites do not fit it throws StitcherException and reloads with no resource packs at all (and saves that list). This always-on built-in
 * pack measures the atlas at each resource reload from the packs being loaded: the sprite sizes, and the textures that models, particle
 * files and atlas singles name. If the atlas is over a share of {@code maxTextureSize^2} (default 88%, {@code -Dborderlink.atlas.budget=0.88},
 * zero turns it off) it serves an {@code atlases/blocks.json} filtering out the largest <em>unreferenced</em> sprites, just enough to get
 * under. On a GPU with a larger limit, or while it fits, it serves nothing and changes nothing. A sprite something names is never filtered.
 * If it still does not fit it logs the largest sprites that are in use, which is the list to act on.
 *
 * <p>A filter only keeps a sprite out of the atlas; the PNG still exists for anything that binds it as its own texture. Code that asks the
 * block atlas for a sprite by name, which a scan cannot see, would show a missing texture.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AtlasBudgetPack implements PackResources {

    public static final String ID = "borderlink_atlas_budget";
    private static final ResourceLocation ATLAS = new ResourceLocation("minecraft", "atlases/blocks.json");
    private static final int MIN_SIDE = 128;
    private static final double DEFAULT_BUDGET = 0.88;
    /** How far past the target the atlas may stay before this warns: it stitched at 87.2% and 87.8% of a 16384 limit and failed at 99.0%. */
    private static final double WARN_MARGIN = 0.05;

    private final int limitAtOpen = gpuLimit();
    private boolean computed;
    private byte[] filter;

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.CLIENT_RESOURCES) return;
        e.addRepositorySource(add -> {
            Pack pack = Pack.readMetaAndCreate(ID, Component.literal("BorderLink: atlas budget"), true, id -> new AtlasBudgetPack(),
                    PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) add.accept(pack);
        });
    }

    private static int gpuLimit() {
        try {
            return RenderSystem.maxSupportedTextureSize();
        } catch (Throwable t) {
            return -1; // no GL context yet (the registration-time open); asked again on first use
        }
    }

    private static double budget() {
        try {
            return Double.parseDouble(System.getProperty("borderlink.atlas.budget", String.valueOf(DEFAULT_BUDGET)));
        } catch (NumberFormatException e) {
            return DEFAULT_BUDGET;
        }
    }

    private synchronized byte[] filter() {
        if (!computed) {
            computed = true;
            try {
                filter = compute();
            } catch (Throwable t) {
                Init.LOGGER.warn("BorderLink atlas budget: could not measure the blocks atlas, leaving it as it is", t);
            }
        }
        return filter;
    }

    private byte[] compute() throws Exception {
        double budget = budget();
        if (budget <= 0) return null;
        int limit = limitAtOpen > 0 ? limitAtOpen : gpuLimit();
        if (limit <= 0) return null;
        long t0 = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        int mip = mc.options.mipmapLevels().get();
        List<PackResources> opened = new ArrayList<>();
        try {
            for (Pack p : mc.getResourcePackRepository().getSelectedPacks()) {
                if (!ID.equals(p.getId())) opened.add(p.open());
            }
            Map<String, int[]> sizes = new HashMap<>();
            Set<String> refs = new HashSet<>();
            List<String[]> dirs = directories(opened, refs);
            scanSprites(opened, dirs, sizes);
            List<Sprite> sprites = new ArrayList<>();
            sizes.forEach((id, s) -> sprites.add(new Sprite(id, s[0], s[1])));
            String of = limit + "x" + limit;
            Plan quick = AtlasBudget.plan(sprites, refs, limit, 0, MIN_SIDE, mip);
            if (quick.totalArea() <= budget * quick.capacity()) {
                // within budget: the (slower) scan of every model for the textures they name is not needed
                Init.LOGGER.info("BorderLink atlas budget: {} sprites fill {}% of {}; nothing to trim ({} ms)", sprites.size(), pct(quick.shareBefore()), of,
                        (System.nanoTime() - t0) / 1_000_000);
                return null;
            }
            scanReferences(opened, refs);
            Plan plan = AtlasBudget.plan(sprites, refs, limit, budget, MIN_SIDE, mip);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            if (plan.share() > budget + WARN_MARGIN) {
                warnStillOver(plan, of, budget, ms);
            } else if (plan.trimmed().isEmpty()) {
                Init.LOGGER.info("BorderLink atlas budget: {} sprites fill {}% of {}; nothing to trim ({} ms)", sprites.size(), pct(plan.shareBefore()), of, ms);
            } else {
                Init.LOGGER.info("BorderLink atlas budget: {} sprites filled {}% of {}; left out {} unreferenced sprites of {} px or more ({} px) -> {}% ({} ms)",
                        sprites.size(), pct(plan.shareBefore()), of, plan.trimmed().size(), MIN_SIDE, plan.trimmedArea(), pct(plan.share()), ms);
            }
            if (plan.trimmed().isEmpty()) return null;
            return AtlasBudget.filter(plan.trimmed()).toString().getBytes(StandardCharsets.UTF_8);
        } finally {
            for (PackResources r : opened) {
                try {
                    r.close();
                } catch (Throwable ignored) {
                    // a pack that cannot be closed twice is not ours to fix
                }
            }
        }
    }

    private static String pct(double share) {
        return String.format("%.1f", share * 100);
    }

    private static void warnStillOver(Plan plan, String of, double budget, long ms) {
        StringBuilder big = new StringBuilder();
        plan.largestKept().forEach(s -> big.append("\n    ").append(s.width()).append('x').append(s.height()).append(' ').append(s.id()));
        Init.LOGGER.warn("BorderLink atlas budget: the blocks atlas is {}% of {} even after leaving out {} unreferenced sprites (target {}%), so the game may fail"
                + " to stitch it. The largest sprites in use ({} ms):{}", pct(plan.share()), of, plan.trimmed().size(), pct(budget), ms, big);
    }

    /** [source dir, id prefix] pairs from every atlases/blocks.json (vanilla's: block/, item/); atlas singles are added to the referenced set. */
    private static List<String[]> directories(List<PackResources> packs, Set<String> refs) throws Exception {
        List<String[]> dirs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (PackResources r : packs) {
            for (String ns : r.getNamespaces(PackType.CLIENT_RESOURCES)) {
                IoSupplier<InputStream> s = r.getResource(PackType.CLIENT_RESOURCES, new ResourceLocation(ns, "atlases/blocks.json"));
                if (s == null) continue;
                JsonArray sources;
                try (InputStream in = s.get()) {
                    sources = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("sources");
                }
                if (sources == null) continue;
                for (JsonElement e : sources) {
                    JsonObject o = e.getAsJsonObject();
                    String type = o.has("type") ? o.get("type").getAsString().replace("minecraft:", "") : "";
                    if (type.equals("directory") && o.has("source")) {
                        String src = o.get("source").getAsString();
                        String prefix = o.has("prefix") ? o.get("prefix").getAsString() : "";
                        if (seen.add(src + "\0" + prefix)) dirs.add(new String[] {src, prefix});
                    } else if (type.equals("single") && o.has("resource")) {
                        refs.add(normalise(o.get("resource").getAsString()));
                    }
                }
            }
        }
        return dirs;
    }

    private static void scanSprites(List<PackResources> packs, List<String[]> dirs, Map<String, int[]> sizes) throws Exception {
        Map<String, Integer> pngPack = new HashMap<>();
        Map<String, Integer> metaPack = new HashMap<>();
        Map<String, IoSupplier<InputStream>> metas = new HashMap<>();
        for (int i = 0; i < packs.size(); i++) {
            final int idx = i;
            PackResources r = packs.get(i);
            for (String ns : r.getNamespaces(PackType.CLIENT_RESOURCES)) {
                for (String[] d : dirs) {
                    String base = "textures/" + d[0] + "/";
                    r.listResources(PackType.CLIENT_RESOURCES, ns, "textures/" + d[0], (loc, sup) -> {
                        String path = loc.getPath();
                        boolean meta = path.endsWith(".png.mcmeta");
                        if (!meta && !path.endsWith(".png")) return;
                        String rel = path.substring(base.length(), path.length() - (meta ? 11 : 4));
                        String id = loc.getNamespace() + ":" + d[1] + rel;
                        if (meta) {
                            metas.put(id, sup);
                            metaPack.put(id, idx);
                            return;
                        }
                        try (InputStream in = sup.get()) {
                            byte[] h = in.readNBytes(24);
                            if (h.length < 24) return;
                            ByteBuffer b = ByteBuffer.wrap(h);
                            sizes.put(id, new int[] {b.getInt(16), b.getInt(20)});
                            pngPack.put(id, idx);
                        } catch (Exception ignored) {
                            // an unreadable PNG is the game's to report
                        }
                    });
                }
            }
        }
        for (Map.Entry<String, IoSupplier<InputStream>> m : metas.entrySet()) {
            int[] s = sizes.get(m.getKey());
            if (s == null || !pngPack.get(m.getKey()).equals(metaPack.get(m.getKey()))) continue;
            try (InputStream in = m.getValue().get()) {
                JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                if (!root.has("animation")) continue;
                JsonObject a = root.getAsJsonObject("animation");
                int fw = a.has("width") ? a.get("width").getAsInt() : -1;
                int fh = a.has("height") ? a.get("height").getAsInt() : -1;
                if (fw != -1) {
                    s[0] = fw;
                    if (fh != -1) s[1] = fh;
                } else if (fh != -1) {
                    s[1] = fh;
                } else {
                    s[0] = s[1] = Math.min(s[0], s[1]);
                }
            } catch (Exception ignored) {
                // a bad mcmeta leaves the whole image's size, which only overestimates
            }
        }
    }

    private static void scanReferences(List<PackResources> packs, Set<String> refs) {
        for (PackResources r : packs) {
            for (String ns : r.getNamespaces(PackType.CLIENT_RESOURCES)) {
                r.listResources(PackType.CLIENT_RESOURCES, ns, "models", (loc, sup) -> {
                    if (loc.getPath().endsWith(".json")) addTextures(sup, "textures", refs);
                });
                r.listResources(PackType.CLIENT_RESOURCES, ns, "particles", (loc, sup) -> {
                    if (loc.getPath().endsWith(".json")) addTextures(sup, "textures", refs);
                });
            }
        }
    }

    private static void addTextures(IoSupplier<InputStream> sup, String key, Set<String> refs) {
        try (InputStream in = sup.get()) {
            JsonElement e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            if (!e.isJsonObject() || !e.getAsJsonObject().has(key)) return;
            JsonElement t = e.getAsJsonObject().get(key);
            if (t.isJsonObject()) {
                t.getAsJsonObject().entrySet().forEach(en -> add(en.getValue(), refs));
            } else if (t.isJsonArray()) {
                t.getAsJsonArray().forEach(v -> add(v, refs));
            }
        } catch (Exception ignored) {
            // a model that does not parse is the game's to report
        }
    }

    private static void add(JsonElement v, Set<String> refs) {
        if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
            String s = v.getAsString();
            if (!s.startsWith("#")) refs.add(normalise(s));
        }
    }

    private static String normalise(String id) {
        return id.indexOf(':') >= 0 ? id : "minecraft:" + id;
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        if (type != PackType.CLIENT_RESOURCES || !ATLAS.equals(id)) return null;
        byte[] f = filter();
        return f == null ? null : () -> new ByteArrayInputStream(f);
    }

    @Override
    public void listResources(PackType type, String namespace, String dir, ResourceOutput out) {
        // atlas definitions are read by name (getResourceStack), never listed
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of("minecraft") : Set.of();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionSerializer<T> s) {
        if (s == PackMetadataSection.TYPE) return (T) new PackMetadataSection(Component.literal("Keeps the blocks atlas inside the GPU's texture size limit"), 15);
        return null;
    }

    @Override
    public String packId() {
        return ID;
    }

    @Override
    public boolean isBuiltin() {
        return true;
    }

    @Override
    public void close() {
        // nothing is held open
    }
}
