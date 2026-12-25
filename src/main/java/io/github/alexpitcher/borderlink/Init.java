package io.github.alexpitcher.borderlink;

import com.mojang.logging.LogUtils;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Mod entry point (common side). Mirrors MTR's {@code Init}: it only wires registries and events; behaviour
 * lives in the {@code block}, {@code data}, {@code packet} and {@code item} packages.
 */
@Mod(Init.MOD_ID)
public final class Init {

    public static final String MOD_ID = "borderlink";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Init() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        Blocks.REGISTER.register(modBus);
        Items.REGISTER.register(modBus);
        BlockEntityTypes.REGISTER.register(modBus);
        BorderLinkEntities.REGISTER.register(modBus);
        CreativeModeTabs.REGISTER.register(modBus);
        modBus.addListener(CreativeModeTabs::addToRailwayTab);
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(io.github.alexpitcher.borderlink.compat.RailwayLinkEvents::listen));
        io.github.alexpitcher.borderlink.compat.mtr.british.BritishFareBlocks.register(modBus);
        BorderLinkSounds.REGISTER.register(modBus);
        io.github.alexpitcher.borderlink.compat.bta.BtaCompletion.register(modBus);
        io.github.alexpitcher.borderlink.net.BorderLinkNet.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, BorderLinkConfig.SPEC);
    }
}
