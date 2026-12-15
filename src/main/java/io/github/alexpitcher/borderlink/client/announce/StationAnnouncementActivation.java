package io.github.alexpitcher.borderlink.client.announce;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.announce.AnnouncementPackActivation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Ensures the external {@code CWP Extension - Announcements.zip} is enabled once on existing client instances (#83).
 * PackMigration owns the shipped BorderLink ZIP. Exposes the repo's unpacked {@code resourcepacks/borderlink-announcements} directory
 * during development {@code runClient} runs.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StationAnnouncementActivation {

    private StationAnnouncementActivation() {}

    @SubscribeEvent
    public static void onConstruct(FMLConstructModEvent event) {
        Path gameDir = FMLPaths.GAMEDIR.get();
        Path devDir = resolveDevPackDir(gameDir);
        try {
            List<String> targets = AnnouncementPackActivation.discoverTargetEntries(
                    gameDir.resolve("resourcepacks"), devDir != null);
            boolean updated = AnnouncementPackActivation.applyOnce(
                    gameDir.resolve("options.txt"),
                    FMLPaths.CONFIGDIR.get().resolve("borderlink-announcements-packs.json"),
                    targets);
            if (updated) {
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc != null && mc.options != null && mc.options.resourcePacks != null) {
                    List<String> selected = AnnouncementPackActivation.readSelected(gameDir.resolve("options.txt"));
                    for (String t : targets) {
                        if (selected.contains(t) && !mc.options.resourcePacks.contains(t)) {
                            mc.options.resourcePacks.add(t);
                        }
                    }
                }
                Init.LOGGER.info("Enabled station announcement resource packs in options.txt: {}", targets);
            }
        } catch (IOException e) {
            Init.LOGGER.warn("Could not update options.txt for station announcement packs", e);
        }
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        Path devDir = resolveDevPackDir(FMLPaths.GAMEDIR.get());
        if (devDir == null) {
            return;
        }
        event.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate(
                    AnnouncementPackActivation.DEV_BUILTIN_ID,
                    Component.literal("BorderLink Station Announcements (dev)"),
                    false,
                    id -> new PathPackResources(id, devDir, true),
                    PackType.CLIENT_RESOURCES,
                    Pack.Position.TOP,
                    PackSource.DEFAULT);
            if (pack != null) {
                consumer.accept(pack);
            }
        });
    }

    private static Path resolveDevPackDir(Path gameDir) {
        Path parent = gameDir.toAbsolutePath().normalize().getParent();
        if (parent == null) {
            return null;
        }
        Path candidate = parent.resolve("resourcepacks").resolve("borderlink-announcements");
        return Files.isRegularFile(candidate.resolve("pack.mcmeta")) ? candidate : null;
    }
}
