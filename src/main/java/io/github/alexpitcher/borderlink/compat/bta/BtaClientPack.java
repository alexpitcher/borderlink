package io.github.alexpitcher.borderlink.compat.bta;

import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.Init;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipFile;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * A built-in, always-on client resource pack that supplies the British Transport Addon models and textures BTA 1.0.0-beta.3 references
 * but does not ship, by executing {@link BtaRecipe} against the player's own official BTA jars: the installed mod and the unmodified
 * 1.0.0-alpha.7-h3 jar the modpack downloads to {@code borderlink/bta-legacy/} (never loaded as a mod). Nothing of BTA's is
 * redistributed by BorderLink. Without the legacy jar the pack still serves everything derivable from the installed BTA.
 */
public final class BtaClientPack implements PackResources {

    public static final String ID = "borderlink_bta_completion";

    private final BtaRecipe recipe;

    private BtaClientPack(BtaRecipe recipe) {
        this.recipe = recipe;
    }

    /**
     * BTA's art uses transparent pixels (round signs on square plates, glazing): its own blocks get a cutout layer in BTA's code, the
     * blocks BorderLink registers get it here (a model's own render_type still wins).
     */
    @SuppressWarnings("deprecation")
    static void onClientSetup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) {
        e.enqueueWork(() -> BtaCompletion.added().forEach(id -> net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id), net.minecraft.client.renderer.RenderType.cutout())));
    }

    /** Blocks whose BTA blockstate the game cannot load at all (an invalid model name): the recipe's own models, per state. */
    static void onRegisterModels(net.minecraftforge.client.event.ModelEvent.RegisterAdditional e) {
        BtaCompletion.recipe().getAsJsonObject("state_models").entrySet().forEach(b ->
                b.getValue().getAsJsonObject().entrySet().forEach(v -> e.register(new ResourceLocation(v.getValue().getAsString()))));
    }

    static void onModifyBakingResult(net.minecraftforge.client.event.ModelEvent.ModifyBakingResult e) {
        var models = e.getModels();
        for (var b : BtaCompletion.recipe().getAsJsonObject("state_models").entrySet()) {
            var block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation(BtaCompletion.BTA, b.getKey()));
            if (block == null) continue;
            JsonObject byKey = b.getValue().getAsJsonObject();
            for (var state : block.getStateDefinition().getPossibleStates()) {
                String key = net.minecraft.client.renderer.block.BlockModelShaper.statePropertiesToString(state.getValues());
                if (!byKey.has(key)) continue;
                var baked = models.get(new ResourceLocation(byKey.get(key).getAsString()));
                if (baked != null) models.put(net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state), baked);
            }
        }
    }

    static void onAddPackFinders(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.CLIENT_RESOURCES) return;
        e.addRepositorySource(add -> {
            Pack pack = Pack.readMetaAndCreate(ID, Component.literal("BorderLink: British Transport Addon completion"), true,
                    id -> open(), PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) add.accept(pack);
        });
    }

    private static BtaClientPack instance;

    static synchronized BtaClientPack open() {
        if (instance == null) instance = load();
        return instance;
    }

    private static BtaClientPack load() {
        JsonObject r = BtaCompletion.recipe();
        try {
            ZipFile bta = new ZipFile(ModList.get().getModFileById(BtaCompletion.BTA).getFile().getFilePath().toFile());
            JsonObject l = r.getAsJsonObject("legacy");
            Path p = FMLPaths.GAMEDIR.get().resolve(l.get("file").getAsString());
            ZipFile legacy = null;
            if (!Files.isRegularFile(p)) {
                Init.LOGGER.warn("BTA completion: {} is missing, so blocks whose art only BTA 1.0.0-alpha.7-h3 has will draw as missing models."
                        + " The BorderLink modpack downloads it; otherwise fetch that official file from Modrinth into that path", p);
            } else if (!sha1(p).equals(l.get("sha1").getAsString())) {
                Init.LOGGER.warn("BTA completion: {} is not the pinned BTA 1.0.0-alpha.7-h3 file (SHA-1 differs); ignoring it", p);
            } else {
                legacy = new ZipFile(p.toFile());
            }
            return new BtaClientPack(new BtaRecipe(r, bta, legacy, path -> BtaClientPack.class.getResourceAsStream("/" + path)));
        } catch (IOException ex) {
            throw new IllegalStateException("BTA completion: cannot open the BTA jars", ex);
        }
    }

    private static String sha1(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private IoSupplier<InputStream> supplier(String path) {
        byte[] b = recipe.get(path);
        return b == null ? null : () -> new ByteArrayInputStream(b);
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) { return null; }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        if (type != PackType.CLIENT_RESOURCES || !id.getNamespace().equals(BtaCompletion.BTA)) return null;
        String path = "assets/" + id.getNamespace() + "/" + id.getPath();
        return recipe.paths().contains(path) ? supplier(path) : null;
    }

    @Override
    public void listResources(PackType type, String namespace, String dir, ResourceOutput out) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals(BtaCompletion.BTA)) return;
        String prefix = "assets/" + namespace + "/" + dir + "/";
        for (String p : recipe.paths()) {
            if (!p.startsWith(prefix)) continue;
            ResourceLocation id = ResourceLocation.tryBuild(namespace, p.substring(("assets/" + namespace + "/").length()));
            IoSupplier<InputStream> s = id == null ? null : supplier(p);
            if (s != null) out.accept(id, s);
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) { return type == PackType.CLIENT_RESOURCES ? Set.of(BtaCompletion.BTA) : Set.of(); }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionSerializer<T> s) {
        if (s == PackMetadataSection.TYPE)
            return (T) new PackMetadataSection(Component.literal("British Transport Addon models and textures BTA no longer ships"), 15);
        return null;
    }

    @Override
    public String packId() { return ID; }

    @Override
    public boolean isBuiltin() { return true; }

    @Override
    public void close() {
        // one instance for the session (see open()); its jars stay open while the game runs
    }
}
