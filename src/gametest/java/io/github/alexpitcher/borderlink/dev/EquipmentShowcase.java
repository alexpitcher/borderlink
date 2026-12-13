package io.github.alexpitcher.borderlink.dev;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockConnecting;
import io.github.alexpitcher.borderlink.block.BlockDecorFlag;
import io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateDoorWide;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.BlockFloorMarking;
import io.github.alexpitcher.borderlink.block.DoorPart;
import io.github.alexpitcher.borderlink.block.LookNbt;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.gate.GateTimings;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.Look;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.data.PresetJson;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DEV ONLY (gametest source set, never shipped). {@code ./gradlew runClient -Pequipment} builds a small checkpoint with every piece
 * of issue #9's equipment (wide/compact/premium gates, queue barriers, partitions, floor markings, overhead displays, flags,
 * national branding for the seven bundled countries) and saves real-client screenshots to {@code run/}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class EquipmentShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.equipment");
    private static final int Y = -60;
    // lane origins: entry door column x, lateral origin z (cells run towards -z), all facing EAST
    private static final int LX = 10;
    private static final int WIDE_Z = 30, COMPACT_Z = 22, PREMIUM_Z = 14;
    private static final String[] PRESETS = {"france", "united_kingdom", "germany", "austria", "belgium", "ireland", "luxembourg"};

    private record Scene(String name, Runnable action, Runnable client, double[] eye, double[] target, int settleMs) {}

    private static final List<Scene> SCENES = new ArrayList<>();
    private static final Map<String, Country> COUNTRIES = new LinkedHashMap<>();
    private static int tick, joinedAt = -1, sceneIdx = -1;
    private static boolean worldRequested, built;
    private static long sceneStart, endAt;

    private EquipmentShowcase() {}

    private static double[] p(double x, double y, double z) { return new double[]{x, y, z}; }

    private static GateTimings timings(int processing, int door) { return new GateTimings(2400, 8, processing, door, 8, 2400, 10, 40, 2400); }

    // ------------------------------------------------------------------ the build

    private static BlockState door(Direction f, int kind, int l) {
        return switch (kind) {
            case 1 -> Blocks.GATE_DOOR_COMPACT.get().defaultBlockState().setValue(BlockGateDoor.FACING, f);
            case 2 -> Blocks.GATE_DOOR_PREMIUM.get().defaultBlockState().setValue(BlockGateDoor.FACING, f);
            case 3 -> Blocks.GATE_DOOR_WIDE.get().defaultBlockState().setValue(BlockGateDoor.FACING, f).setValue(BlockGateDoorWide.PART, l == 0 ? DoorPart.RIGHT : DoorPart.LEFT);
            default -> Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, f);
        };
    }

    private static void lane(ServerLevel level, int z0, int kind, int width, String checkpoint) {
        Direction f = Direction.EAST;
        for (int l = 0; l < width; l++) {
            level.setBlockAndUpdate(new BlockPos(LX, Y, z0 - l), door(f, kind, l));
            level.setBlockAndUpdate(new BlockPos(LX + 3, Y, z0 - l), door(f, kind, l));
        }
        BlockPos reader = new BlockPos(LX, Y, z0 + 1);
        level.setBlockAndUpdate(reader, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, f)
                .setValue(BlockGateReader.DOORS_LEFT, true).setValue(BlockGateReader.WIDTH, width));
        ((BlockEntityGateReader) level.getBlockEntity(reader)).bind(checkpoint);
        // overhead indicator over the lane's first column, between the door lines
        level.setBlockAndUpdate(new BlockPos(LX + 1, Y + 4, z0), Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState().setValue(BlockCheckpointDisplay.FACING, f));
    }

    private static void build(MinecraftServer s) {
        ServerLevel level = s.overworld();
        level.setDayTime(6000);
        BorderLinkData data = BorderLinkData.get(s);
        var defs = ExampleData.load().definitions();
        var countries = new HashMap<>(defs.countries());
        for (String n : PRESETS) {
            try (var in = EquipmentShowcase.class.getResourceAsStream("/data/borderlink/borderlink/presets/" + n + ".json")) {
                Map<String, JsonElement> files = Map.of("borderlink:" + n, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
                for (var pr : PresetJson.parse(files, "datapack").presets()) { countries.put(pr.id(), pr.country()); COUNTRIES.put(n, pr.country()); }
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        }
        var cps = new HashMap<>(defs.checkpoints());
        // category showcase: one real checkpoint per national authority (entry control by the destination), with real eligibility
        String from = "borderlink_example:borealis";
        for (String n : PRESETS) {
            Country c = COUNTRIES.get(n);
            java.util.Set<String> eligible = switch (n) {
                case "france", "united_kingdom", "ireland", "luxembourg" -> java.util.Set.of(c.id());
                case "belgium" -> java.util.Set.of(c.id(), COUNTRIES.get("luxembourg").id());
                default -> java.util.Set.<String>of();   // Germany, Austria: all passports
            };
            cps.put("showcase:to_" + n, new io.github.alexpitcher.borderlink.core.model.Checkpoint("showcase:to_" + n, "To " + c.displayName(), from, c.id(), c.id(), eligible, false));
        }
        data.setDefinitions(new Definitions(countries, cps));
        // clear the stage
        for (int x = 0; x <= 40; x++) for (int z = 0; z <= 60; z++) for (int y = Y; y <= Y + 8; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        for (int x = 0; x <= 40; x++) for (int z = 0; z <= 60; z++) level.setBlockAndUpdate(new BlockPos(x, Y - 1, z), net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState());
        // a polished-concrete floor strip under the lanes for contrast
        for (int x = 2; x <= 20; x++) for (int z = 10; z <= 36; z++) level.setBlockAndUpdate(new BlockPos(x, Y - 1, z), net.minecraft.world.level.block.Blocks.GRAY_CONCRETE.defaultBlockState());
        lane(level, WIDE_Z, 3, 2, "borderlink_example:borealis_to_aurelia");
        lane(level, COMPACT_Z, 1, 1, "borderlink_example:borealis_to_aurelia");
        lane(level, PREMIUM_Z, 2, 1, "borderlink_example:borealis_to_aurelia");
        // two more single lanes at the tightest real pitch (door cell + reader cell = 2 columns): signs two columns apart clear each other
        lane(level, PREMIUM_Z - 2, 1, 1, "borderlink_example:borealis_to_aurelia");
        lane(level, PREMIUM_Z - 4, 1, 1, "borderlink_example:borealis_to_aurelia");
        // station roof: a plain concrete soffit over the three lanes (the overhead signs hang from it) on columns at both ends
        var roof = net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = 7; x <= 15; x++) for (int z = PREMIUM_Z - 6; z <= WIDE_Z + 6; z++) level.setBlockAndUpdate(new BlockPos(x, Y + 5, z), roof);
        for (int z : new int[]{11, 18, 26, 36}) for (int x : new int[]{7, 15}) for (int y = Y; y <= Y + 4; y++)
            level.setBlockAndUpdate(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.QUARTZ_PILLAR.defaultBlockState());
        // queue corridor in front of the wide lane: posts every 2 blocks with belts, glass partition along the reader side
        for (int x = 3; x <= 9; x++) for (int z : new int[]{WIDE_Z + 3, WIDE_Z - 3}) {
            level.setBlockAndUpdate(new BlockPos(x, Y, z), (x % 2 == 1 ? Blocks.QUEUE_POST : Blocks.QUEUE_POST).get().defaultBlockState());
        }
        for (int x = 10; x <= 13; x++) level.setBlockAndUpdate(new BlockPos(x, Y, WIDE_Z + 3), Blocks.GLASS_PARTITION.get().defaultBlockState());
        for (int x = 3; x <= 9; x++) {
            // keep every piece connected by re-placing so neighbour state is right
            level.setBlockAndUpdate(new BlockPos(x, Y, WIDE_Z + 3), Blocks.QUEUE_POST.get().defaultBlockState());
        }
        BlockState arrow = Blocks.FLOOR.get("arrow").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST);
        for (int x : new int[]{4, 6}) for (int z : new int[]{WIDE_Z, WIDE_Z - 1}) level.setBlockAndUpdate(new BlockPos(x, Y, z), arrow);
        level.setBlockAndUpdate(new BlockPos(8, Y, WIDE_Z), Blocks.FLOOR.get("stop_line").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(8, Y, WIDE_Z - 1), Blocks.FLOOR.get("stop_line").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(7, Y, WIDE_Z + 2), Blocks.FLOOR.get("accessible_bay").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(5, Y, COMPACT_Z), Blocks.FLOOR.get("chevrons").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(7, Y, COMPACT_Z), Blocks.FLOOR.get("wait_corners").get().defaultBlockState().setValue(BlockFloorMarking.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(16, Y, 30), Blocks.DECOR_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST));
        // flags: freestanding poles for each bundled country (territory-driven), wall flags on a plinth wall
        String dim = EquipmentSync.dimensionOf(level);
        var actor = new TerritoryService.Actor(new UUID(1, 2), "showcase", true);
        List<Edit> edits = new ArrayList<>();
        int i = 0;
        for (String n : PRESETS) {
            int z = 40 + i * 3;
            edits.add(new Edit.Add("borderlink:" + n, dim, Rect.ofCorners(22, z - 1, 24, z + 1)));
            i++;
        }
        for (int k = 0; k < 3; k++) edits.add(new Edit.Add("borderlink:" + PRESETS[k], dim, Rect.ofCorners(28, 41 + k * 5, 29, 43 + k * 5)));
        TerritoryService.applyEdits(data, actor, data.territory().map().revision(), edits, 1L);
        i = 0;
        for (String n : PRESETS) {
            int z = 40 + i * 3;
            level.setBlockAndUpdate(new BlockPos(23, Y, z), Blocks.FLAG_POLE.get().defaultBlockState().setValue(BlockDecorFlag.FACING, Direction.SOUTH));
            i++;
        }
        // wall flags on a stone-brick wall along x=30
        for (int z = 40; z <= 58; z++) for (int y = Y; y <= Y + 4; y++) level.setBlockAndUpdate(new BlockPos(30, y, z), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
        for (int k = 0; k < 3; k++) level.setBlockAndUpdate(new BlockPos(29, Y + 2, 42 + k * 5), Blocks.FLAG_WALL.get().defaultBlockState().setValue(BlockDecorFlag.FACING, Direction.WEST));
        level.setBlockAndUpdate(new BlockPos(5, Y, 12), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        ServerPlayer pl = s.getPlayerList().getPlayers().get(0);
        pl.getInventory().clearContent();
        var country = data.definitions().country("borderlink_example:borealis").orElseThrow();
        var r = Issuance.admin(data.passports(), country, pl.getUUID(), pl.getGameProfile().getName(), level.getGameTime(), UUID.randomUUID());
        pl.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
    }

    private static void tapLane0(MinecraftServer s) {
        if (s.overworld().getBlockEntity(new BlockPos(LX + 3, Y, 44)) instanceof BlockEntityGateReader be) be.tap(s.getPlayerList().getPlayers().get(0));
    }

    /** Taps the reader of bank lane k (pitch 3). */
    private static void tapLane(MinecraftServer s, int k) {
        if (s.overworld().getBlockEntity(new BlockPos(LX + 3, Y, 44 + 3 * k)) instanceof BlockEntityGateReader be) be.tap(s.getPlayerList().getPlayers().get(0));
    }

    private static void tapWide(MinecraftServer s) {
        if (s.overworld().getBlockEntity(new BlockPos(LX, Y, WIDE_Z + 1)) instanceof BlockEntityGateReader be) be.tap(s.getPlayerList().getPlayers().get(0));
    }

    /** Client-only: show a national look on the wide lane's reader, doors and overhead display (rendering showcase of branding). */
    private static Runnable brand(String preset) {
        return () -> {
            Country c = COUNTRIES.get(preset);
            if (c == null) return;
            brandLook(Look.of(c));
        };
    }

    /** FORCED presentation of an arbitrary look (languages/colours) on the wide lane. */
    private static Runnable brandCustom(String name, String code, java.util.List<String> languages) {
        return () -> brandLook(new Look(name, code, 0x2A6FDB, languages, COUNTRIES.get("france").flag()));
    }

    private static void brandLook(Look look) {
        {
            var level = Minecraft.getInstance().level;
            if (level.getBlockEntity(new BlockPos(LX, Y, WIDE_Z + 1)) instanceof BlockEntityGateReader r) {
                var tag = r.getUpdateTag();
                tag.put("look", LookNbt.write(look));
                r.handleUpdateTag(tag);
            }
            if (level.getBlockEntity(new BlockPos(LX + 1, Y + 4, WIDE_Z)) instanceof BlockEntityCheckpointDisplay d) {
                var tag = new net.minecraft.nbt.CompoundTag();
                tag.putString("state", "AVAILABLE");
                tag.put("look", LookNbt.write(look));
                d.handleUpdateTag(tag);
            }
            for (int x : new int[]{LX, LX + 3}) for (int l = 0; l < 2; l++) {
                if (level.getBlockEntity(new BlockPos(x, Y, WIDE_Z - l)) instanceof BlockEntityGateDoor dr) dr.handleUpdateTag(accentTag(look.colour()));
            }
        }
    }

    private static net.minecraft.nbt.CompoundTag accentTag(int rgb) {
        var t = new net.minecraft.nbt.CompoundTag();
        t.putInt("accent", rgb);
        return t;
    }

    private static Runnable overhead(String state) {
        return () -> {
            var level = Minecraft.getInstance().level;
            if (level.getBlockEntity(new BlockPos(LX + 1, Y + 4, WIDE_Z)) instanceof BlockEntityCheckpointDisplay d) {
                var tag = new net.minecraft.nbt.CompoundTag();
                tag.putString("state", state);
                d.handleUpdateTag(tag);
            }
        };
    }

    /** Real states on the neighbouring lanes: emergency (a powered neighbour, as a redstone alarm would do) on the compact lane. A technical FAULT cannot be produced from the showcase (it needs a broken controller), so fault is only shown as a labelled forced presentation.  */
    private static void setupStates(MinecraftServer s) {
        ServerLevel level = s.overworld();
        level.setBlockAndUpdate(new BlockPos(LX, Y - 1, COMPACT_Z + 1), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(8, Y, COMPACT_Z + 2), Blocks.PASSPORT_KIOSK.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockPassportKiosk.FACING, Direction.EAST));
    }

    /** The player has no passport: a real refusal at the wide lane. */
    private static void tapWideWithoutPassport() {
        MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
        s.getPlayerList().getPlayers().get(0).getInventory().clearContent();
        tapWide(s);
    }

    /** Real states on the three tight lanes: the premium lane (z=PREMIUM_Z) emergency via a powered neighbour, the z-2 lane closed by the BMS, z-4 idle. */
    private static void setupTight(MinecraftServer s) {
        s.overworld().setBlockAndUpdate(new BlockPos(LX, Y - 1, PREMIUM_Z + 1), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
    }

    /** Four signs on a free slab, one per direction of travel, plus a stone block in the east sign's overhanging wing (obstruction case). Unlinked: geometry only. */
    private static void setupFacings(MinecraftServer s) {
        ServerLevel level = s.overworld();
        var slab = net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = 31; x <= 46; x++) for (int z = 34; z <= 48; z++) level.setBlockAndUpdate(new BlockPos(x, Y + 5, z), slab);
        int y = Y + 4;
        var sign = Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState();
        level.setBlockAndUpdate(new BlockPos(33, y, 36), sign.setValue(BlockCheckpointDisplay.FACING, Direction.NORTH)); // screen faces +z
        level.setBlockAndUpdate(new BlockPos(33, y, 46), sign.setValue(BlockCheckpointDisplay.FACING, Direction.SOUTH)); // screen faces -z
        level.setBlockAndUpdate(new BlockPos(45, y, 41), sign.setValue(BlockCheckpointDisplay.FACING, Direction.EAST));  // screen faces -x
        level.setBlockAndUpdate(new BlockPos(36, y, 41), sign.setValue(BlockCheckpointDisplay.FACING, Direction.WEST));  // screen faces +x
        // obstruction: a sign whose overhanging wing runs into a solid block at the same height
        level.setBlockAndUpdate(new BlockPos(40, y, 36), sign.setValue(BlockCheckpointDisplay.FACING, Direction.NORTH));
        level.setBlockAndUpdate(new BlockPos(41, y, 36), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
    }

    /** BL_BANK_KIND: 0 standard, 1 compact, 2 premium. Four adjacent chamber-layout lanes (pitch 2: neighbours share one glass wall), real assembly + side panels. */
    private static void setupBank(MinecraftServer s, int kind) {
        ServerLevel level = s.overworld();
        for (int x = 4; x <= 20; x++) for (int z = 38; z <= 58; z++) {
            level.setBlockAndUpdate(new BlockPos(x, Y - 1, z), net.minecraft.world.level.block.Blocks.GRAY_CONCRETE.defaultBlockState());
            for (int y = Y; y <= Y + 6; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            if (x >= 8 && x <= 15 && z >= 41 && z <= 53) level.setBlockAndUpdate(new BlockPos(x, Y + 5, z), net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
        Direction f = Direction.EAST;
        String[] cps = {"showcase:to_france", "showcase:to_united_kingdom", "showcase:to_germany", "showcase:to_ireland"};
        // four adjacent e-gate assemblies, each placed by the one-item placer exactly as a player would (pitch 3: two wall columns per lane)
        for (int k = 0; k < 4; k++) {
            int z = 43 + Integer.parseInt(System.getenv().getOrDefault("BL_PITCH", "3")) * k;   // 2 = the minimum pitch with shared dividers
            BlockPos reader = io.github.alexpitcher.borderlink.item.ItemEGateAssembly.place(level, new BlockPos(LX, Y, z), f, 1);
            ((BlockEntityGateReader) level.getBlockEntity(reader)).bind(cps[k]);
            level.setBlockAndUpdate(new BlockPos(LX + 1, Y + 4, z), Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState().setValue(BlockCheckpointDisplay.FACING, f));
        }
        // close the bank's two outer edges like a real installation would: the first lane's other side is sealed by sealSides too
    }

    private static Runnable kioskLook() { return kioskLook("france"); }

    private static Runnable kioskLook(String preset) {
        return () -> {
            Country c = COUNTRIES.get(preset);
            if (c == null) return;
            kioskShow(Look.of(c));
        };
    }

    /** FORCED presentation: a custom country (long mixed-script name, a language with no bundled file) on the kiosk's client display. */
    private static Runnable kioskCustom() {
        return () -> kioskShow(new Look("Республика Аврелия 日本語 Kingdom of Extraordinarily Long Names", "XX", 0x2A6FDB, java.util.List.of("ru", "ja", "en"),
                COUNTRIES.get("france").flag()));
    }

    /** FORCED presentation: a short CJK name plus a Greek one (vanilla fallback glyphs), languages with no bundled file. */
    private static Runnable kioskCjk() {
        return () -> kioskShow(new Look("日本国 Ελλάδα", "JP", 0xBC002D, java.util.List.of("ja", "en"), COUNTRIES.get("france").flag()));
    }

    private static Runnable kioskUnassigned() { return () -> kioskShow(null); }

    private static void kioskShow(Look look) {
        var level = Minecraft.getInstance().level;
        if (level.getBlockEntity(new BlockPos(8, Y, COMPACT_Z + 2)) instanceof io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk k) {
            var tag = new net.minecraft.nbt.CompoundTag();
            if (look != null) tag.put("look", LookNbt.write(look));
            k.handleUpdateTag(tag);
        }
    }

    /** Real administrator closure through the same BMS ledger the dashboard uses. */
    private static void setOps(net.minecraft.world.level.block.entity.BlockEntity unused, boolean closed) { setOpsAt(WIDE_Z, closed); }

    private static void setOpsAt(int laneZ, boolean closed) {
        MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
        if (s.overworld().getBlockEntity(new BlockPos(LX, Y, laneZ + 1)) instanceof BlockEntityGateReader be) {
            BorderLinkData.get(s).bms().setOps(be.equipmentId(), closed ? io.github.alexpitcher.borderlink.core.border.BmsState.Ops.CLOSED
                    : io.github.alexpitcher.borderlink.core.border.BmsState.Ops.NORMAL, "showcase", System.currentTimeMillis());
        }
    }

    /** Real server-side configuration of one showcase lane: its checkpoint (governing country, eligibility) and lane number. */
    private static Runnable bindLane(int laneZ, String checkpoint, String label) {
        return () -> {
            MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
            s.execute(() -> {
                if (s.overworld().getBlockEntity(new BlockPos(LX, Y, laneZ + 1)) instanceof BlockEntityGateReader be) {
                    be.bind(checkpoint);
                    be.setLaneLabel(label);
                }
            });
        };
    }

    private static void sc(String name, Runnable action, double[] eye, double[] target, int ms) { SCENES.add(new Scene(name, action, null, eye, target, ms)); }

    private static void scc(String name, Runnable client, double[] eye, double[] target, int ms) { SCENES.add(new Scene(name, () -> {}, client, eye, target, ms)); }

    /** BL_SCENES=prefix keeps only the warm-up and the scenes whose name starts with it (a quick evidence run). */
    private static void filterScenes() {
        String only = System.getenv("BL_SCENES");
        if (only == null || only.isEmpty() || only.equals("anim") || only.equals("bank") || only.equals("cat") || only.equals("chamber") || only.equals("dividers") || only.equals("doors") || only.equals("lux") || only.equals("noentry")) return;   // those build their own scene lists
        SCENES.removeIf(sc -> !sc.name().startsWith("e00_") && !sc.name().startsWith(only) && !sc.name().startsWith("o1_reset"));
    }

    private static void scenes() {
        double wz = WIDE_Z - 0.5;
        if ("dividers".equals(System.getenv("BL_SCENES"))) {
            // four lanes at pitch 2 (BL_PITCH=2): roof removed for the top-down, then eye-level frames of the shared dividers
            sc("v0_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(70, 16)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("v1_setup", () -> {
                var srv = Minecraft.getInstance().getSingleplayerServer();
                setupBank(srv, 0);
                for (int x = 8; x <= 15; x++) for (int z = 41; z <= 53; z++) srv.overworld().setBlockAndUpdate(new BlockPos(x, Y + 5, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }, p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("v2_topdown", () -> {}, p(12.0, -48.0, 46.5), p(12.0, -60.0, 46.55), 1500);
            sc("v3_oblique_entry", () -> {}, p(6.5, -57.6, 41.0), p(11.5, -59.0, 46.0), 1200);
            sc("v4_oblique_exit", () -> {}, p(18.5, -57.6, 41.0), p(12.5, -59.0, 46.0), 1200);
            sc("v5_chamber_view", () -> {}, p(11.8, -58.38, 44.5), p(12.5, -59.0, 45.6), 1200);
            return;
        }
        if ("doors".equals(System.getenv("BL_SCENES"))) {
            // the real player walks lane 2 (Germany): approach, entry opens, chamber, entry closes, scan, exit opens. Camera = the player's own eyes, looking along the lane.
            double ey = -58.38;
            sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(70, 16)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("d0_setup", () -> setupBank(Minecraft.getInstance().getSingleplayerServer(), 0), p(6.5, ey, 49.5), p(14, -58.9, 49.5), 2500);
            double[] xs = {7.5, 8.5, 9.3, 9.9, 10.5, 11.0, 11.5, 12.2};
            for (int i = 0; i < xs.length; i++) { final double x = xs[i]; sc("d" + (i + 1) + "_walk", () -> {}, p(x, ey, 49.5), p(14, -58.9, 49.5), 700); }
            sc("d9_tap", () -> tapLane(Minecraft.getInstance().getSingleplayerServer(), 2), p(12.2, ey, 49.5), p(14, -58.9, 49.5), 500);
            for (int i = 10; i <= 24; i++) sc("d" + i + "_wait", () -> {}, p(12.2, ey, 49.5), p(14, -58.9, 49.5), 350);
            return;
        }
        if ("lux".equals(System.getenv("BL_SCENES"))) {
            // Luxembourg across every surface that draws a flag (pole, reader screen, kiosk, overhead sign); the pole flags row is the real territory-driven build
            double[] rEye = p(8.6, -58.3, 31.5), rTo = p(10.5, -58.6, 31.5), kEye = p(6.9, -58.3, COMPACT_Z + 2.5), kTo = p(8.5, -58.5, COMPACT_Z + 2.5);
            sc("l0_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(70, 16)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("l1_pole_row", () -> {}, p(19.5, -57.6, 38), p(23, -58.4, 46), 1500);
            sc("l2_pole_lux_close", () -> {}, p(20.5, -57.6, 57.0), p(23, -57.4, 58.0), 1500);
            for (int i = 0; i < 5; i++) sc("l2w" + i + "_wave", () -> {}, p(20.5, -57.6, 57.0), p(23, -57.4, 58.0), 350);   // same view, 350 ms apart: the cloth must move
            sc("l3_pole_lux_close_side", () -> {}, p(21.0, -57.4, 60.0), p(23, -57.4, 58.4), 1500);
            scc("l4_reader_lux", brand("luxembourg"), rEye, rTo, 1500);
            scc("l5_kiosk_lux", kioskLook("luxembourg"), kEye, kTo, 1500);
            scc("l6_overhead_lux", brand("luxembourg"), p(7.5, -58.38, WIDE_Z - 0.5), p(11.5, -56.0, WIDE_Z - 0.5), 1500);
            return;
        }
        if ("chamber".equals(System.getenv("BL_SCENES"))) {
            // the real player stands inside lane 2's chamber (checkpoint showcase:to_germany accepts the Borealis passport the showcase issues; east travel; chamber cells x=11,12 at z=49; the scanner is in the +z wall piece (12,50) before the exit door at x=13)
            double ey = -58.38;
            sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(2600, 10)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("c0_setup", () -> {
                var srv = Minecraft.getInstance().getSingleplayerServer();
                setupBank(srv, 0);
                for (int x = 8; x <= 15; x++) for (int z = 41; z <= 53; z++) srv.overworld().setBlockAndUpdate(new BlockPos(x, Y + 5, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }, p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("c1_topdown", () -> {}, p(12.0, -50.0, 49.6), p(12.0, -60.0, 49.62), 1500);
            sc("c2_enter_chamber", () -> {}, p(11.5, ey, 49.5), p(14.0, -58.9, 49.5), 3500);
            // BL_VIEW=close: the passenger turns to the scanner; wide (default): looking diagonally so scanner and the closed exit barrier share the frame
            boolean close = "close".equals(System.getenv("BL_VIEW"));
            var eye = close ? p(11.9, ey, 49.4) : p(11.6, ey, 49.4);
            var tgt = close ? p(12.5, -59.0, 50.5) : p(13.2, -59.0, 50.2);
            sc("c3_fp_forward", () -> {}, p(12.3, ey, 49.5), p(14.0, -58.9, 49.5), 1000);
            sc("c4_fp_scanner", () -> {}, eye, tgt, 1000);
            sc("c5_tap", () -> tapLane(Minecraft.getInstance().getSingleplayerServer(), 2), eye, tgt, 400);
            for (int i = 6; i <= 24; i++) sc("c" + String.format("%02d", i) + "_scan", () -> {}, eye, tgt, 450);
            return;
        }
        if ("noentry".equals(System.getenv("BL_SCENES"))) {
            // an overhead display hung over the exit end of lane 0 but facing the other way (placed like the entrance one): it reads "no entry"; the entrance one keeps the lane's real state
            sc("n0_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(70, 16)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("n1_setup", () -> {
                var srv = Minecraft.getInstance().getSingleplayerServer();
                setupBank(srv, 0);
                srv.overworld().setBlockAndUpdate(new BlockPos(LX + 3, Y + 4, 43), Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState().setValue(BlockCheckpointDisplay.FACING, Direction.WEST));
            }, p(19.0, -58.0, 43.5), p(13.5, -56.2, 43.5), 3000);
            sc("n2_exit_side_5m", () -> {}, p(18.5, -58.38, 43.5), p(13.5, -56.2, 43.5), 1500);
            sc("n3_exit_side_3m", () -> {}, p(16.5, -58.38, 43.5), p(13.5, -56.2, 43.5), 1500);
            sc("n4_entrance_side_3m", () -> {}, p(7.5, -58.38, 43.5), p(11.5, -56.2, 43.5), 1500);
            return;
        }
        if ("bank".equals(System.getenv("BL_SCENES"))) {
            int kind = Integer.parseInt(System.getenv().getOrDefault("BL_BANK_KIND", "0"));
            sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("b0_setup", () -> setupBank(Minecraft.getInstance().getSingleplayerServer(), kind), p(2.5, -58.3, 52), p(11, -59.0, 48), 2500);
            sc("b1_front_entry_4m", () -> {}, p(5.5, -58.4, 46.5), p(11.5, -59.0, 47.0), 1200);
            sc("b2_front_entry_8m", () -> {}, p(1.5, -57.8, 47.0), p(11.5, -59.0, 47.0), 1200);
            sc("b3_oblique_entry", () -> {}, p(6.0, -57.6, 40.5), p(11.5, -59.0, 47.5), 1200);
            sc("b4_oblique_exit", () -> {}, p(19.0, -57.6, 40.5), p(11.5, -59.0, 47.5), 1200);
            sc("b5_exit_front", () -> {}, p(18.5, -58.4, 47.0), p(11.5, -59.0, 47.0), 1200);
            sc("b6_side_along_bank", () -> {}, p(11.5, -57.8, 38.6), p(11.5, -59.0, 49.0), 1200);
            sc("b7_inside_chamber", () -> {}, p(10.8, -58.3, 44.5), p(12.5, -58.9, 46.0), 1200);
            sc("b8_reader_closeup", () -> {}, p(15.0, -58.0, 44.0), p(13.5, -58.8, 45.5), 1200);
            sc("b9_top_down", () -> {}, p(11.5, -53.0, 47.0), p(11.5, -60.0, 47.2), 1200);
            return;
        }
        if ("anim".equals(System.getenv("BL_SCENES"))) {
            double[] eye = p(8.6, -57.6, WIDE_Z + 2.6), tgt = p(10.5, -58.9, WIDE_Z + 1.5);
            sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), eye, tgt, 2500);
            sc("a0_before", () -> {}, eye, tgt, 600);
            sc("a1_tap", () -> tapWide(Minecraft.getInstance().getSingleplayerServer()), eye, tgt, 120);
            for (int i = 2; i <= 9; i++) sc("a" + i + "_frame", () -> {}, eye, tgt, 150);
            return;
        }
        if ("cat".equals(System.getenv("BL_SCENES"))) {
            double eyc = -58.38;
            sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), p(2.5, -58.3, wz + 6), p(11, -59.0, wz), 2500);
            int n = 0;
            for (String c : PRESETS) {
                n++;
                String id = c.substring(0, 2);
                sc("c1_" + c + "_wide_3m", bindLane(WIDE_Z, "showcase:to_" + c, "0" + n), p(7.5, eyc, wz), p(11.5, -56.0, wz), 1800);
                sc("c2_" + c + "_wide_6m", () -> {}, p(4.5, eyc, wz), p(11.5, -56.8, wz), 900);
                sc("c2_" + c + "_wide_10m", () -> {}, p(0.5, eyc, wz), p(11.5, -57.0, wz), 900);
            }
            // a single-door lane (two columns) at 3 and 6 m, France and UK
            sc("c3_fr_single_3m", bindLane(COMPACT_Z, "showcase:to_france", "02"), p(7.5, eyc, COMPACT_Z - 0.5), p(11.5, -56.0, COMPACT_Z - 0.5), 1800);
            sc("c3_gb_single_3m", bindLane(COMPACT_Z, "showcase:to_united_kingdom", "02"), p(7.5, eyc, COMPACT_Z - 0.5), p(11.5, -56.0, COMPACT_Z - 0.5), 1800);
            sc("c3_gb_single_6m", () -> {}, p(4.5, eyc, COMPACT_Z - 0.5), p(11.5, -56.8, COMPACT_Z - 0.5), 900);
            sc("c3_gb_single_10m", () -> {}, p(0.5, eyc, COMPACT_Z - 0.5), p(11.5, -57.0, COMPACT_Z - 0.5), 900);
            // no lane number configured: the number is simply absent
            sc("c4_gb_wide_no_number", bindLane(WIDE_Z, "showcase:to_united_kingdom", ""), p(7.5, eyc, wz), p(11.5, -56.0, wz), 1800);
            // real non-open states keep their symbol and wording; the category decoration steps aside
            sc("c5_gb_wide_closed", () -> { bindLane(WIDE_Z, "showcase:to_united_kingdom", "01").run(); setOpsAt(WIDE_Z, true); }, p(7.5, eyc, wz), p(11.5, -56.0, wz), 1800);
            sc("c5_gb_wide_open_again", () -> setOpsAt(WIDE_Z, false), p(7.5, eyc, wz), p(11.5, -56.0, wz), 1500);
            // a lane number that is not unique is withheld (two lanes carry 05)
            sc("c6_duplicate_number_withheld", () -> { bindLane(WIDE_Z, "showcase:to_united_kingdom", "05").run(); bindLane(COMPACT_Z, "showcase:to_united_kingdom", "05").run(); }, p(7.5, eyc, wz), p(11.5, -56.0, wz), 1800);
            return;
        }
        sc("e00_warmup", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), p(2.5, -58.3, wz + 6), p(11, -59.0, wz), 2500);
        // approach series at eye height (same FOV/lighting each time): real controller states, nothing forced on the client
        double ey = -58.38;
        for (int d : new int[]{3, 6, 10}) sc("r1_idle_" + d + "m", () -> {}, p(10.5 - d, ey, wz), p(11.5, d == 3 ? -57.7 : -58.2, wz), 1300);
        for (int d : new int[]{3, 6, 10}) sc("r2_closed_" + d + "m", d == 3 ? () -> setOps(null, true) : () -> {}, p(10.5 - d, ey, wz), p(11.5, d == 3 ? -57.7 : -58.2, wz), 1300);
        sc("r2_closed_screen_close", () -> {}, p(8.8, ey, wz + 0.5), p(11.0, -57.0, wz), 1000);
        for (int d : new int[]{3, 6, 10}) sc("r3_open_again_" + d + "m", d == 3 ? () -> setOps(null, false) : () -> {}, p(10.5 - d, ey, wz), p(11.5, d == 3 ? -57.7 : -58.2, wz), 1300);
        for (int d : new int[]{3, 6, 10}) sc("r4_refused_no_passport_" + d + "m", d == 3 ? () -> tapWideWithoutPassport() : () -> {}, p(10.5 - d, ey, wz), p(11.5, d == 3 ? -57.7 : -58.2, wz), 1500);
        sc("e01_station_overview", () -> {}, p(1.5, -55.5, wz + 8), p(11, -59.2, wz - 4), 1500);
        sc("e02_wide_gate_player_scale_front", () -> {}, p(6.5, -58.4, wz), p(10.5, -59.0, wz), 1200);
        sc("e03_wide_gate_oblique", () -> {}, p(7.5, -57.8, wz + 4.5), p(10.5, -59.0, wz), 1200);
        sc("e04_wide_gate_housing_detail", () -> {}, p(9.0, -58.6, wz + 1.2), p(10.5, -59.2, wz + 0.2), 1000);
        sc("e05_overhead_available", () -> {}, p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        sc("e06_overhead_closeup", () -> {}, p(8.6, -56.1, wz), p(11.5, -56.0, wz), 1200);
        sc("e07_scan_deck_and_reader", () -> {}, p(8.3, -57.8, wz + 2.8), p(10.5, -59.0, wz + 1.5), 1200);
        // real traversal through the wide gate with slowed doors: opening sequence
        sc("e10_wide_pre_tap", () -> BorderLinkConfig.overrideTimingsForTests(timings(20, 80)), p(6.5, -58.4, wz), p(10.5, -59.0, wz), 1500);
        sc("e11_wide_opening_early", () -> tapWide(net.minecraft.client.Minecraft.getInstance().getSingleplayerServer()), p(6.5, -58.4, wz), p(10.5, -59.0, wz), 1650);
        sc("e12_wide_opening_mid", () -> {}, p(6.5, -58.4, wz), p(10.5, -59.0, wz), 700);
        sc("e13_wide_opening_late", () -> {}, p(6.5, -58.4, wz), p(10.5, -59.0, wz), 700);
        sc("e14_wide_open_oblique", () -> {}, p(7.5, -57.8, wz + 4.5), p(10.5, -59.0, wz), 2200);
        // real "Wait" (the lane is processing a passenger), front view
        sc("o0_real_wait_front_3m", () -> tapWide(Minecraft.getInstance().getSingleplayerServer()), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("e15_overhead_in_use", overhead("IN_USE"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        scc("e16_overhead_closed", overhead("CLOSED"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        scc("e17_overhead_fault", overhead("FAULT"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        scc("e18_overhead_emergency", overhead("EMERGENCY"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        scc("e19_overhead_unlinked", overhead("UNLINKED"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        sc("e20_compact_gate", () -> {}, p(5.0, -58.4, COMPACT_Z - 0.5), p(11, -59.2, COMPACT_Z - 0.5), 1200);
        sc("e21_premium_gate", () -> {}, p(5.0, -58.4, PREMIUM_Z - 0.5), p(11, -59.2, PREMIUM_Z - 0.5), 1200);
        sc("e22_three_styles_side_by_side", () -> {}, p(2.0, -56.0, 24), p(11, -59.2, 21), 1200);
        sc("e30_queue_and_floor_markings", () -> {}, p(0.8, -57.2, wz + 1), p(8, -60, wz), 1200);
        sc("e31_queue_barriers_close", () -> {}, p(4.0, -58.6, wz + 5.0), p(6.0, -59.4, wz + 3), 1200);
        sc("e32_glass_partition", () -> {}, p(12.0, -58.6, wz + 6.5), p(11.5, -59.0, wz + 3), 1200);
        sc("e33_decor_reader", () -> {}, p(14.5, -58.6, 31.5), p(16.5, -59.2, 30.5), 1200);
        for (String n : PRESETS) scc("e4_brand_" + n, brand(n), p(6.5, -58.0, wz + 2.5), p(10.5, -58.9, wz), 1400);
        scc("e5_brand_overhead_gb", brand("united_kingdom"), p(6.5, -56.8, wz), p(11.5, -56.0, wz), 1200);
        sc("e60_flags_freestanding_row", () -> {}, p(19.5, -57.6, 38), p(23, -58.4, 46), 1500);
        sc("e61_flag_fr", () -> {}, p(23.0, -58.3, 36.2), p(23.5, -58.6, 40), 1200);
        sc("e62_flag_wall_row", () -> {}, p(24.5, -58.0, 46), p(29.5, -58.0, 49), 1500);
        // ---- overhead sign (concept A) evidence -----------------------------------------------------------------------------
        // idle/real front and oblique at 3 / 6 / 10 blocks (the sign is two blocks wide, centred on x=11.5; oblique = 2.5 blocks to the side)
        sc("o9_close_front_1m", () -> {}, p(9.6, -57.1, wz), p(11.5, -56.0, wz), 500);
        sc("o1_reset", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), p(2.5, ey, wz), p(11.5, -56.0, wz), 3000);
        // lane-width fit (span): the wide lane's sign is 3 columns, the single lanes' signs 2; all real, linked states
        sc("w1_wide_front_5m", () -> {}, p(6.5, ey, wz), p(11.5, -56.0, wz), 1200);
        sc("w2_wide_front_3m", () -> {}, p(8.5, ey, wz), p(11.5, -56.0, wz), 1200);
        sc("w3_wide_oblique", () -> {}, p(6.0, -57.6, wz + 4.0), p(11.5, -57.0, wz - 1), 1200);
        sc("w4_wide_and_single_lanes", () -> {}, p(4.0, -56.8, 26.0), p(11.5, -57.0, 25.5), 1200);
        sc("w5_single_lane_front", () -> {}, p(6.5, ey, COMPACT_Z - 0.5), p(11.5, -56.0, COMPACT_Z - 0.5), 1200);
        scc("w7_FORCED_flag_france_5m", brand("france"), p(6.5, ey, wz), p(11.5, -56.0, wz), 1200);
        scc("w8_FORCED_flag_uk_3m", brand("united_kingdom"), p(8.5, ey, wz), p(11.5, -56.0, wz), 1200);
        scc("w9_FORCED_flag_germany_closed_3m", brand("germany"), p(8.5, ey, wz), p(11.5, -56.0, wz), 1200);
        sc("w6_underside_looking_up", () -> {}, p(10.5, -59.0, wz + 3.5), p(11.5, -56.3, wz), 1200);
        for (int d : new int[]{3, 6, 10}) {
            sc("o1_front_" + d + "m_real_available", () -> {}, p(10.5 - d, ey, wz), p(11.5, -56.0, wz), 1100);
            sc("o2_oblique_" + d + "m_real_available", () -> {}, p(10.5 - d, ey, wz + 2.5 + d * 0.3), p(11.5, -56.0, wz), 1100);
        }
        // language setups on the wide lane's sign (look FORCED on the client; the state is the real one)
        scc("o3_FORCED_fr_en_3m_look", brand("france"), p(7.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o3_FORCED_de_en_3m", brand("germany"), p(7.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o3_FORCED_en_only_3m", brandCustom("Aurelia", "GB", java.util.List.of("en")), p(7.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o3_FORCED_fr_en_10m", brand("france"), p(0.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o3_FORCED_de_en_10m", brand("germany"), p(0.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o3_FORCED_en_only_10m", brandCustom("Aurelia", "GB", java.util.List.of("en")), p(0.5, ey, wz), p(11.5, -56.0, wz), 1100);
        scc("o4_FORCED_3lang_a_3m", brand("luxembourg"), p(7.5, ey, wz), p(11.5, -56.0, wz), 1500);
        sc("o4_FORCED_3lang_b_3m", () -> {}, p(7.5, ey, wz), p(11.5, -56.0, wz), 3700);
        sc("o4_FORCED_3lang_c_3m", () -> {}, p(7.5, ey, wz), p(11.5, -56.0, wz), 3700);
        // every public state (OPEN real above, WAIT real in o0; the rest FORCED on the client display, in a FR/EN look)
        scc("o5_FORCED_wait", overhead("IN_USE"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("o5_FORCED_closed", overhead("CLOSED"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("o5_FORCED_emergency", overhead("EMERGENCY"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("o5_FORCED_fault", overhead("FAULT"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("o5_FORCED_unlinked", overhead("UNLINKED"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        scc("o5_FORCED_ambiguous", overhead("AMBIGUOUS"), p(7.5, ey, wz), p(11.5, -56.0, wz), 700);
        // three REAL lanes at the tightest pitch (two columns; signs 2 units apart): emergency / closed / idle, real states
        sc("o6_real_tight_lanes_setup", () -> { setOpsAt(PREMIUM_Z - 2, true); setupTight(Minecraft.getInstance().getSingleplayerServer()); }, p(4.5, ey, PREMIUM_Z - 1), p(11.5, -56.0, PREMIUM_Z - 1), 3500);
        sc("o6_real_tight_lanes_front_5m", () -> {}, p(5.5, ey, PREMIUM_Z - 1), p(11.5, -56.0, PREMIUM_Z - 1), 800);
        sc("o6_real_tight_lanes_oblique", () -> {}, p(4.5, ey, PREMIUM_Z + 3.5), p(11.5, -56.0, PREMIUM_Z - 3), 800);
        sc("o6_real_tight_lanes_from_below", () -> {}, p(9.5, -58.3, PREMIUM_Z - 1), p(11.5, -55.2, PREMIUM_Z - 1), 800);
        // all four facings + an obstruction beside a sign (a block at the sign's height in the overhanging wing)
        sc("o7_facings_setup", () -> setupFacings(Minecraft.getInstance().getSingleplayerServer()), p(33.5, ey, 40.0), p(33.5, -56.4, 36.5), 1800);
        sc("o7_facing_north_travel", () -> {}, p(33.5, ey, 40.0), p(33.5, -56.4, 36.5), 700);
        sc("o7_facing_south_travel", () -> {}, p(33.5, ey, 42.0), p(33.5, -56.4, 46.5), 700);
        sc("o7_facing_east_travel", () -> {}, p(41.5, ey, 41.5), p(45.5, -56.4, 41.5), 700);
        sc("o7_facing_west_travel", () -> {}, p(39.5, ey, 41.5), p(36.5, -56.4, 41.5), 700);
        sc("o8_obstruction_wing", () -> {}, p(40.5, ey, 39.5), p(40.5, -56.4, 36.5), 700);
        sc("o8_obstruction_wing_oblique", () -> {}, p(38.0, -57.4, 39.5), p(41.2, -56.4, 36.5), 700);
        // neighbouring lanes at eye height, real states: compact = emergency (powered), wide = idle/refusal
        double mz = COMPACT_Z - 0.5;
        for (int d : new int[]{3, 6, 10}) sc("n1_three_lanes_" + d + "m", d == 3 ? () -> setupStates(Minecraft.getInstance().getSingleplayerServer()) : () -> {}, p(10.5 - d, ey, mz), p(11.5, -58.0, mz), d == 3 ? 3500 : 1500);
        sc("n2_three_lanes_6m_next_language", () -> {}, p(4.5, ey, mz), p(11.5, -58.0, mz), 3700);
        scc("n3_kiosk_close", kioskLook(), p(5.4, -58.5, COMPACT_Z + 2.5), p(8.5, -58.9, COMPACT_Z + 2.5), 1500);
        // screen hierarchy pass: same cameras, languages cycling (a/b/c = successive languages), kiosk and reader states
        double[] kEye = p(6.9, -58.3, COMPACT_Z + 2.5), kTo = p(8.5, -58.5, COMPACT_Z + 2.5);
        scc("s1_FORCED_kiosk_luxembourg_a", kioskLook("luxembourg"), kEye, kTo, 1500);
        sc("s1_FORCED_kiosk_luxembourg_b", () -> {}, kEye, kTo, 3700);
        sc("s1_FORCED_kiosk_luxembourg_c", () -> {}, kEye, kTo, 3700);
        scc("s2_FORCED_kiosk_custom_a", kioskCustom(), kEye, kTo, 1500);
        sc("s2_FORCED_kiosk_custom_b", () -> {}, kEye, kTo, 3700);
        sc("s2_FORCED_kiosk_custom_c", () -> {}, kEye, kTo, 3700);
        scc("s2_FORCED_kiosk_cjk_name", kioskCjk(), kEye, kTo, 1500);
        scc("s3_FORCED_kiosk_unassigned", kioskUnassigned(), kEye, kTo, 1500);
        scc("s4_FORCED_kiosk_germany", kioskLook("germany"), kEye, kTo, 1500);
        double[] rEye = p(8.6, -58.3, 31.5), rTo = p(10.5, -58.6, 31.5);
        sc("s5_reader_idle_close", () -> {}, rEye, rTo, 1200);
        scc("s6_FORCED_reader_luxembourg_a", brand("luxembourg"), rEye, rTo, 1500);
        sc("s6_FORCED_reader_luxembourg_b", () -> {}, rEye, rTo, 3700);
        sc("s6_FORCED_reader_luxembourg_c", () -> {}, rEye, rTo, 3700);
        sc("s7_reader_real_refusal_close", () -> tapWideWithoutPassport(), rEye, rTo, 1300);
        sc("n4_reader_front_close", () -> {}, p(8.4, -58.5, 31.5), p(10.5, -58.7, 31.5), 1200);
        sc("n5_emergency_sign_close", () -> {}, p(8.6, -58.6, mz), p(11.5, -57.2, mz), 1200);
        scc("n6_FORCED_fault_sign_close", overhead("FAULT"), p(8.6, -58.6, wz), p(11.5, -57.2, wz), 1200);
        scc("n7_FORCED_unlinked_sign_close", overhead("UNLINKED"), p(8.6, -58.6, wz), p(11.5, -57.2, wz), 1200);
        // multilingual overhead sign: a country look is FORCED onto the client display (presentation only), then the next language in its configured order
        scc("n8_FORCED_multilang_luxembourg_a", brand("luxembourg"), p(4.5, ey, wz), p(11.5, -58.0, wz), 1500);
        sc("n8_FORCED_multilang_luxembourg_b", () -> {}, p(4.5, ey, wz), p(11.5, -58.0, wz), 3700);
        sc("n8_FORCED_multilang_luxembourg_c", () -> {}, p(4.5, ey, wz), p(11.5, -58.0, wz), 3700);
        sc("e70_night_overview", () -> BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)), p(1.5, -55.5, wz + 8), p(11, -59.2, wz - 4), 2500);
        scc("o9_night_front_3m_FORCED_fr_en", brand("france"), p(7.5, ey, wz), p(11.5, -56.0, wz), 1200);
        sc("o9_night_front_10m_real", () -> {}, p(0.5, ey, wz), p(11.5, -56.0, wz), 800);
        sc("o9_night_tight_lanes_real", () -> {}, p(5.5, ey, PREMIUM_Z - 1), p(11.5, -56.0, PREMIUM_Z - 1), 800);
    }

    // ------------------------------------------------------------------ runner (same shape as ScreenshotHarness)

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_equipment",
                        new LevelSettings("bl_equipment", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        int t = tick - joinedAt;
        mc.options.hideGui = true;
        var server = mc.getSingleplayerServer();
        if (t == 120) { server.execute(() -> { build(server); scenes(); filterScenes(); built = true; }); return; }
        if (!built || t < 240) return;
        long now = System.currentTimeMillis();
        if (sceneIdx < 0) { startScene(server, 0, now); return; }
        if (sceneIdx < SCENES.size() && now - sceneStart >= SCENES.get(sceneIdx).settleMs()) {
            Scene sc = SCENES.get(sceneIdx);
            Screenshot.grab(mc.gameDirectory, sc.name() + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[EquipmentShowcase] {}", c.getString()));
            startScene(server, sceneIdx + 1, now);
        } else if (sceneIdx >= SCENES.size() && now - endAt > 3000) {
            Init.LOGGER.info("[EquipmentShowcase] done");
            mc.stop();
        }
    }

    private static void startScene(MinecraftServer server, int idx, long now) {
        sceneIdx = idx;
        sceneStart = endAt = now;
        if (idx >= SCENES.size()) return;
        Scene sc = SCENES.get(idx);
        if (sc.name().equals("e70_night_overview")) server.execute(() -> server.overworld().setDayTime(18000));
        server.execute(sc.action());
        if (sc.client() != null) Minecraft.getInstance().execute(sc.client());
        server.execute(() -> look(server, sc.eye(), sc.target()));
    }

    private static void look(MinecraftServer s, double[] eye, double[] to) {
        double dx = to[0] - eye[0], dy = to[1] - eye[1], dz = to[2] - eye[2];
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        ServerPlayer p = s.getPlayerList().getPlayers().get(0);
        p.getAbilities().flying = true;
        p.getAbilities().mayfly = true;
        p.onUpdateAbilities();
        p.connection.teleport(eye[0], eye[1] - 1.62, eye[2], yaw, pitch);
    }
}
