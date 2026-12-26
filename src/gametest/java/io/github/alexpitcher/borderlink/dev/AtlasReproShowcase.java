package io.github.alexpitcher.borderlink.dev;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.alexpitcher.borderlink.Init;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dev-only reproduction for #255: select the pinned resource packs in the order the shipped {@code options.txt} lists them, reload, and
 * record the facts in {@code run/atlas_repro.json}. It does not judge the outcome: {@code scripts/ci/atlas_verdict.py} does, from these
 * facts and the log. The done marker is logged only when the reload really finished, so a timeout cannot pass.
 *
 * <p>Runs with {@code ./gradlew runClient -Patlas} after {@code python3 modpack/fetch_resource_packs.py run/resourcepacks}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class AtlasReproShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.atlas");
    private static final long LIMIT_MILLIS = 15 * 60 * 1000L;
    /** A failed reload rolls back and reloads again, so the overlay has to stay gone this long before the outcome is read. */
    private static final int QUIET_TICKS = 200;

    private enum State { TITLE, RELOADING, FINISHED, OVER }

    private static State state = State.TITLE;
    private static long startedMillis;
    private static int tick, quiet, finishedTick;
    private static List<String> selectedBefore = List.of();

    private AtlasReproShowcase() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END || state == State.OVER) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (startedMillis == 0) {
            startedMillis = System.currentTimeMillis();
            Init.LOGGER.info("[AtlasRepro] waiting for the title screen");
        }
        if (state != State.FINISHED && System.currentTimeMillis() - startedMillis > LIMIT_MILLIS) {
            boolean reloading = state == State.RELOADING;
            write(mc, reloading ? "timeout" : "init_failure");
            Init.LOGGER.error("[AtlasRepro] timed out waiting for: {}", reloading ? "the reload to finish" : "the title screen");
            stop(mc);
            return;
        }
        if (state == State.TITLE) {
            if (tick < 80 || mc.level != null || mc.screen == null || mc.getOverlay() != null) return;
            var repo = mc.getResourcePackRepository();
            repo.reload();
            List<String> wanted = shippedOrder(mc);
            repo.setSelected(wanted);
            selectedBefore = new ArrayList<>(repo.getSelectedIds());
            Init.LOGGER.info("[AtlasRepro] selected {} of {} wanted entries", selectedBefore.size(), wanted.size());
            mc.reloadResourcePacks();
            state = State.RELOADING;
        } else if (state == State.RELOADING) {
            quiet = mc.getOverlay() == null ? quiet + 1 : 0;
            if (quiet < QUIET_TICKS) return;
            write(mc, "completed");
            state = State.FINISHED;
            finishedTick = tick;
            shot("atlas_after_reload");
        } else if (tick - finishedTick > 40) {   // let the screenshot reach the disk
            Init.LOGGER.info("[AtlasRepro] done");
            stop(mc);
        }
    }

    private static void stop(Minecraft mc) {
        state = State.OVER;
        mc.stop();
    }

    private static void shot(String name) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[AtlasRepro] {}", c.getString()));
    }

    /** The order written by {@code fetch_resource_packs.py} from the modpack manifest. Without it there is nothing faithful to test. */
    private static List<String> shippedOrder(Minecraft mc) {
        try {
            var file = new File(mc.gameDirectory, "atlas_pack_order.json").toPath();
            return List.of(new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), String[].class));
        } catch (IOException ex) {
            throw new IllegalStateException("run modpack/fetch_resource_packs.py run/resourcepacks first", ex);
        }
    }

    private static void write(Minecraft mc, String status) {
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("status", status);
        facts.put("selected_before", selectedBefore);
        facts.put("selected_after", new ArrayList<>(mc.getResourcePackRepository().getSelectedIds()));
        facts.put("mods", ModList.get().getMods().stream().map(m -> m.getModId() + " " + m.getVersion()).sorted().toList());
        facts.put("options", Map.of("mipmap_levels", mc.options.mipmapLevels().get(), "graphics", mc.options.graphicsMode().get().name(),
                "incompatible_packs", List.copyOf(mc.options.incompatibleResourcePacks), "max_memory_mb", Runtime.getRuntime().maxMemory() >> 20));
        try {
            Files.writeString(new File(mc.gameDirectory, "atlas_repro.json").toPath(), new GsonBuilder().setPrettyPrinting().create().toJson(facts), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("could not write atlas_repro.json", ex);
        }
    }
}
