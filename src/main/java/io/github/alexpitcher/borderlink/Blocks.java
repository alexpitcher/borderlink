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
    public static final RegistryObject<Block> GATE_DOOR_BOOTH = REGISTER.register("gate_booth", () -> new BlockGateDoor(metal(), GateStyle.BOOTH));
    public static final RegistryObject<Block> GATE_DOOR_COMPACT = REGISTER.register("gate_compact", () -> new BlockGateDoor(metal(), GateStyle.COMPACT));
    public static final RegistryObject<Block> GATE_DOOR_PREMIUM = REGISTER.register("gate_premium", () -> new BlockGateDoor(metal(), GateStyle.PREMIUM));
    public static final RegistryObject<Block> GATE_DOOR_WIDE = REGISTER.register("gate_wide", () -> new BlockGateDoorWide(metal()));
    public static final RegistryObject<Block> GATE_READER = REGISTER.register("gate_reader", () -> new BlockGateReader(metal()));
    public static final RegistryObject<Block> COUNTRY_ADMIN = REGISTER.register("country_admin", () -> new io.github.alexpitcher.borderlink.block.BlockCountryAdmin(metal()));
    public static final RegistryObject<Block> BORDER_MANAGEMENT = REGISTER.register("border_management", () -> new io.github.alexpitcher.borderlink.block.BlockBorderManagement(metal()));
    public static final RegistryObject<Block> CONSOLE = REGISTER.register("operations_console", () -> new io.github.alexpitcher.borderlink.block.ConsoleBlock(metal().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** The counter of a staffed passport booth; it keeps an officer at its post (ADR 0013). */
    public static final RegistryObject<Block> BOOTH_DESK = REGISTER.register("booth_desk", () -> new io.github.alexpitcher.borderlink.block.BlockBoothDesk(metal()));
    /** The officer cubicle of a staffed booth: solid lower wall, glazed upper wall and the lit canopy roof. */
    public static final RegistryObject<Block> BOOTH_COUNTER = REGISTER.register("booth_counter", () -> new io.github.alexpitcher.borderlink.block.BlockBoothCounter(metal()));
    public static final RegistryObject<Block> BOOTH_WALL = REGISTER.register("booth_wall", () -> new io.github.alexpitcher.borderlink.block.BlockBoothWall(metal()));
    public static final RegistryObject<Block> BOOTH_WALL_GLASS = REGISTER.register("booth_wall_glass", () -> new io.github.alexpitcher.borderlink.block.BlockBoothWall(metal()));
    public static final RegistryObject<Block> BOOTH_CANOPY = REGISTER.register("booth_canopy", () -> new io.github.alexpitcher.borderlink.block.BlockBoothCanopy(metal().lightLevel(s -> 13)));   // its recessed downlights light the officer's cabin
    public static final RegistryObject<Block> BOOTH_FASCIA = REGISTER.register("booth_fascia", () -> new io.github.alexpitcher.borderlink.block.BlockBoothFascia(metal()));
    public static final RegistryObject<Block> PASSPORT_KIOSK = REGISTER.register("passport_kiosk", () -> new BlockPassportKiosk(metal()));
    /** Security equipment (#65): a ceiling light with a fixed light level of 12 (it never relights per flash) and a wall/ceiling sounder. */
    public static final RegistryObject<Block> SECURITY_CEILING_LIGHT = REGISTER.register("security_ceiling_light", () -> new io.github.alexpitcher.borderlink.block.BlockSecurityCeilingLight(metal().lightLevel(s -> 12)));
    public static final RegistryObject<Block> SECURITY_SOUNDER = REGISTER.register("security_sounder", () -> new io.github.alexpitcher.borderlink.block.BlockSecuritySounder(metal()));
    /** The combined beacon: a flashing lens and a speaker in one block. */
    public static final RegistryObject<Block> SECURITY_BEACON = REGISTER.register("security_beacon", () -> new io.github.alexpitcher.borderlink.block.BlockSecurityBeacon(metal()));

    // ---- lane infrastructure and scenery: none of these has a controller, registers equipment or writes events
    public static final RegistryObject<Block> QUEUE_POST = REGISTER.register("queue_post", () -> new io.github.alexpitcher.borderlink.block.BlockConnecting(metal(), 2, 1, 24));
    public static final RegistryObject<Block> GLASS_PARTITION = REGISTER.register("glass_partition", () -> new io.github.alexpitcher.borderlink.block.BlockConnecting(metal(), 1.6, 1, 24, true, true));
    /** Chamber side wall of the e-gate assembly; placed only by the assembly item (no item of its own). */
    public static final RegistryObject<Block> EGATE_WALL = REGISTER.register("egate_wall", () -> new io.github.alexpitcher.borderlink.block.BlockEGateWall(metal()));
    public static final RegistryObject<Block> CHECKPOINT_DISPLAY = REGISTER.register("checkpoint_display", () -> new io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay(metal()));
    public static final RegistryObject<Block> FLAG_POLE = REGISTER.register("flag_pole", () -> new io.github.alexpitcher.borderlink.block.BlockDecorFlag(metal(), false));
    public static final RegistryObject<Block> FLAG_SEGMENT = REGISTER.register("flag_segment", () -> new io.github.alexpitcher.borderlink.block.BlockFlagSegment(metal().noLootTable()));
    public static final RegistryObject<Block> FLAG_WALL = REGISTER.register("flag_wall", () -> new io.github.alexpitcher.borderlink.block.BlockDecorFlag(metal(), true));
    public static final RegistryObject<Block> DECOR_READER = REGISTER.register("decor_gate_reader", () -> new io.github.alexpitcher.borderlink.block.BlockDecorReader(metal()));
    /** Floor decal kinds, in creative-tab order; each is its own block with its own model and item. */
    public static final java.util.List<String> FLOOR_KINDS = java.util.List.of("arrow", "double_arrow", "chevrons", "stop_line", "lane_lines", "centre_dash", "wait_corners", "accessible_bay", "end_bar");
    public static final java.util.Map<String, RegistryObject<Block>> FLOOR = floorMarkings();

    private static java.util.Map<String, RegistryObject<Block>> floorMarkings() {
        java.util.Map<String, RegistryObject<Block>> m = new java.util.LinkedHashMap<>();
        for (String k : FLOOR_KINDS) {
            m.put(k, REGISTER.register("floor_" + k, () -> new io.github.alexpitcher.borderlink.block.BlockFloorMarking(
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.3F).sound(SoundType.STONE).noCollission().noOcclusion().instabreak())));
        }
        return java.util.Collections.unmodifiableMap(m);
    }

    /** The placeable station boards, by style. */
    public static final java.util.Map<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Block>> STATION_BOARDS = stationBoards();

    private static java.util.Map<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Block>> stationBoards() {
        var m = new java.util.EnumMap<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Block>>(io.github.alexpitcher.borderlink.core.board.BoardStyle.class);
        for (var s : io.github.alexpitcher.borderlink.core.board.BoardStyle.values()) {
            m.put(s, REGISTER.register(s.blockId(), () -> new io.github.alexpitcher.borderlink.block.BlockStationBoard(
                    metal().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK), s)));
        }
        return java.util.Collections.unmodifiableMap(m);
    }

    private Blocks() {}
}
