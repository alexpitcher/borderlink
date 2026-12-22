package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Dev-only reproduction for #255: select every resource pack that is in {@code run/resourcepacks} (CI fetches the pinned
 * packs with {@code modpack/fetch_resource_packs.py}), reload, and record what the reload did. The bug is that a texture atlas
 * NPE makes Minecraft clear every selected pack ("Caught error loading resourcepacks, removing all selected resourcepacks").
 *
 * <p>Runs with {@code ./gradlew runClient -Patlas}. Writes {@code run/atlas_repro.txt} with the selected-pack counts before and
 * after the reload, and whether the log contains the error and the NPE. Stops the client when done.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class AtlasReproShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.atlas");
    private static int tick;
    private static int state;          // 0 waiting for the title screen, 1 reloading, 2 done
    private static int reloadTick = -1;
    private static int selectedBefore;

    private AtlasReproShowcase() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (state != 2 && tick > 6000) {
            // Never reached the title screen or never finished the reload: say so in the report instead of hanging the job.
            String where = "timed out in state " + state + " at tick " + tick;
            state = 2;
            finish(mc, where);
            mc.stop();
            return;
        }
        if (state == 0) {
            if (tick < 80 || mc.level != null || mc.screen == null || mc.getOverlay() != null) return;
            var repo = mc.getResourcePackRepository();
            repo.reload();
            List<String> all = repo.getAvailableIds().stream().filter(id -> id.startsWith("file/")).collect(Collectors.toList());
            List<String> selected = new ArrayList<>(repo.getSelectedIds());
            selected.addAll(all);
            repo.setSelected(selected);
            selectedBefore = repo.getSelectedIds().size();
            Init.LOGGER.info("[AtlasRepro] selecting {} packs ({} file packs available)", selectedBefore, all.size());
            mc.reloadResourcePacks();
            reloadTick = tick;
            state = 1;
            return;
        }
        if (state == 1) {
            // Give the reload time to start, then wait for its overlay to finish before reading the outcome.
            if (tick < reloadTick + 40 || mc.getOverlay() != null) return;
            state = 2;
            finish(mc, "finished");
            mc.stop();
        }
    }

    private static void finish(Minecraft mc, String status) {
        var repo = mc.getResourcePackRepository();
        int selectedAfter = repo.getSelectedIds().size();
        File log = new File(mc.gameDirectory, "logs/latest.log");
        List<String> lines = List.of();
        try {
            if (log.exists()) lines = Files.readAllLines(log.toPath(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            Init.LOGGER.warn("[AtlasRepro] could not read the log", ex);
        }
        boolean clearedPacks = lines.stream().anyMatch(l -> l.contains("removing all selected resourcepacks"));
        boolean atlasNpe = lines.stream().anyMatch(l -> l.contains("PalettedPermutations") || l.contains("PalettedSpriteSupplier"));
        String report = "status: " + status + "\n"
                + "selected before reload: " + selectedBefore + "\n"
                + "selected after reload: " + selectedAfter + "\n"
                + "log: removing all selected resourcepacks: " + clearedPacks + "\n"
                + "log: paletted atlas NPE present: " + atlasNpe + "\n";
        try {
            Files.writeString(new File(mc.gameDirectory, "atlas_repro.txt").toPath(), report, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("could not write atlas_repro.txt", ex);
        }
        Init.LOGGER.info("[AtlasRepro] {}", report.replace("\n", " | "));
    }
}
