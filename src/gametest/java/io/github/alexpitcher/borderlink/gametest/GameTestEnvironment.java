package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Isolate border scenarios from unrelated ambient hostile mobs in the headless test world. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class GameTestEnvironment {
    private GameTestEnvironment() {}

    @SubscribeEvent
    public static void prepare(ServerStartedEvent event) {
        if (!(event.getServer() instanceof GameTestServer server)) return;
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        // Also removes hostile mobs left in a reused local GameTest world.
        server.setDifficulty(Difficulty.PEACEFUL, true);
        Init.LOGGER.info("[GameTest] Ambient mob spawning disabled; headless test world set to peaceful");
    }
}
