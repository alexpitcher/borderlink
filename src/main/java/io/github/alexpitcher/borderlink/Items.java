package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.item.ItemPassport;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Items {
    public static final DeferredRegister<Item> REGISTER = DeferredRegister.create(ForgeRegistries.ITEMS, Init.MOD_ID);

    public static final RegistryObject<Item> GATE_DOOR = REGISTER.register("gate_door", () -> new BlockItem(Blocks.GATE_DOOR.get(), new Item.Properties()));
    public static final RegistryObject<Item> GATE_DOOR_COMPACT = REGISTER.register("gate_compact", () -> new BlockItem(Blocks.GATE_DOOR_COMPACT.get(), new Item.Properties()));
    public static final RegistryObject<Item> GATE_DOOR_PREMIUM = REGISTER.register("gate_premium", () -> new BlockItem(Blocks.GATE_DOOR_PREMIUM.get(), new Item.Properties()));
    public static final RegistryObject<Item> GATE_DOOR_WIDE = REGISTER.register("gate_wide", () -> new BlockItem(Blocks.GATE_DOOR_WIDE.get(), new Item.Properties()));
    public static final RegistryObject<Item> GATE_READER = REGISTER.register("gate_reader", () -> new BlockItem(Blocks.GATE_READER.get(), new Item.Properties()));
    public static final RegistryObject<Item> PASSPORT_KIOSK = REGISTER.register("passport_kiosk", () -> new BlockItem(Blocks.PASSPORT_KIOSK.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_DESK = REGISTER.register("booth_desk", () -> new BlockItem(Blocks.BOOTH_DESK.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_COUNTER = REGISTER.register("booth_counter", () -> new BlockItem(Blocks.BOOTH_COUNTER.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_WALL = REGISTER.register("booth_wall", () -> new BlockItem(Blocks.BOOTH_WALL.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_WALL_GLASS = REGISTER.register("booth_wall_glass", () -> new BlockItem(Blocks.BOOTH_WALL_GLASS.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_CANOPY = REGISTER.register("booth_canopy", () -> new BlockItem(Blocks.BOOTH_CANOPY.get(), new Item.Properties()));
    public static final RegistryObject<Item> BOOTH_FASCIA = REGISTER.register("booth_fascia", () -> new BlockItem(Blocks.BOOTH_FASCIA.get(), new Item.Properties()));
    public static final RegistryObject<Item> COUNTRY_ADMIN = REGISTER.register("country_admin", () -> new BlockItem(Blocks.COUNTRY_ADMIN.get(), new Item.Properties()));
    public static final RegistryObject<Item> BORDER_MANAGEMENT = REGISTER.register("border_management", () -> new BlockItem(Blocks.BORDER_MANAGEMENT.get(), new Item.Properties()));
    public static final RegistryObject<Item> CONSOLE = REGISTER.register("operations_console", () -> new BlockItem(Blocks.CONSOLE.get(), new Item.Properties()));
    public static final RegistryObject<Item> CHECKPOINT_BUILDER = REGISTER.register("checkpoint_builder", () -> new io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder(new Item.Properties()));
    public static final RegistryObject<Item> PASSPORT = REGISTER.register("passport", () -> new ItemPassport(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> BORDER_RECEIPT = REGISTER.register("border_receipt", () -> new io.github.alexpitcher.borderlink.item.ItemReceipt(new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Item> QUEUE_POST = REGISTER.register("queue_post", () -> new BlockItem(Blocks.QUEUE_POST.get(), new Item.Properties()));
    public static final RegistryObject<Item> GLASS_PARTITION = REGISTER.register("glass_partition", () -> new BlockItem(Blocks.GLASS_PARTITION.get(), new Item.Properties()));
    public static final RegistryObject<Item> EGATE_STANDARD = REGISTER.register("egate_assembly", () -> new io.github.alexpitcher.borderlink.item.ItemEGateAssembly(new Item.Properties(), 1));
    public static final RegistryObject<Item> EGATE_ACCESSIBLE = REGISTER.register("egate_assembly_accessible", () -> new io.github.alexpitcher.borderlink.item.ItemEGateAssembly(new Item.Properties(), 2));
    public static final RegistryObject<Item> CHECKPOINT_DISPLAY = REGISTER.register("checkpoint_display", () -> new BlockItem(Blocks.CHECKPOINT_DISPLAY.get(), new Item.Properties()));
    public static final RegistryObject<Item> SECURITY_CEILING_LIGHT = REGISTER.register("security_ceiling_light", () -> new BlockItem(Blocks.SECURITY_CEILING_LIGHT.get(), new Item.Properties()));
    public static final RegistryObject<Item> SECURITY_SOUNDER = REGISTER.register("security_sounder", () -> new BlockItem(Blocks.SECURITY_SOUNDER.get(), new Item.Properties()));
    public static final RegistryObject<Item> SECURITY_BEACON = REGISTER.register("security_beacon", () -> new BlockItem(Blocks.SECURITY_BEACON.get(), new Item.Properties()));
    public static final RegistryObject<Item> FLAG_POLE = REGISTER.register("flag_pole", () -> new BlockItem(Blocks.FLAG_POLE.get(), new Item.Properties()));
    public static final RegistryObject<Item> FLAG_WALL = REGISTER.register("flag_wall", () -> new BlockItem(Blocks.FLAG_WALL.get(), new Item.Properties()));
    public static final RegistryObject<Item> DECOR_READER = REGISTER.register("decor_gate_reader", () -> new io.github.alexpitcher.borderlink.item.ItemDecor(Blocks.DECOR_READER.get(), new Item.Properties()));
    public static final java.util.Map<String, RegistryObject<Item>> FLOOR = floorItems();

    private static java.util.Map<String, RegistryObject<Item>> floorItems() {
        java.util.Map<String, RegistryObject<Item>> m = new java.util.LinkedHashMap<>();
        for (String k : Blocks.FLOOR_KINDS) m.put(k, REGISTER.register("floor_" + k, () -> new BlockItem(Blocks.FLOOR.get(k).get(), new Item.Properties())));
        return java.util.Collections.unmodifiableMap(m);
    }

    public static final java.util.Map<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Item>> STATION_BOARDS = stationBoards();

    private static java.util.Map<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Item>> stationBoards() {
        var m = new java.util.EnumMap<io.github.alexpitcher.borderlink.core.board.BoardStyle, RegistryObject<Item>>(io.github.alexpitcher.borderlink.core.board.BoardStyle.class);
        Blocks.STATION_BOARDS.forEach((s, b) -> m.put(s, REGISTER.register(s.blockId(), () -> new BlockItem(b.get(), new Item.Properties()))));
        return java.util.Collections.unmodifiableMap(m);
    }

    private Items() {}
}
