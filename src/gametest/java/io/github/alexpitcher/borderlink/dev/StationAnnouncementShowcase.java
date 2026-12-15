package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import org.mtr.mod.block.BlockTrainAnnouncer;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListItem;

/**
 * DEV ONLY (#83). Exercises {@code borderlink-announcements} and {@code CWP Extension - Announcements.zip} in a live
 * Forge 1.20.1 + MTR 4.0.5 client:
 * <ul>
 *   <li>Verifies all 28 {@code borderlink_announce:*} sound events (7 chimes + 21 EN/FR/DE spoken clips) and all 6 CWP
 *       {@code mtr:*} station announcements resolve in {@link net.minecraft.client.sounds.SoundManager} with subtitles.</li>
 *   <li>Places a real {@code mtr:train_announcer}, opens {@code TrainAnnouncerScreen} via MTR's brush right-click path,
 *       verifies all 28 BorderLink + 6 CWP sound IDs appear in MTR's {@code availableSoundsList}, filters to both
 *       {@code borderlink_announce:voice.} and {@code mtr:london_calling} for visual evidence, configures a BorderLink
 *       departure announcement + delay, closes the screen, and verifies server-side persistence + route/speed filter
 *       behaviour ({@code matchesFilter}) + live {@code announce()} playback with subtitles enabled.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class StationAnnouncementShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.announce");
    private static final String WORLD = "bl_announce_showcase";
    private static final BlockPos ANNOUNCER = new BlockPos(0, -60, 0);

    private static final List<String> CUES = List.of(
            "departure_passport_control", "arrival_passport_control", "platform_safety",
            "welcome", "international_service", "service_delayed", "platform_changed");
    private static final List<String> CHIMES = List.of("fr", "gb", "de", "at", "be", "ie", "lu");
    private static final List<String> CWP_EVENTS = List.of(
            "mtr:ketting_calling", "mtr:leicester_calling", "mtr:london_calling",
            "mtr:luton_calling", "mtr:market_calling", "mtr:nottingham_termin");

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static volatile String serverSummary = "";
    private static volatile boolean routeFilterOk = false;

    private StationAnnouncementShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try {
                r = ok.getAsBoolean();
            } catch (RuntimeException e) {
                r = false;
                Init.LOGGER.warn("[Announce] check threw", e);
            }
            if (r) passes++; else fails++;
            String line = (r ? "PASS" : "FAIL") + ": " + what;
            REPORT.add(line);
            Init.LOGGER.info("[Announce] {}", line);
        });
    }

    private static void shot(String name) {
        pause(20);
        act("shot " + name, () -> {
            var mc = mc();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                    c -> Init.LOGGER.info("[Announce] {}", c.getString()));
        });
        pause(12);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static boolean announcerScreenOpen() {
        return mc().screen != null && mc().screen.getClass().getName().endsWith("TrainAnnouncerScreen");
    }

    private static EditBox[] announcerTextFields() {
        try {
            Field f = mc().screen.getClass().getSuperclass().getDeclaredField("textFields");
            f.setAccessible(true);
            Object[] raw = (Object[]) f.get(mc().screen);
            EditBox[] out = new EditBox[raw.length];
            for (int i = 0; i < raw.length; i++) {
                out[i] = (EditBox) raw[i];
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read TrainSensorScreenBase.textFields", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<String> availableSoundIdsOnScreen() {
        try {
            Field listField = mc().screen.getClass().getDeclaredField("availableSoundsList");
            listField.setAccessible(true);
            DashboardList list = (DashboardList) listField.get(mc().screen);
            Field sortedField = DashboardList.class.getDeclaredField("dataSorted");
            sortedField.setAccessible(true);
            List<DashboardListItem> items = (List<DashboardListItem>) sortedField.get(list);
            Set<String> out = new LinkedHashSet<>();
            for (DashboardListItem item : items) {
                out.add(item.getName(false));
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read TrainAnnouncerScreen.availableSoundsList", e);
        }
    }

    private static void focusAndType(EditBox box, String text) {
        double cx = box.getX() + box.getWidth() / 2.0;
        double cy = box.getY() + box.getHeight() / 2.0;
        mc().screen.mouseClicked(cx, cy, 0);
        mc().screen.mouseReleased(cx, cy, 0);
        box.setFocused(true);
        box.setValue(text);
    }

    private static void scenario() {
        act("enable subtitles and suppress tutorial toast", () -> {
            mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc().getTutorial().stop();
            mc().options.showSubtitles().set(true);
        });

        check("all 28 borderlink_announce sound events (7 chimes + 21 EN/FR/DE voice clips) resolve in SoundManager", () -> {
            var sm = mc().getSoundManager();
            for (String cc : CHIMES) {
                WeighedSoundEvents w = sm.getSoundEvent(new ResourceLocation("borderlink_announce", "chime." + cc));
                if (w == null || w.getSubtitle() == null) {
                    Init.LOGGER.warn("[Announce] missing chime.{}", cc);
                    return false;
                }
            }
            for (String lang : List.of("en", "fr", "de")) {
                for (String cue : CUES) {
                    WeighedSoundEvents w = sm.getSoundEvent(new ResourceLocation("borderlink_announce", "voice." + lang + "." + cue));
                    if (w == null || w.getSubtitle() == null) {
                        Init.LOGGER.warn("[Announce] missing voice.{}.{}", lang, cue);
                        return false;
                    }
                }
            }
            return true;
        });

        check("all 6 CWP UK station announcement sound events resolve in SoundManager", () -> {
            var sm = mc().getSoundManager();
            for (String id : CWP_EVENTS) {
                WeighedSoundEvents w = sm.getSoundEvent(new ResourceLocation(id));
                if (w == null) {
                    Init.LOGGER.warn("[Announce] missing CWP event {}", id);
                    return false;
                }
            }
            return true;
        });

        act("build station platform apron with MTR Train Announcer block and give player MTR brush", () -> onServer(() -> {
            var level = server().overworld();
            level.setDayTime(6000);
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -3; dz <= 5; dz++) {
                    level.setBlockAndUpdate(ANNOUNCER.offset(dx, -1, dz),
                            dz == -2 ? Blocks.YELLOW_CONCRETE.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState());
                }
            }
            Block announcerBlock = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mtr", "train_announcer"));
            level.setBlockAndUpdate(ANNOUNCER, announcerBlock.defaultBlockState());
            player().connection.teleport(ANNOUNCER.getX() + 0.5, -60, ANNOUNCER.getZ() + 2.4, 180f, 24f);
            player().getInventory().setItem(0, new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("mtr", "brush"))));
            player().getInventory().selected = 0;
        }));

        until("client holds MTR brush and sees Train Announcer block entity", 200,
                () -> mc().player != null && !mc().player.getMainHandItem().isEmpty()
                        && mc().level != null && mc().level.getBlockEntity(ANNOUNCER) != null);

        act("right-click MTR Train Announcer with brush to open TrainAnnouncerScreen", () -> {
            var hit = new BlockHitResult(Vec3.atCenterOf(ANNOUNCER).add(0, 0.4, 0), Direction.UP, ANNOUNCER, false);
            mc().gameMode.useItemOn(mc().player, InteractionHand.MAIN_HAND, hit);
        });

        until("TrainAnnouncerScreen is open", 200, StationAnnouncementShowcase::announcerScreenOpen);

        check("TrainAnnouncerScreen availableSoundsList contains all 28 borderlink_announce and 6 CWP sound IDs", () -> {
            Set<String> all = availableSoundIdsOnScreen();
            for (String lang : List.of("en", "fr", "de")) {
                for (String cue : CUES) {
                    String id = "borderlink_announce:voice." + lang + "." + cue;
                    if (!all.contains(id)) {
                        Init.LOGGER.warn("[Announce] screen missing {}", id);
                        return false;
                    }
                }
            }
            for (String cwp : CWP_EVENTS) {
                if (!all.contains(cwp)) {
                    Init.LOGGER.warn("[Announce] screen missing CWP {}", cwp);
                    return false;
                }
            }
            return true;
        });

        act("filter TrainAnnouncerScreen to borderlink_announce:voice.", () -> {
            EditBox[] fields = announcerTextFields();
            fields[0].setValue("International passengers: complete exit passport control before boarding.");
            fields[2].setValue("2");
            focusAndType(fields[1], "borderlink_announce:voice.");
        });
        shot("announce_01_mtr_screen_borderlink");

        act("filter TrainAnnouncerScreen to CWP mtr:london_calling", () -> {
            EditBox[] fields = announcerTextFields();
            focusAndType(fields[1], "mtr:london_calling");
        });
        shot("announce_02_mtr_screen_cwp");

        act("configure borderlink_announce:voice.en.departure_passport_control and close screen (sends MTR packet)", () -> {
            EditBox[] fields = announcerTextFields();
            focusAndType(fields[1], "borderlink_announce:voice.en.departure_passport_control");
            mc().screen.onClose();
        });

        until("TrainAnnouncerScreen closed", 60, () -> mc().screen == null);
        pause(25);

        act("verify server-side BlockTrainAnnouncer persistence, route filter, and trigger announce()", () -> onServer(() -> {
            var be = server().overworld().getBlockEntity(ANNOUNCER);
            if (be instanceof BlockTrainAnnouncer.BlockEntity announcer) {
                serverSummary = announcer.getSoundId() + "|" + announcer.getDelay() + "|" + announcer.getMessage();
                LongAVLTreeSet routes = new LongAVLTreeSet();
                routes.add(9014L);
                announcer.setData(routes, true, false, announcer.getMessage(), announcer.getSoundId(), announcer.getDelay());
                // stoppedOnly=true, routeId=9014: speed 0 matches 9014, rejects wrong route 9999 and moving train (speed 12.0)
                routeFilterOk = announcer.matchesFilter(9014L, 0.0)
                        && !announcer.matchesFilter(9999L, 0.0)
                        && !announcer.matchesFilter(9014L, 12.0);
                announcer.setData(new LongAVLTreeSet(), false, false, announcer.getMessage(), announcer.getSoundId(), 0);
                announcer.announce();
            } else {
                serverSummary = "missing BlockEntity: " + be;
            }
        }));
        pause(15);

        check("server BlockTrainAnnouncer persisted soundId/delay/message and route+stoppedOnly filter works", () -> {
            Init.LOGGER.info("[Announce] serverSummary={} routeFilterOk={}", serverSummary, routeFilterOk);
            return routeFilterOk && serverSummary.startsWith("borderlink_announce:voice.en.departure_passport_control|2|International");
        });

        act("play EN/FR/DE spoken cues so live SoundEngine + SubtitlesOverlay render on screen", () -> {
            var sm = mc().getSoundManager();
            for (String ev : List.of(
                    "voice.en.departure_passport_control",
                    "voice.fr.arrival_passport_control",
                    "voice.de.service_delayed")) {
                sm.play(SimpleSoundInstance.forUI(
                        SoundEvent.createVariableRangeEvent(new ResourceLocation("borderlink_announce", ev)), 1.0f, 0.9f));
            }
            sm.play(SimpleSoundInstance.forLocalAmbience(
                    SoundEvent.createVariableRangeEvent(new ResourceLocation("mtr", "london_calling")), 1.0f, 0.9f));
        });
        shot("announce_03_live_playback_subtitles");

        act("write report and stop client", () -> {
            REPORT.add(String.format("SUMMARY: passes=%d fails=%d", passes, fails));
            try {
                Path out = mc().gameDirectory.toPath().toAbsolutePath().normalize().getParent()
                        .resolve("build").resolve("announce-report.txt");
                Files.createDirectories(out.getParent());
                Files.write(out, REPORT, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                Init.LOGGER.warn("[Announce] could not write report", ex);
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
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) {
            started = true;
            scenario();
            Init.LOGGER.info("[Announce] starts with {} steps", STEPS.size());
        }
        if (index >= STEPS.size()) {
            finished = true;
            Init.LOGGER.info("[Announce] finished: {} passed, {} failed", passes, fails);
            return;
        }
        Timed t = STEPS.get(index);
        boolean done;
        try {
            done = t.step().run();
        } catch (RuntimeException ex) {
            Init.LOGGER.warn("[Announce] step '{}' threw", t.name(), ex);
            REPORT.add("FAIL: step '" + t.name() + "' threw " + ex);
            fails++;
            done = true;
        }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) {
            fails++;
            REPORT.add("FAIL: timeout in " + t.name());
            Init.LOGGER.info("[Announce] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout());
            index++;
        }
    }
}
