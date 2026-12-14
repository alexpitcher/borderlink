package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Drives {@link AnimationClock} from the client tick. Client-only; never referenced from common code. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class AnimationClockTicker {

    private AnimationClockTicker() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) AnimationClock.tick(Minecraft.getInstance().isPaused());
    }
}
