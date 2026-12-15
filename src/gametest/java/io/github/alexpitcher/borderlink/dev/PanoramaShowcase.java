package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockDecorFlag;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.data.PresetJson;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.packet.PacketUpdateData;

/**
 * DEV ONLY (gametest source set, never shipped): the main-menu panorama of the modpack (issue #138).
 *
 * <pre>
 *   ./gradlew runClient -Ppanorama      phase 1: builds a border station at sunset and saves run/screenshots/panorama_0..5.png
 *   ./gradlew runClient -Ppanorama=2    phase 2: with the borderlink-menu pack enabled, captures the real title screen and
 *                                       presses its vanilla Singleplayer and Options buttons and their back buttons
 * </pre>
 *
 * The scene is built in code so the panorama can be regenerated: an island platform between two real MTR tracks with a canopy,
 * overhead line equipment and national totems from BorderLink's optional packs (when those packs are enabled in run/options.txt),
 * a border hall of real checkpoint prefabs with national flags, and sculpted hills with trees. The six faces are captured by
 * Minecraft's own panorama grabber, which renders exactly the cube faces the title screen expects.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class PanoramaShowcase {
    private static final String MODE = System.getProperty("borderlink.panorama", "");
    private static final boolean ON = !MODE.isEmpty();
    private static final boolean MENU_CHECK = "2".equals(MODE);
    private static final int Y = -60;                  // rail level; the flat world's grass is at Y - 1
    private static final int HALF = 168;               // the scene spans x and z in [-HALF, HALF]
    private static final double EYE_X = -15.5, EYE_Z = 0.5;

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }
    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;

    private PanoramaShowcase() {}

    // ------------------------------------------------------------------------------------------ scene

    private static int hill(int x, int z) {
        double n = 5 + 4 * Math.sin(x * 0.045 + 1.3) * Math.cos(z * 0.05) + 3 * Math.sin((x - z) * 0.021) + 2 * Math.cos(x * 0.11 + z * 0.07);
        double r = Math.sqrt((double) x * x + (double) z * z);
        double fade = Math.max(0, Math.min(1, (r - 44) / 46.0));
        return (int) Math.round(Math.max(0, n * 1.7) * fade);
    }

    private static boolean flat(int x, int z) {
        return Math.abs(z) <= 8 || (x >= -40 && x <= 40 && z >= -46 && z <= -9);
    }

    private static void set(ServerLevel level, int x, int y, int z, BlockState st) {
        level.setBlock(new BlockPos(x, y, z), st, 2 | 16);
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(new ResourceLocation(id)).defaultBlockState();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState st, String prop, String value) {
        Property p = st.getBlock().getStateDefinition().getProperty(prop);
        return p == null ? st : st.setValue(p, (Comparable) p.getValue(value).orElseThrow());
    }

    private static void terrain(ServerLevel level) {
        BlockState grass = block("minecraft:grass_block"), dirt = block("minecraft:dirt"), wall = block("minecraft:stone_bricks");
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
            if (flat(x, z)) continue;
            int h = hill(x, z);
            if (h <= 0) continue;
            boolean cuttingWall = Math.abs(z) == 9;
            for (int y = Y; y < Y + h; y++) set(level, x, y, z, cuttingWall ? wall : (y == Y + h - 1 ? grass : dirt));
            set(level, x, Y - 1, z, cuttingWall ? wall : dirt);
        }
        var trees = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        RandomSource rnd = RandomSource.create(138);
        for (int i = 0; i < 320; i++) {
            int x = rnd.nextInt(2 * HALF - 20) - HALF + 10, z = rnd.nextInt(2 * HALF - 20) - HALF + 10;
            if (Math.abs(z) <= 13 || (x >= -46 && x <= 46 && z >= -52 && z <= -4) || x * x + z * z < 30 * 30) continue;
            var key = rnd.nextInt(10) < 7 ? TreeFeatures.OAK : TreeFeatures.BIRCH;
            trees.getHolderOrThrow(key).value().place(level, level.getChunkSource().getGenerator(), RandomSource.create(1000L + i),
                    new BlockPos(x, Y + hill(x, z), z));
        }
    }

    private static void station(ServerLevel level) {
        BlockState gravel = block("minecraft:gravel"), deck = block("minecraft:polished_andesite"), kerb = block("minecraft:smooth_stone"),
                lamp = block("minecraft:sea_lantern"), post = block("minecraft:polished_deepslate"),
                roof = with(block("minecraft:smooth_stone_slab"), "type", "bottom");
        for (int x = -HALF; x <= HALF; x++) for (int z = -8; z <= 8; z++) set(level, x, Y - 1, z, gravel);
        for (int x = -28; x <= 28; x++) {
            for (int z = -2; z <= 2; z++) set(level, x, Y - 1, z, kerb);
            for (int z = -1; z <= 1; z++) set(level, x, Y, z, deck);
            set(level, x, Y, -2, with(with(block("mtr:platform"), "facing", "north"), "door_type", "none"));
            set(level, x, Y, 2, with(with(block("mtr:platform"), "facing", "south"), "door_type", "none"));
            if (Math.floorMod(x, 8) == 4) set(level, x, Y, 0, lamp);
        }
        for (int x = -6; x <= 26; x++) for (int z = -3; z <= 3; z++) set(level, x, Y + 5, z, roof);
        for (int x = -6; x <= 26; x += 8) for (int y = Y + 1; y <= Y + 4; y++) set(level, x, y, 0, post);
    }

    private static void hall(MinecraftServer s, ServerLevel level) {
        BlockState floor = block("minecraft:polished_andesite"), white = block("minecraft:white_concrete"), pillar = block("minecraft:quartz_pillar"),
                glass = block("minecraft:light_gray_stained_glass"), soffit = block("minecraft:light_gray_concrete"), air = block("minecraft:air");
        for (int x = -34; x <= 34; x++) for (int z = -42; z <= -10; z++) {
            set(level, x, Y - 1, z, floor);
            set(level, x, Y + 7, z, (Math.floorMod(x, 6) == 0 && z < -14 && z > -40) ? glass : soffit);
        }
        for (int x = -34; x <= 34; x++) for (int y = Y; y <= Y + 6; y++) set(level, x, y, -42, y >= Y + 3 ? glass : white);
        for (int z = -42; z <= -10; z++) for (int y = Y; y <= Y + 6; y++) {
            set(level, -34, y, z, y >= Y + 3 ? glass : white);
            set(level, 34, y, z, y >= Y + 3 ? glass : white);
        }
        for (int x = -34; x <= 34; x += 8) for (int y = Y; y <= Y + 6; y++) set(level, x, y, -10, pillar);
        for (int x = -33; x <= 33; x++) set(level, x, Y + 6, -10, white);
        for (int i = 0; i < 5; i++) {
            boolean staffed = i == 4;
            var built = CheckpointPrefab.place(level, new BlockPos(-22 + i * 9, Y, -24), Direction.SOUTH,
                    new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.CHAMBER, 2, false, staffed), null);
            Init.LOGGER.info("[Panorama] lane {} placed={} problem={}", i, built.placed(), built.laneProblem());
        }
        // flags: one pole per country standing in that country's territory, in front of the hall
        String[] presets = {"france", "united_kingdom", "germany", "belgium"};
        BorderLinkData data = BorderLinkData.get(s);
        var defs = ExampleData.load().definitions();
        Map<String, Country> countries = new HashMap<>(defs.countries());
        for (String n : presets) {
            try (var in = PanoramaShowcase.class.getResourceAsStream("/data/borderlink/borderlink/presets/" + n + ".json")) {
                Map<String, JsonElement> files = Map.of("borderlink:" + n, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
                for (var pr : PresetJson.parse(files, "datapack").presets()) countries.put(pr.id(), pr.country());
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }
        data.setDefinitions(new Definitions(countries, defs.checkpoints()));
        String dim = EquipmentSync.dimensionOf(level);
        List<Edit> edits = new ArrayList<>();
        int[] poleX = {-30, -26, 26, 30};
        for (int i = 0; i < presets.length; i++) edits.add(new Edit.Add("borderlink:" + presets[i], dim, Rect.ofCorners(poleX[i] - 1, -12, poleX[i] + 1, -10)));
        TerritoryService.applyEdits(data, new TerritoryService.Actor(new UUID(1, 38), "panorama", true), data.territory().map().revision(), edits, 1L);
        for (int x : poleX) {
            set(level, x, Y, -11, air);
            level.setBlockAndUpdate(new BlockPos(x, Y, -11), Blocks.FLAG_POLE.get().defaultBlockState()
                    .setValue(BlockDecorFlag.FACING, Direction.SOUTH).setValue(BlockDecorFlag.HEIGHT, 4));
        }
    }

    private static void rails(MinecraftServer s, ServerLevel level) {
        ClientData scratch = new ClientData();
        UpdateDataRequest request = new UpdateDataRequest(scratch);
        int[][] segments = {{-HALF, -28}, {-28, 28}, {28, HALF}};
        // MTR keeps a rail only while the node blocks at both ends exist
        for (int z : new int[] {-4, 4}) for (int x : new int[] {-HALF, -28, 28, HALF})
            level.setBlockAndUpdate(new BlockPos(x, Y, z), with(with(block("mtr:rail"), "facing", "true"), "is_connected", "true"));
        ObjectArrayList<String> style = new ObjectArrayList<>();
        style.add("default_3d");   // MTR's own 3D track; an empty style list draws nothing
        for (int z : new int[] {-4, 4}) for (int[] seg : segments) {
            Position a = new Position(seg[0], Y, z), b = new Position(seg[1], Y, z);
            request.addRail(seg[0] == -28
                    ? Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, style, TransportMode.TRAIN)
                    : Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, style, 120, 120, false, false, true, true, false, TransportMode.TRAIN));
        }
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(level), request,
                (UpdateDataResponse response) -> PacketUpdateData.sendDirectlyToClientDepotUpdate(new ServerWorld(level), response), UpdateDataResponse.class);
    }

    /** MTR Decoration Objects from BorderLink's optional packs (railway equipment and totems); absent packs just leave the block empty. */
    private static void deco(ServerLevel level, BlockPos pos, String facing, String id) {
        BlockState st = with(block("mtrsteamloco:eye_candy"), "facing", facing);
        level.setBlockAndUpdate(pos, st);
        var be = level.getBlockEntity(pos);
        if (be == null) return;
        try {
            be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                    .invoke(be, id, 0F, 0F, 0F, 0F, 0F, 0F, false);
        } catch (ReflectiveOperationException e) {
            Init.LOGGER.error("[Panorama] decoration " + id + " failed", e);
        }
        be.setChanged();
        level.sendBlockUpdated(pos, st, st, 3);
    }

    private static void equipment(ServerLevel level) {
        // masts 3 blocks from each track centre, the cantilever reaching over the track (model +x is to the right of its facing)
        for (int x = -HALF + 8; x <= HALF - 8; x += 16) {
            deco(level, new BlockPos(x, Y, -7), "east", "borderlink_ohle_mast");
            deco(level, new BlockPos(x, Y, 7), "west", "borderlink_ohle_mast");
            deco(level, new BlockPos(x + 8, Y, -4), "east", "borderlink_ohle_span_16");
            deco(level, new BlockPos(x + 8, Y, 4), "east", "borderlink_ohle_span_16");
        }
        deco(level, new BlockPos(-26, Y + 1, 0), "east", "borderlink_totem_gb_welcome");
        deco(level, new BlockPos(26, Y + 1, 0), "west", "borderlink_totem_fr_welcome");
        String letters = "abcd";
        for (int i = 0; i < 4; i++) deco(level, new BlockPos(-2 + i * 8, Y + 4, 0), "east", "borderlink_sector_" + letters.charAt(i));
    }

    // ------------------------------------------------------------------------------------------ steps

    static {
        if (MENU_CHECK) {
            step((mc, s, ms) -> ms > 6000);
            step((mc, s, ms) -> { shot(mc, "menu_title"); return true; });
            press("menu.singleplayer");
            step((mc, s, ms) -> ms > 2500);
            step((mc, s, ms) -> { shot(mc, "menu_singleplayer"); return true; });
            press("gui.back", "gui.cancel");
            step((mc, s, ms) -> ms > 2500);
            step((mc, s, ms) -> { Init.LOGGER.info("[Panorama] back on title={}", mc.screen instanceof TitleScreen); return true; });
            press("menu.options");
            step((mc, s, ms) -> ms > 2000);
            step((mc, s, ms) -> { shot(mc, "menu_options"); return true; });
            press("gui.done");
            step((mc, s, ms) -> ms > 3000);
            step((mc, s, ms) -> { Init.LOGGER.info("[Panorama] back on title={}", mc.screen instanceof TitleScreen); shot(mc, "menu_title_again"); return true; });
        } else {
            server((mc, s) -> {
                ServerLevel level = s.overworld();
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
                level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
                level.setDayTime(12350);
                long t = System.currentTimeMillis();
                terrain(level);
                station(level);
                hall(s, level);
                rails(s, level);
                equipment(level);
                Init.LOGGER.info("[Panorama] scene built in {} ms", System.currentTimeMillis() - t);
                var pl = s.getPlayerList().getPlayers().get(0);
                pl.getAbilities().flying = true;
                pl.onUpdateAbilities();
                pl.connection.teleport(EYE_X, Y + 1, EYE_Z, 90, 0);
            });
            step((mc, s, ms) -> ms > 20000);
            // turn round so every section around the camera is compiled before the grab
            for (int yaw : new int[] {0, 90, 180, 270}) {
                step((mc, s, ms) -> { if (mc.player != null) { mc.player.setYRot(yaw); mc.player.setXRot(0); } return ms > 7000; });
            }
            step((mc, s, ms) -> {
                mc.options.hideGui = true;
                Init.LOGGER.info("[Panorama] client MTR rails={}", org.mtr.mod.client.MinecraftClientData.getInstance().rails.size());
                var msg = mc.grabPanoramixScreenshot(mc.gameDirectory, 1024, 1024);
                Init.LOGGER.info("[Panorama] {}", msg.getString());
                return true;
            });
            step((mc, s, ms) -> ms > 1000);
        }
        step((mc, s, ms) -> { mc.stop(); return true; });
    }

    private static void step(Step st) { STEPS.add(st); }

    private static void server(java.util.function.BiConsumer<Minecraft, MinecraftServer> a) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) { done[0] = true; s.execute(() -> a.accept(mc, s)); }
            return ms > 150;
        });
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[Panorama] {}", c.getString()));
    }

    /** Presses the first visible button on the current screen whose label has one of these translation keys, as a click would. */
    private static void press(String... keys) {
        step((mc, s, ms) -> {
            Screen screen = mc.screen;
            if (screen == null) return false;
            for (var child : screen.children()) {
                if (child instanceof Button b && b.visible && b.active && b.getMessage().getContents() instanceof TranslatableContents t
                        && List.of(keys).contains(t.getKey())) {
                    Init.LOGGER.info("[Panorama] press {} on {}", t.getKey(), screen.getClass().getSimpleName());
                    b.onPress();
                    return true;
                }
            }
            if (ms > 10000) {
                Init.LOGGER.error("[Panorama] no button {} on {}", List.of(keys), screen.getClass().getName());
                return true;
            }
            return false;
        });
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        long now = System.currentTimeMillis();
        if (MENU_CHECK) {
            if (!(mc.screen instanceof TitleScreen) && step < 0) return;
            if (step < 0) { step = 0; stepStart = now; }
            if (step < STEPS.size() && STEPS.get(step).run(mc, null, now - stepStart)) { step++; stepStart = now; }
            return;
        }
        if (mc.level == null) {
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_panorama",
                        new LevelSettings("bl_panorama", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(138L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 160) return;
        mc.options.hideGui = true;
        if (step < 0) { step = 0; stepStart = now; }
        if (step >= STEPS.size()) return;
        if (STEPS.get(step).run(mc, mc.getSingleplayerServer(), now - stepStart)) { step++; stepStart = now; }
    }
}
