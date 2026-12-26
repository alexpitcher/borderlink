package io.github.alexpitcher.borderlink;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class CreativeModeTabs {
    public static final DeferredRegister<CreativeModeTab> REGISTER = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Init.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = REGISTER.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.borderlink.main"))
            .icon(() -> Items.GATE_READER.get().getDefaultInstance())
            .displayItems((params, out) -> {
                out.accept(Items.CHECKPOINT_BUILDER.get());
                out.accept(Items.GATE_DOOR.get());
                out.accept(Items.GATE_DOOR_COMPACT.get());
                out.accept(Items.GATE_DOOR_PREMIUM.get());
                out.accept(Items.GATE_DOOR_WIDE.get());
                out.accept(Items.GATE_READER.get());
                out.accept(Items.BOOTH_DESK.get());
                out.accept(Items.BOOTH_COUNTER.get());
                out.accept(Items.BOOTH_WALL.get());
                out.accept(Items.BOOTH_WALL_GLASS.get());
                out.accept(Items.BOOTH_CANOPY.get());
                out.accept(Items.BOOTH_FASCIA.get());
                out.accept(Items.CHECKPOINT_DISPLAY.get());
                out.accept(Items.SECURITY_CEILING_LIGHT.get());
                out.accept(Items.SECURITY_SOUNDER.get());
                out.accept(Items.SECURITY_BEACON.get());
                out.accept(Items.FLAG_POLE.get());
                out.accept(Items.FLAG_WALL.get());
                out.accept(Items.PASSPORT_KIOSK.get());
                out.accept(Items.COUNTRY_ADMIN.get());
                out.accept(Items.BORDER_MANAGEMENT.get());
                out.accept(Items.CONSOLE.get());
                out.accept(Items.QUEUE_POST.get());
                out.accept(Items.GLASS_PARTITION.get());
                out.accept(Items.EGATE_STANDARD.get());
                out.accept(Items.EGATE_ACCESSIBLE.get());
                Items.FLOOR.values().forEach(i -> out.accept(i.get()));
                out.accept(Items.DECOR_READER.get());
                Items.STATION_BOARDS.values().forEach(i -> out.accept(i.get()));
            }).build());

    /** The station boards are always in BorderLink's own tab, and in RailwayLink's as well when that optional mod is there (without it this tab never exists). */
    private static final net.minecraft.resources.ResourceLocation RAILWAY_TAB = new net.minecraft.resources.ResourceLocation("railwaylink", "main");

    public static void addToRailwayTab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().equals(RAILWAY_TAB)) Items.STATION_BOARDS.values().forEach(event::accept);
    }

    private CreativeModeTabs() {}
}
