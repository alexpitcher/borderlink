package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockEntityCountryAdmin;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class BlockEntityTypes {
    public static final DeferredRegister<BlockEntityType<?>> REGISTER = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, Init.MOD_ID);

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.ConsoleDesk>> CONSOLE =
            REGISTER.register("operations_console", () -> BlockEntityType.Builder.of(
                    io.github.alexpitcher.borderlink.block.ConsoleDesk::new, Blocks.CONSOLE.get()).build(null));

    public static final RegistryObject<BlockEntityType<BlockEntityGateDoor>> GATE_DOOR = REGISTER.register("gate_door",
            () -> BlockEntityType.Builder.of(BlockEntityGateDoor::new, Blocks.GATE_DOOR.get(), Blocks.GATE_DOOR_COMPACT.get(), Blocks.GATE_DOOR_BOOTH.get(),
                    Blocks.GATE_DOOR_PREMIUM.get(), Blocks.GATE_DOOR_WIDE.get()).build(null));
    public static final RegistryObject<BlockEntityType<BlockEntityGateReader>> GATE_READER = REGISTER.register("gate_reader",
            () -> BlockEntityType.Builder.of(BlockEntityGateReader::new, Blocks.GATE_READER.get()).build(null));
    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk>> BOOTH_DESK = REGISTER.register("booth_desk",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk::new, Blocks.BOOTH_DESK.get()).build(null));
    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia>> BOOTH_FASCIA = REGISTER.register("booth_fascia",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia::new, Blocks.BOOTH_FASCIA.get()).build(null));
    public static final RegistryObject<BlockEntityType<BlockEntityPassportKiosk>> PASSPORT_KIOSK = REGISTER.register("passport_kiosk",
            () -> BlockEntityType.Builder.of(BlockEntityPassportKiosk::new, Blocks.PASSPORT_KIOSK.get()).build(null));

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay>> CHECKPOINT_DISPLAY = REGISTER.register("checkpoint_display",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay::new, Blocks.CHECKPOINT_DISPLAY.get()).build(null));

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntitySecurityLight>> SECURITY_LIGHT = REGISTER.register("security_light",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntitySecurityLight::new, Blocks.SECURITY_CEILING_LIGHT.get()).build(null));
    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntitySecuritySounder>> SECURITY_SOUNDER = REGISTER.register("security_sounder",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntitySecuritySounder::new, Blocks.SECURITY_SOUNDER.get()).build(null));

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntitySecurityBeacon>> SECURITY_BEACON = REGISTER.register("security_beacon",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntitySecurityBeacon::new, Blocks.SECURITY_BEACON.get()).build(null));

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntityDecorFlag>> DECOR_FLAG = REGISTER.register("decor_flag",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntityDecorFlag::new, Blocks.FLAG_POLE.get(), Blocks.FLAG_WALL.get()).build(null));

    public static final RegistryObject<BlockEntityType<BlockEntityCountryAdmin>> COUNTRY_ADMIN = REGISTER.register("country_admin",
            () -> BlockEntityType.Builder.of(BlockEntityCountryAdmin::new, Blocks.COUNTRY_ADMIN.get()).build(null));

    public static final RegistryObject<BlockEntityType<io.github.alexpitcher.borderlink.block.BlockEntityStationBoard>> STATION_BOARD = REGISTER.register("station_board",
            () -> BlockEntityType.Builder.of(io.github.alexpitcher.borderlink.block.BlockEntityStationBoard::new,
                    Blocks.STATION_BOARDS.values().stream().map(RegistryObject::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));

    private BlockEntityTypes() {}
}
