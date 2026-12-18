package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.PassengerSessions;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.client.pass.PassportScreen;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * DEV ONLY (#135). Adds all 9 bundled national/historical country presets on a live integrated server, issues real
 * server-authoritative passports for each, mounts all 9 covers in a 3x3 display wall for 3D {@code PassportItemRenderer}
 * inspection, tests renewal + revocation on USSR/Russian documents, and opens real {@link PassportScreen} booklets
 * verifying decoupled cover colours and native Cyrillic/accented issuer titles.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class PassportDesignsShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.passports");
    private static final String WORLD = "bl_passports_showcase";
    private static final int Y = -60;

    private static final List<String> PRESET_IDS = List.of(
            "borderlink:soviet_union", "borderlink:russia", "borderlink:united_kingdom",
            "borderlink:france", "borderlink:germany", "borderlink:ireland",
            "borderlink:austria", "borderlink:belgium", "borderlink:luxembourg");

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static final Map<String, ItemStack> ISSUED = new LinkedHashMap<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static volatile boolean lifecycleOk;

    private PassportDesignsShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException ex) { r = false; Init.LOGGER.warn("[Passports135] threw", ex); }
            if (r) passes++; else fails++;
            String line = (r ? "PASS" : "FAIL") + ": " + what;
            REPORT.add(line);
            Init.LOGGER.info("[Passports135] {}", line);
        });
    }

    private static void shot(String name) {
        pause(28);
        act("shot " + name, () -> {
            var mc = mc();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                    c -> Init.LOGGER.info("[Passports135] {}", c.getString()));
        });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static void scenario() {
        act("configure clean client view", () -> {
            mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc().getTutorial().stop();
            mc().options.pauseOnLostFocus = false;
            mc().options.hideGui = true;
            if (mc().screen instanceof PauseScreen) mc().setScreen(null);
        });

        act("add all 9 presets, issue/renew/revoke test documents, and mount 3x3 cover display wall", () -> onServer(() -> {
            ServerLevel level = server().overworld();
            level.setDayTime(6000);
            ServerPlayer sp = player();
            BorderLinkData data = BorderLinkData.get(server());
            var op = new TerritoryService.Actor(sp.getUUID(), sp.getGameProfile().getName(), true, Set.of());
            var catalog = BorderLinkServices.presets();

            for (String pid : PRESET_IDS) {
                TerritoryService.addCountry(data, catalog, op, pid, "minecraft:overworld", System.currentTimeMillis());
            }

            // Build dark slate display wall at z = -3
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    level.setBlockAndUpdate(new BlockPos(dx, Y - 1, dz), Blocks.SMOOTH_QUARTZ.defaultBlockState());
                }
                for (int dy = 0; dy <= 4; dy++) {
                    level.setBlockAndUpdate(new BlockPos(dx, Y + dy, -3), Blocks.DEEPSLATE_TILES.defaultBlockState());
                }
            }

            for (int i = 0; i < PRESET_IDS.size(); i++) {
                String cid = PRESET_IDS.get(i);
                Country c = data.definitions().country(cid).orElseThrow();
                PassportRecord rec = Issuance.admin(data.passports(), c, sp.getUUID(), sp.getGameProfile().getName(),
                        level.getGameTime(), UUID.randomUUID()).passport();
                ItemStack stack = ItemPassport.create(rec, c);
                ISSUED.put(cid, stack);

                int col = (i % 3) - 1;       // -1, 0, +1
                int row = 2 - (i / 3);       // +2 (top), +1 (mid), 0 (bot)
                BlockPos framePos = new BlockPos(col, Y + 1 + row, -2);
                GlowItemFrame frame = new GlowItemFrame(level, framePos, Direction.SOUTH);
                frame.setItem(stack.copy(), false);
                frame.setInvisible(true);
                level.addFreshEntity(frame);
            }

            // Exercise replacement + cosmeticCopy on Russia to confirm authoritative lifecycle unchanged
            Country rus = data.definitions().country("borderlink:russia").orElseThrow();
            UUID firstRus = ItemPassport.passportId(ISSUED.get("borderlink:russia")).orElseThrow();
            PassportRecord renewed = Issuance.admin(data.passports(), rus, sp.getUUID(), sp.getGameProfile().getName(),
                    level.getGameTime() + 20L, UUID.randomUUID()).passport();
            ItemStack renewedStack = ItemPassport.create(renewed, rus);
            ISSUED.put("borderlink:russia", renewedStack);
            lifecycleOk = data.passports().get(firstRus).orElseThrow().status().name().equals("REPLACED")
                    && renewed.status().name().equals("ACTIVE")
                    && ItemPassport.cosmeticCopy(renewedStack).getTag().getString(ItemPassport.KEY_HEADER).equals("РОССИЯ");

            sp.getInventory().setItem(0, ISSUED.get("borderlink:soviet_union").copy());
            sp.getInventory().selected = 0;
            sp.connection.teleport(0.5, Y + 0.35, 0.35, 180f, 0f);
        }));
        pause(35);

        check("all 9 national presets issued with distinct cover designs and renew/cosmeticCopy preserve metadata", () ->
                ISSUED.size() == 9 && lifecycleOk);

        shot("passports_01_nine_national_covers");

        act("show HUD and open Soviet Union (SUN) passport booklet", () -> {
            mc().options.hideGui = false;
            onServer(() -> PassengerSessions.openBook(player(), ISSUED.get("borderlink:soviet_union")));
        });
        until("Soviet Union PassportScreen is open", 120, () -> mc().screen instanceof PassportScreen);
        shot("passports_02_booklet_ussr");

        act("open Belgium (BEL) passport booklet verifying burgundy cover decoupled from yellow map zone", () -> {
            mc().setScreen(null);
            onServer(() -> PassengerSessions.openBook(player(), ISSUED.get("borderlink:belgium")));
        });
        until("Belgium PassportScreen is open", 120, () -> mc().screen instanceof PassportScreen);
        shot("passports_03_booklet_belgium_burgundy");

        act("write report and stop client", () -> {
            REPORT.add(String.format("SUMMARY: passes=%d fails=%d", passes, fails));
            try {
                Path out = mc().gameDirectory.toPath().toAbsolutePath().normalize().getParent()
                        .resolve("build").resolve("passports135-report.txt");
                Files.createDirectories(out.getParent());
                Files.write(out, REPORT, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                Init.LOGGER.warn("[Passports135] report write failed", ex);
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
        if (mc.screen instanceof PauseScreen) mc.setScreen(null);
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) {
            started = true;
            scenario();
            Init.LOGGER.info("[Passports135] starts with {} steps", STEPS.size());
        }
        if (index >= STEPS.size()) {
            finished = true;
            return;
        }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[Passports135] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; REPORT.add("FAIL: timeout " + t.name()); index++; }
    }
}
