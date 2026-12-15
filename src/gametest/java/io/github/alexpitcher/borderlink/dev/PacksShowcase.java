package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.packs.PackResources;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * DEV ONLY (#90). Boots to the title screen, writes {@code run/packs_report.txt} with the resource packs Minecraft actually
 * loaded (its resource manager, not just options.txt), then quits. Run {@code ./gradlew runClient -Ppacks}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class PacksShowcase {
    private static final boolean ON = Boolean.getBoolean("borderlink.packs");
    private static int ticks;
    private static boolean done;

    private PacksShowcase() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (!ON || done || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null || ++ticks < 40) return;
        done = true;
        List<String> loaded = new ArrayList<>();
        mc.getResourceManager().listPacks().map(PackResources::packId).forEach(loaded::add);
        String report = "options.resourcePacks=" + mc.options.resourcePacks + "\n"
                + "repository.selected=" + mc.getResourcePackRepository().getSelectedIds() + "\n"
                + "resourceManager.packs=" + loaded + "\n";
        try {
            Files.writeString(Path.of("packs_report.txt"), report, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Init.LOGGER.error("packs report failed", e);
        }
        mc.stop();
    }
}
