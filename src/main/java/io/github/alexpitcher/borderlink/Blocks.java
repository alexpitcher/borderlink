package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateDoorWide;
import io.github.alexpitcher.borderlink.block.GateStyle;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.BlockPassportKiosk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Blocks {
    public static final DeferredRegister<Block> REGISTER = DeferredRegister.create(ForgeRegistries.BLOCKS, Init.MOD_ID);

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL)
                .noOcclusion().requiresCorrectToolForDrops();
    }

    public static final RegistryObject<Block> GATE_DOOR = REGISTER.register("gate_door", () -> new BlockGateDoor(metal()));
    public static final RegistryObject<Block> GATE_DOOR_COMPACT = REGISTER.register("gate_compact", () -> new BlockGateDoor(metal(), GateStyle.COMPACT));
    public static final RegistryObject<Block> GATE_DOOR_PREMIUM = REGISTER.register("gate_premium", () -> new BlockGateDoor(metal(), GateStyle.PREMIUM));
    public static final RegistryObject<Block> GATE_DOOR_WIDE = REGISTER.register("gate_wide", () -> new BlockGateDoorWide(metal()));
    public static final RegistryObject<Block> GATE_READER = REGISTER.register("gate_reader", () -> new BlockGateReader(metal()));
    public static final RegistryObject<Block> COUNTRY_ADMIN = REGISTER.register("country_admin", () -> new io.github.alexpitcher.borderlink.block.BlockCountryAdmin(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Block> BORDER_MANAGEMENT = REGISTER.register("border_management", () -> new io.github.alexpitcher.borderlink.block.BlockBorderManagement(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Block> PASSPORT_KIOSK = REGISTER.register("passport_kiosk", () -> new BlockPassportKiosk(metal()));

    private Blocks() {}
}
