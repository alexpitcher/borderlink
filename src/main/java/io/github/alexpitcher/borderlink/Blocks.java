package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.block.BlockGateDoor;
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

    /**
     * Every BorderLink block is a partial-height model, so every one must be {@code noOcclusion()}: without it the game treats the block as a
     * full opaque cube and culls the faces of whatever it stands on and next to (the floor under the block disappears around its edges).
     * {@code BlocksSourceTest} fails if a block is registered without going through here.
     */
    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL)
                .noOcclusion().requiresCorrectToolForDrops();
    }

    public static final RegistryObject<Block> GATE_DOOR = REGISTER.register("gate_door", () -> new BlockGateDoor(metal()));
    public static final RegistryObject<Block> GATE_READER = REGISTER.register("gate_reader", () -> new BlockGateReader(metal()));
    public static final RegistryObject<Block> COUNTRY_ADMIN = REGISTER.register("country_admin", () -> new io.github.alexpitcher.borderlink.block.BlockCountryAdmin(metal()));
    public static final RegistryObject<Block> BORDER_MANAGEMENT = REGISTER.register("border_management", () -> new io.github.alexpitcher.borderlink.block.BlockBorderManagement(metal()));
    public static final RegistryObject<Block> PASSPORT_KIOSK = REGISTER.register("passport_kiosk", () -> new BlockPassportKiosk(metal()));

    private Blocks() {}
}
