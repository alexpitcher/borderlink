package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.resource.ObjectResource;

/**
 * DEV ONLY (#182). Verifies all 7 sign size families in {@code borderlink-mtr-signs} inside a real Forge 1.20.1 + MTR 4.0.5 client:
 * <ul>
 *   <li>Asserts all 672 {@code borderlink_*} railway sign entries (448 standard, 56 square pictogram, 56 compact pictogram,
 *       112 compact bilingual) load in {@link CustomResourceLoader#getSortedSignIds()}.</li>
 *   <li>Asserts all 128 {@code borderlink_*} custom sign objects load in {@link CustomResourceLoader#getObjects()}.</li>
 *   <li>Builds a station concourse gallery placing all 7 families in-world (Compact + Square pictogram on {@code mtr:railway_sign_*},
 *       8m suspended gantry, vertical hanging blades + pole sign, 4x2 FR/GB/DE welcome wall panels with Germany's tricolour flag,
 *       6x3 concourse wall header, 3.6x2.85 3-row directory, and 3-up + modular single-lane passport headers) and captures
 *       representative screenshots to {@code run/screenshots/signfam_*.png}.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class SignFamiliesShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.signfamilies");
    private static final String WORLD = "bl_signfamilies_showcase";
    private static final int Y = -60;

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;

    private SignFamiliesShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException ex) { r = false; Init.LOGGER.warn("[SignFam] check threw", ex); }
            if (r) passes++; else fails++;
            String line = (r ? "PASS" : "FAIL") + ": " + what;
            REPORT.add(line);
            Init.LOGGER.info("[SignFam] {}", line);
        });
    }

    private static void shot(String name) {
        pause(28);
        act("shot " + name, () -> {
            var mc = mc();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                    c -> Init.LOGGER.info("[SignFam] {}", c.getString()));
        });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState st, String prop, String value) {
        Property p = st.getBlock().getStateDefinition().getProperty(prop);
        return p == null ? st : st.setValue(p, (Comparable) p.getValue(value).orElseThrow());
    }

    private static void placeDeco(ServerLevel level, int x, int y, int z, String facing, String id) {
        BlockPos pos = new BlockPos(x, y, z);
        Block block = BuiltInRegistries.BLOCK.get(new ResourceLocation("mtrsteamloco", "eye_candy"));
        BlockState st = with(block.defaultBlockState(), "facing", facing);
        level.setBlockAndUpdate(pos, st);
        var be = level.getBlockEntity(pos);
        if (be != null) {
            try {
                be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                        .invoke(be, id, 0F, 0F, 0F, 0F, 0F, 0F, false);
                be.setChanged();
                level.sendBlockUpdated(pos, st, st, 3);
            } catch (ReflectiveOperationException ex) {
                Init.LOGGER.error("[SignFam] placeDeco failed for {}", id, ex);
            }
        }
    }

    private static void placeRailwaySign(ServerLevel level, int x, int y, int z, String blockName, String[] signIds) {
        Block block = BuiltInRegistries.BLOCK.get(new ResourceLocation("mtr", blockName));
        BlockState st = block.defaultBlockState();
        for (var p : st.getProperties()) {
            if (p instanceof DirectionProperty dp && dp.getName().equals("facing") && dp.getPossibleValues().contains(Direction.NORTH)) {
                st = st.setValue(dp, Direction.NORTH);
            }
        }
        BlockPos pos = new BlockPos(x, y, z);
        level.setBlockAndUpdate(pos, st);
        st.getBlock().setPlacedBy(level, pos, st, player(), net.minecraft.world.item.ItemStack.EMPTY);
        var be = level.getBlockEntity(pos);
        if (be != null) {
            try {
                be.getClass().getMethod("setData", org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet.class, String[].class)
                        .invoke(be, new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet(), (Object) signIds);
                be.setChanged();
                level.sendBlockUpdated(pos, st, st, 3);
            } catch (ReflectiveOperationException ex) {
                Init.LOGGER.error("[SignFam] placeRailwaySign failed", ex);
            }
        }
    }

    private static void scenario() {
        act("hide HUD/toast, disable pauseOnLostFocus, and unpause", () -> {
            mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc().getTutorial().stop();
            mc().options.pauseOnLostFocus = false;
            mc().options.hideGui = true;
            if (mc().screen != null) {
                mc().setScreen(null);
            }
        });

        check("all 672 borderlink_* MTR railway sign entries load (standard + square icon + compact)", () -> {
            var all = new HashSet<>(CustomResourceLoader.getSortedSignIds());
            long blCount = all.stream().filter(s -> s.startsWith("borderlink_")).count();
            Init.LOGGER.info("[SignFam] loaded borderlink_* sign count = {}", blCount);
            return blCount == 672
                    && all.contains("borderlink_icon_passport_control")
                    && all.contains("borderlink_compact_scan_passport")
                    && all.contains("borderlink_compact_passport_control_fr")
                    && all.contains("borderlink_passport_control_fr");
        });

        check("all 128 borderlink_* MTR custom sign objects load", () -> {
            Set<String> objs = new HashSet<>();
            for (ObjectResource o : CustomResourceLoader.getObjects()) {
                if (o.getId().startsWith("borderlink_")) {
                    objs.add(o.getId());
                }
            }
            Init.LOGGER.info("[SignFam] loaded borderlink_* object count = {}", objs.size());
            return objs.size() >= 128
                    && objs.contains("borderlink_gantry_8_passport_fr")
                    && objs.contains("borderlink_wall_4x2_welcome_de")
                    && objs.contains("borderlink_directory_concourse_gb")
                    && objs.contains("borderlink_lane_triple_gb")
                    && objs.contains("borderlink_blade_exit_fr")
                    && objs.contains("borderlink_pole_sign_ru");
        });

        act("build concourse gallery with all 7 sign size families", () -> onServer(() -> {
            var level = server().overworld();
            level.setDayTime(6000);
            for (int x = -22; x <= 26; x++) {
                for (int z = -8; z <= 10; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, Y - 1, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
                }
                for (int y = Y; y <= Y + 5; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, -6), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                }
                for (int z = -6; z <= 2; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, Y + 5, z), Blocks.IRON_BLOCK.defaultBlockState());
                }
            }

            // Families 1, 2 & 3 on real MTR railway_sign_6_even boards
            placeRailwaySign(level, -15, Y + 2, 0, "railway_sign_6_even", new String[]{
                    "borderlink_compact_scan_passport", "borderlink_compact_exit_right",
                    "borderlink_icon_passport_control", "borderlink_icon_international_arrivals",
                    "borderlink_compact_passport_control_fr", ""
            });

            // Family 4: 8m extra-wide suspended gantry + Family 5: vertical blades & pole sign
            placeDeco(level, -5, Y + 3, 0, "north", "borderlink_gantry_8_passport_fr");
            placeDeco(level, -11, Y + 2, 0, "north", "borderlink_blade_exit_fr");
            placeDeco(level, -10, Y + 2, 0, "north", "borderlink_blade_platforms_gb");
            placeDeco(level, -12, Y, 1, "north", "borderlink_pole_sign_ru");

            // Family 6: 4x2 FR, GB, DE welcome wall panels (DE with black-red-gold tricolour) + 6x3 concourse wall
            placeDeco(level, -6, Y + 1, -5, "north", "borderlink_wall_4x2_welcome_fr");
            placeDeco(level, 0, Y + 1, -5, "north", "borderlink_wall_4x2_welcome_gb");
            placeDeco(level, 6, Y + 1, -5, "north", "borderlink_wall_4x2_welcome_de");
            placeDeco(level, 14, Y + 1, -5, "north", "borderlink_wall_6x3_terminal_fr");

            // Family 7: 3.6x2.85 3-row directory + 3-up passport lane header + 2 modular single-lane headers
            placeDeco(level, 11, Y, 0, "north", "borderlink_directory_concourse_gb");
            placeDeco(level, 16, Y + 2, 0, "north", "borderlink_lane_triple_gb");
            placeDeco(level, 20, Y + 2, 0, "north", "borderlink_lane_fr_fr");
            placeDeco(level, 22, Y + 2, 0, "north", "borderlink_lane_all_fr");
        }));
        pause(40);

        act("camera 1: gantry + vertical blades + MTR compact/square railway sign", () -> onServer(
                () -> player().connection.teleport(-9.0, Y, 6.8, 180f, -8f)));
        shot("signfam_01_gantry_blades_compact");

        act("camera 2: FR / GB / DE 4x2 welcome wall panels (German tricolour verified)", () -> onServer(
                () -> player().connection.teleport(0.5, Y, 3.8, 180f, -6f)));
        shot("signfam_02_wall_panels_fr_gb_de");

        act("camera 3: 3-row concourse directory + 3-up & modular passport lane headers + 6x3 terminal wall", () -> onServer(
                () -> player().connection.teleport(15.5, Y, 7.2, 180f, -8f)));
        shot("signfam_03_directory_lanes_terminal");

        act("write report and quit", () -> {
            REPORT.add(String.format("SUMMARY: passes=%d fails=%d", passes, fails));
            try {
                Path out = mc().gameDirectory.toPath().toAbsolutePath().normalize().getParent()
                        .resolve("build").resolve("signfam-report.txt");
                Files.createDirectories(out.getParent());
                Files.write(out, REPORT, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                Init.LOGGER.warn("[SignFam] report write failed", ex);
            }
            mc().stop();
        });
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END || finished) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen != null && tick > 60
                    && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().contains("AccessibilityOnboarding"))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        mc.options.pauseOnLostFocus = false;
        if (mc.screen != null) mc.setScreen(null);
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) {
            started = true;
            scenario();
            Init.LOGGER.info("[SignFam] starts with {} steps", STEPS.size());
        }
        if (index >= STEPS.size()) {
            finished = true;
            return;
        }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[SignFam] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; REPORT.add("FAIL: timeout " + t.name()); index++; }
    }
}
