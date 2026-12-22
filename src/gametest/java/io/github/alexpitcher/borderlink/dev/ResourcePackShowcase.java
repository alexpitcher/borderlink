package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Dev-only check for #254: how the Resource Packs screen labels a pack whose {@code pack_format} is not the running version's. It writes
 * two synthetic packs, one at format 15 (1.20.1) and one at 13, opens the real Resource Packs screen and captures it. Runs with
 * {@code ./gradlew runClient -Ppacks}; writes {@code run/screenshots/packs_*.png}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class ResourcePackShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.packs");
    private static int tick;
    private static boolean opened;
    private static int shotAt = -1;

    private ResourcePackShowcase() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (!opened) {
            // the title screen (or the accessibility onboarding a CI runner opens first); no world is needed for this screen
            if (tick < 80 || mc.level != null || mc.screen == null || mc.getOverlay() != null) return;
            opened = true;
            try {
                writePack(mc.getResourcePackDirectory(), "bl_test_format15", 15, "Test pack, format 15 (current)");
                writePack(mc.getResourcePackDirectory(), "bl_test_format13", 13, "Test pack, format 13 (older)");
            } catch (IOException ex) {
                throw new IllegalStateException("could not write the test packs", ex);
            }
            var repo = mc.getResourcePackRepository();
            repo.reload();
            mc.setScreen(new PackSelectionScreen(repo, r -> { }, mc.getResourcePackDirectory(), Component.literal("Resource Packs")));
            shotAt = tick + 60;
            return;
        }
        if (tick == shotAt) {
            Screenshot.grab(mc.gameDirectory, "packs_01_resource_packs_screen.png", mc.getMainRenderTarget(),
                    c -> Init.LOGGER.info("[ResourcePackShowcase] {}", c.getString()));
        }
        if (tick == shotAt + 20) {
            Init.LOGGER.info("[ResourcePackShowcase] done");
            mc.stop();
        }
    }

    private static void writePack(Path dir, String name, int format, String description) throws IOException {
        Path pack = dir.resolve(name);
        Files.createDirectories(pack);
        String json = "{\"pack\":{\"pack_format\":" + format + ",\"description\":\"" + description + "\"}}";
        Files.writeString(pack.resolve("pack.mcmeta"), json, StandardCharsets.UTF_8);
    }
}
