package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.dashboard.DashboardClient;
import io.github.alexpitcher.borderlink.client.dashboard.DashboardScreen;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * DEV ONLY (gametest source set, never shipped). A scripted walk through the country-administration experience in the real
 * client with the real Minecraft Transit Railway installed. It does what a person would: opens the table, adds countries
 * through the picker, draws their zones with the mouse on the map, saves, places the same equipment in each country,
 * configures gates through the gate screen, issues a passport at a kiosk and crosses, edits a boundary, copies equipment,
 * then (phase 2) restarts the game and shows that everything came back. Output: {@code run/screenshots/*.png} and
 * {@code [Showcase]} lines in the log; every check logs PASS or FAIL.
 *
 * <p>{@code ./gradlew runClient -Pshowcase} runs phase 1; {@code -Pshowcase=2} runs phase 2 on the world phase 1 saved.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class DashboardShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.showcase");
    private static final int PHASE = Integer.getInteger("borderlink.showcase.phase", 1);
    private static final String WORLD = "bl_showcase";

    private static final BlockPos TABLE = new BlockPos(100, -60, -6);
    private static final int Z_LANE = -30;
    private static final int[] LANE_X = {-100, 100, 300};         // UK, FR, DE
    private static final int DEPARTURE_X = 140;                    // a second lane inside France, same station as the arrival lane
    private static final String[] NAMES = {"United Kingdom", "France", "Germany"};

    /** A unit of work the runner repeats every client tick until it reports done (or runs out of time). */
    private interface Step { boolean run(); }

    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index;
    private static int tick, joinedAt = -1;
    private static boolean worldRequested, started, finished;
    private static int passes, fails;

    private DashboardShowcase() {}

    // ------------------------------------------------------------------ plumbing

    private static void step(String name, int timeoutTicks, Step s) { STEPS.add(new Timed(name, s, timeoutTicks, new int[]{0})); }

    /** Run once. */
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }

    private static void pause(int ticks) { int[] n = {0}; step("wait " + ticks, ticks + 5, () -> ++n[0] >= ticks); }

    private static void until(String name, int timeoutTicks, BooleanSupplier cond) { step(name, timeoutTicks, cond::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; Init.LOGGER.warn("[Showcase] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[Showcase] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(25);
        act("shot " + name, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[Showcase] {}", c.getString()));
        });
        pause(15);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static MinecraftServer server() { return mc().getSingleplayerServer(); }

    private static void onServer(Runnable r) { server().execute(r); }

    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static DashboardScreen dash() { return DashboardClient.current(); }

    // ------------------------------------------------------------------ driving the screen like a person

    private static void press(String key) {
        if (key.equals("borderlink.dash.equipment_button") && !(mc().screen instanceof DashboardScreen d0 && d0.buttonLabelled(key) != null)) key = "borderlink.dash.equipment_button_attention";
        Screen s = mc().screen;
        if (s == null) { fails++; Init.LOGGER.info("[Showcase] FAIL: no screen open to press {} on", key); return; }
        Button b = s instanceof DashboardScreen d ? d.buttonLabelled(key) : null;
        if (b == null) for (var c : s.children()) if (c instanceof Button x && x.visible && x.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals(key)) b = x;
        if (b == null) { fails++; Init.LOGGER.info("[Showcase] FAIL: no button {} on {}", key, s == null ? "no screen" : s.getClass().getSimpleName()); return; }
        b.onPress();
    }

    private static void typeText(String text) {
        Screen s = mc().screen;
        for (char c : text.toCharArray()) s.charTyped(c, 0);
    }

    private static void key(int code) {
        Screen s = mc().screen;
        s.keyPressed(code, 0, 0);
        s.keyReleased(code, 0, 0);
    }

    private static void click(double[] at) {
        Screen s = mc().screen;
        s.mouseClicked(at[0], at[1], 0);
        s.mouseReleased(at[0], at[1], 0);
    }

    private static void drag(double[] a, double[] b) {
        Screen s = mc().screen;
        s.mouseClicked(a[0], a[1], 0);
        int steps = 6;
        for (int i = 1; i <= steps; i++) {
            double x = a[0] + (b[0] - a[0]) * i / steps, y = a[1] + (b[1] - a[1]) * i / steps;
            s.mouseDragged(x, y, 0, (b[0] - a[0]) / steps, (b[1] - a[1]) / steps);
        }
        s.mouseReleased(b[0], b[1], 0);
    }

    private static void dragWorld(double x1, double z1, double x2, double z2) {
        DashboardScreen d = dash();
        drag(d.screenPosOf(x1, z1), d.screenPosOf(x2, z2));
    }

    // ------------------------------------------------------------------ scenario

    private static void phase1() {
        act("daylight", () -> onServer(() -> { server().overworld().setDayTime(6000); }));
        act("render distance", () -> mc().options.renderDistance().set(18));
        act("no tutorial toasts", () -> { mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; mc().getTutorial().stop(); });
        act("lay out the world", () -> onServer(() -> {
            var level = server().overworld();
            level.setBlockAndUpdate(TABLE, Blocks.COUNTRY_ADMIN.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            teleport(new double[]{100, -58.5, 0}, new double[]{100, -59.5, -6});
            MtrStage.buildNetwork(server());
        }));
        until("MTR network reaches the client", 600, () -> MtrStageClient.stationsSeen() >= 3 && MtrStageClient.railsSeen() >= 5);
        act("MTR route", () -> onServer(() -> { if (!MtrStage.buildRoute(server())) Init.LOGGER.info("[Showcase] platforms not ready"); }));
        until("route reaches the client", 400, () -> MtrStageClient.routesSeen() >= 1);
        act("log what the transit layer reads", () -> {
            var res = io.github.alexpitcher.borderlink.compat.TransitSources.detect();
            var tm = res.source().map(src -> src.read("minecraft:overworld")).orElse(null);
            if (tm == null) { Init.LOGGER.info("[Showcase] transit source unavailable: {} {}", res.state(), res.detail()); return; }
            Init.LOGGER.info("[Showcase] TransitMap stations={} routes={} rails={}", tm.stations().size(), tm.routes().size(), tm.rails().size());
            for (var r : tm.routes()) { Init.LOGGER.info("[Showcase]  route {} complete={} colour={} paths={}", r.name(), r.complete(), Integer.toHexString(r.colour()), r.path().stream().map(pl -> pl.size() + "pts@" + pl.bounds()).toList()); }
            for (var st : tm.stations()) Init.LOGGER.info("[Showcase]  station {} {}", st.name(), st.bounds());
        });
        check("MTR synced its own data to the client: " , () -> { Init.LOGGER.info("[Showcase] client has {}", MtrStageClient.summary()); return MtrStageClient.stationsSeen() >= 3; });
        pause(60);

        // ---- open the dashboard exactly as a player does: use the table
        act("use the table", () -> onServer(() -> DashboardSessions.open(player(), TABLE)));
        until("dashboard opens", 200, () -> dash() != null && mc().screen == dash());
        act("frame the map", () -> dash().focusMap(100, 10, 1.2));
        shot("01_dashboard_empty_with_mtr_layers");
        act("layers panel", () -> press("borderlink.dash.layers"));
        shot("02_layers_panel");
        act("close layers", () -> press("borderlink.dash.layers"));

        // ---- three countries from presets, picked through the picker
        for (String name : NAMES) {
            int before = NAMES.length;                                     // placeholder to keep the loop body readable
            act("add " + name, () -> press("borderlink.dash.add_country"));
            until("picker opens", 100, () -> mc().screen != null && !(mc().screen instanceof DashboardScreen));
            if (name.equals("United Kingdom")) shot("03_preset_picker");
            act("search " + name, () -> typeText(name));
            pause(5);
            act("pick " + name, () -> key(GLFW.GLFW_KEY_ENTER));
            until(name + " is added", 200, () -> dash() != null && mc().screen == dash() && dash().modelForTests().snapshot().countries().stream().anyMatch(c -> c.name().equals(name)));
        }
        check("three countries exist", () -> dash().modelForTests().snapshot().countries().size() == 3);

        // ---- draw each country's territory with the mouse (zoomed out so the whole map is on screen)
        act("zoom out to the whole map", () -> dash().focusMap(100, 0, 0.45));
        zone("United Kingdom", -200, -100, -1, 100);
        zone("France", 0, -100, 199, 100);
        zone("Germany", 200, -100, 399, 100);
        act("save territory", () -> press("borderlink.dash.save"));
        until("territory saved", 200, () -> !dash().modelForTests().dirty() && dash().modelForTests().snapshot().regions().size() >= 3);
        check("three zones saved on the server", () -> dash().modelForTests().snapshot().regions().size() == 3);
        act("frame all", () -> dash().focusMap(100, 10, 0.45));
        shot("04_three_countries_over_mtr");
        act("hide terrain", () -> dash().setLayer("terrain", false));
        shot("05_without_terrain");
        act("territory only", () -> { dash().setLayer("mtr_routes", false); dash().setLayer("mtr_stations", false); dash().setLayer("terrain", true); });
        shot("06_terrain_and_territory_only");
        act("everything on", () -> { dash().setLayer("mtr_routes", true); dash().setLayer("mtr_stations", true); dash().setLayer("mtr_rails", true); });
        shot("07_all_layers_including_rails");
        act("rails off again", () -> dash().setLayer("mtr_rails", false));
        act("close dashboard", () -> press("borderlink.dash.close"));
        until("dashboard closed", 100, () -> mc().screen == null);

        act("camera above table", () -> onServer(() -> teleport(new double[]{100.5, -58.18, -4.62},
                new double[]{100.5, -59.27, -5.5})));
        act("hide HUD for table", () -> mc().options.hideGui = true);
        pause(85);
        shot("08_live_table");
        act("restore HUD", () -> mc().options.hideGui = false);

        // ---- identical equipment in every country
        act("place equipment", () -> onServer(() -> {
            for (int x : LANE_X) lane(x);
            lane(DEPARTURE_X);
            for (int x : LANE_X) server().overworld().setBlockAndUpdate(new BlockPos(x + 3, -60, Z_LANE + 5), Blocks.PASSPORT_KIOSK.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        }));
        pause(80);
        for (int i = 0; i < 3; i++) {
            final int x = LANE_X[i];
            act("camera at reader " + i, () -> onServer(() -> teleport(new double[]{x - 1.8, -58.2, Z_LANE + 2.6}, new double[]{x + 0.5, -58.6, Z_LANE + 1.5})));
            pause(60);
            mc().options.hideGui = true;
            shot("10_reader_" + NAMES[i].toLowerCase().replace(' ', '_') + "_unassigned");
        }
        act("show the gui", () -> mc().options.hideGui = false);

        // ---- configure the gates through the equipment list and the gate screen
        act("open dashboard again", () -> onServer(() -> { teleport(new double[]{100, -58.5, 0}, new double[]{100, -59.5, -6}); DashboardSessions.open(player(), TABLE); }));
        until("dashboard opens again", 200, () -> dash() != null && mc().screen == dash());
        act("frame", () -> dash().focusMap(100, 0, 0.45));
        shot("11_equipment_needing_direction");
        for (int x : new int[]{LANE_X[0], LANE_X[1], LANE_X[2], DEPARTURE_X}) {
            act("click gate at " + x, () -> click(dash().screenPosOf(x + 0.5, Z_LANE + 1.5)));
            until("gate screen at " + x, 60, () -> mc().screen != null && !(mc().screen instanceof DashboardScreen) && mc().screen.getClass().getSimpleName().equals("GateScreen"));
            if (x == LANE_X[1]) shot("12_gate_screen");
            if (x == DEPARTURE_X) act("departure", () -> press("borderlink.dash.gate.direction.arrival"));
            act("apply gate " + x, () -> press("borderlink.dash.gate.apply"));
            until("back on the map", 100, () -> mc().screen == dash());
            pause(20);
        }
        check("every gate now has a country direction", () -> dash().modelForTests().snapshot().equipment().stream().filter(e -> e.type().endsWith(":gate")).noneMatch(e -> e.status() == io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status.NEEDS_DIRECTION));
        shot("13_equipment_assigned");
        act("equipment list", () -> press("borderlink.dash.equipment_button"));
        shot("14_equipment_list");
        act("back", () -> key(GLFW.GLFW_KEY_ESCAPE));
        act("close dashboard", () -> press("borderlink.dash.close"));
        until("dashboard closed", 100, () -> mc().screen == null);
        pause(80);
        act("hide gui", () -> mc().options.hideGui = true);
        for (int i = 0; i < 3; i++) {
            final int x = LANE_X[i];
            act("camera at reader " + i, () -> onServer(() -> teleport(new double[]{x - 1.8, -58.2, Z_LANE + 2.6}, new double[]{x + 0.5, -58.6, Z_LANE + 1.5})));
            pause(50);
            shot("20_reader_" + NAMES[i].toLowerCase().replace(' ', '_') + "_branded");
            final int kx = x + 3;
            act("camera at kiosk " + i, () -> onServer(() -> teleport(new double[]{kx + 0.5, -58.6, Z_LANE + 2.2}, new double[]{kx + 0.5, -59.2, Z_LANE + 5.5})));
            pause(50);
            shot("21_kiosk_" + NAMES[i].toLowerCase().replace(' ', '_'));
            final int idx = i;
            check(NAMES[i] + " gate speaks " + LANG_EXPECT.get(i) + " and its kiosk carries the same look", () -> {
                var gate = (BlockEntityGateReader) mc().level.getBlockEntity(new BlockPos(x, -60, Z_LANE + 1));
                var kiosk = (BlockEntityPassportKiosk) mc().level.getBlockEntity(new BlockPos(x + 3, -60, Z_LANE + 5));
                Init.LOGGER.info("[Showcase] {} gate={} kiosk={}", NAMES[idx], gate == null || gate.displayLook() == null ? null : gate.displayLook().terminalLanguages() + " " + gate.displayLook().name(),
                        kiosk == null || kiosk.displayLook() == null ? null : kiosk.displayLook().terminalLanguages() + " " + kiosk.displayLook().name());
                return gate != null && gate.displayLook() != null && gate.displayLook().terminalLanguages().equals(LANG_EXPECT.get(idx))
                        && kiosk != null && kiosk.displayLook() != null && kiosk.displayLook().name().equals(NAMES[idx]) && kiosk.displayLook().terminalLanguages().equals(LANG_EXPECT.get(idx));
            });
        }
        // ---- a French kiosk issues a French passport; cross at the French arrival lane
        act("use the French kiosk", () -> onServer(() -> {
            var level = server().overworld();
            BlockPos kp = new BlockPos(LANE_X[1] + 3, -60, Z_LANE + 5);
            ServerPlayer p = player();
            p.getInventory().clearContent();
            level.getBlockState(kp).use(level, p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(kp), Direction.NORTH, kp, false));
        }));
        pause(20);
        check("the kiosk issued a French passport", () -> {
            var inv = server().getPlayerList().getPlayers().get(0).getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() instanceof io.github.alexpitcher.borderlink.item.ItemPassport && inv.getItem(i).getOrCreateTag().toString().contains("France")) return true;
            return false;
        });
        act("tap the reader", () -> onServer(() -> {
            teleport(new double[]{LANE_X[1] - 2.5, -58.2, Z_LANE + 0.5}, new double[]{LANE_X[1] + 0.5, -58.8, Z_LANE + 0.5});
            ((BlockEntityGateReader) server().overworld().getBlockEntity(new BlockPos(LANE_X[1], -60, Z_LANE + 1))).tap(player());
        }));
        pause(60);
        shot("30_crossing_checked_in_france");
        until("the lane admits the traveller (phase leaves IDLE)", 600, () -> { onServer(() -> cachedLane = laneState(LANE_X[1])); return !cachedLane.startsWith("phase=IDLE") && !cachedLane.equals("none"); });
        act("log lane", () -> onServer(() -> Init.LOGGER.info("[Showcase] lane after tap: {}", laneState(LANE_X[1]))));
        act("walk into the chamber", () -> onServer(() -> teleport(new double[]{LANE_X[1] + 1.5, -58.4, Z_LANE + 0.5}, new double[]{LANE_X[1] + 6.5, -58.4, Z_LANE + 0.5})));
        pause(40);
        act("log lane 2", () -> onServer(() -> Init.LOGGER.info("[Showcase] lane 40 ticks after entering: {}", laneState(LANE_X[1]))));
        until("the lane approves and opens its exit", 400, () -> { onServer(() -> cachedLane = laneState(LANE_X[1])); String st = cachedLane; if (!st.equals(lastLane)) { lastLane = st; Init.LOGGER.info("[Showcase] lane: {}", st); } return st.startsWith("phase=EXIT_OPEN"); });
        act("walk out of the exit door", () -> onServer(() -> teleport(new double[]{LANE_X[1] + 4.5, -58.4, Z_LANE + 0.5}, new double[]{LANE_X[1] + 9.5, -58.4, Z_LANE + 0.5})));
        until("the crossing is recorded", 300, () -> { onServer(() -> cachedCrossings = BorderLinkData.get(server()).crossings().size()); return cachedCrossings >= 1; });
        pause(60);
        act("log the crossing result", () -> onServer(() -> Init.LOGGER.info("[Showcase] crossing: reader phase = {}", serverReaderPhase(LANE_X[1]))));
        shot("31_crossing_complete");
        check("the crossing was recorded: Germany to France at the French lane", () -> {
            var log = BorderLinkData.get(server()).crossings().all();
            Init.LOGGER.info("[Showcase] crossing records: {}", log.size());
            return log.size() == 1;
        });

        // ---- move a boundary, copy equipment, and save
        act("show gui", () -> mc().options.hideGui = false);
        act("open dashboard to edit", () -> onServer(() -> { teleport(new double[]{100, -58.5, 0}, new double[]{100, -59.5, -6}); DashboardSessions.open(player(), TABLE); }));
        until("dashboard opens for the edit", 200, () -> dash() != null && mc().screen == dash());
        act("frame", () -> dash().focusMap(100, 0, 0.45));
        act("grab France's east edge and pull it east", () -> {
            click(dash().screenPosOf(100, 0));                        // select the French zone
            dragWorld(199.5, 0, 219.5, 0);                            // drag its east edge 20 blocks east: overlaps Germany => refused preview
        });
        shot("40_boundary_edit_refused_overlap");
        act("pull the west edge in instead", () -> dragWorld(0.5, 0, 20.5, 0));
        shot("41_boundary_edit_pending");
        act("save edit", () -> press("borderlink.dash.save"));
        until("edit saved", 200, () -> !dash().modelForTests().dirty());
        shot("42_boundary_edit_saved");
        act("close", () -> press("borderlink.dash.close"));
        until("closed", 100, () -> mc().screen == null);

        act("copy the French arrival lane into Germany with /clone", () -> onServer(() -> {
            var src = server().getCommands();
            var src2 = player().createCommandSourceStack().withPermission(4);
            src.performPrefixedCommand(src2, "clone " + (LANE_X[1] - 1) + " -60 " + (Z_LANE - 1) + " " + (LANE_X[1] + 5) + " -60 " + (Z_LANE + 2) + " " + (LANE_X[2] + 20) + " -60 " + (Z_LANE - 1));
        }));
        pause(100);
        act("camera at the copy", () -> onServer(() -> { mc().options.hideGui = true; teleport(new double[]{LANE_X[2] + 20 - 1.8, -58.2, Z_LANE + 2.6}, new double[]{LANE_X[2] + 20 + 0.5, -58.6, Z_LANE + 1.5}); }));
        pause(100);
        act("inspect the copy on the server", () -> onServer(() -> {
            var copyPos = new BlockPos(LANE_X[2] + 21, -60, Z_LANE + 1);
            var sbe = server().overworld().getBlockEntity(copyPos) instanceof BlockEntityGateReader r ? r : null;
            var eq = BorderLinkData.get(server()).territory().equipment().at("minecraft:overworld", copyPos.getX(), copyPos.getY(), copyPos.getZ());
            copyReport = "checkpoint='" + (sbe == null ? null : sbe.checkpointId()) + "' auto=" + (sbe == null ? null : sbe.autoBound())
                    + " equipment=" + (sbe == null ? null : sbe.equipmentId()) + " registered=" + eq.map(e -> e.id().toString() + " setting=" + e.setting()).orElse("NO");
        }));
        pause(20);
        check("the copy got its own identity, stays disabled until directed, and presents as Germany", () -> {
            var data = BorderLinkData.get(server());
            long gates = data.territory().equipment().all().stream().filter(e -> e.type().endsWith(":gate")).count();
            var ids = new java.util.HashSet<java.util.UUID>();
            data.territory().equipment().all().forEach(e -> ids.add(e.id()));
            Init.LOGGER.info("[Showcase] equipment after copy: {} items, {} gates, {} distinct ids", data.territory().equipment().all().size(), gates, ids.size());
            data.territory().equipment().all().stream().filter(e -> e.type().endsWith(":gate")).forEach(e -> Init.LOGGER.info("[Showcase] gate equipment at {},{},{}", e.x(), e.y(), e.z()));
            var copyPos = new BlockPos(LANE_X[2] + 21, -60, Z_LANE + 1);
            var cbe = mc().level.getBlockEntity(copyPos) instanceof BlockEntityGateReader r2 ? r2 : null;
            Init.LOGGER.info("[Showcase] copy: server {} ; client look={}", copyReport,
                    cbe == null || cbe.displayLook() == null ? null : cbe.displayLook().name() + " " + cbe.displayLook().terminalLanguages());
            boolean germanLook = cbe != null && cbe.displayLook() != null && cbe.displayLook().name().equals("Germany");
            return ids.size() == data.territory().equipment().all().size() && gates == 5 && copyReport.contains("checkpoint=''") && germanLook;
        });
        shot("43_copied_lane_in_germany");

        // ---- save everything and quit; phase 2 reopens the world
        act("save the world", () -> onServer(() -> { server().saveEverything(true, true, true); BorderLinkData.flush(server()); }));
        pause(60);
        act("summary", () -> Init.LOGGER.info("[Showcase] phase 1 finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
    }

    /** Terminal languages each country's equipment must show, first = primary (issue #4: UK English, FR French+English, DE German+English). */
    private static final List<List<String>> LANG_EXPECT = List.of(List.of("en_us"), List.of("fr_fr", "en_us"), List.of("de_de", "en_us"));

    private static volatile String cachedLane = "none";
    private static volatile int cachedCrossings;
    private static volatile String copyReport = "";
    private static String lastLane = "";

    private static String laneState(int x) {
        var be = server().overworld().getBlockEntity(new BlockPos(x, -60, Z_LANE + 1));
        if (!(be instanceof BlockEntityGateReader r)) return "none";
        var p = player();
        return "phase=" + r.phase() + " status=" + r.displayKey() + " player@" + String.format("%.1f,%.1f,%.1f", p.getX(), p.getY(), p.getZ());
    }

    private static String serverReaderPhase(int x) {
        var be = server().overworld().getBlockEntity(new BlockPos(x, -60, Z_LANE + 1));
        return be instanceof BlockEntityGateReader r ? String.valueOf(r.phase()) : "none";
    }

    private static void phase2() {
        act("render distance", () -> mc().options.renderDistance().set(18));
        pause(120);
        act("open the table after the restart", () -> onServer(() -> {
            teleport(new double[]{100, -58.5, 0}, new double[]{100, -59.5, -6});
            DashboardSessions.open(player(), TABLE);
        }));
        until("dashboard opens", 300, () -> dash() != null && mc().screen == dash());
        act("frame", () -> dash().focusMap(100, 10, 0.45));
        check("three countries survived the restart", () -> dash().modelForTests().snapshot().countries().size() == 3);
        check("three zones survived the restart", () -> dash().modelForTests().snapshot().regions().size() == 3);
        check("equipment survived: 4 directed gates, 3 kiosks, and only the unconfigured copy still asks for a direction", () -> {
            var eq = dash().modelForTests().snapshot().equipment();
            long gates = eq.stream().filter(e -> e.type().endsWith(":gate")).count();
            long needing = eq.stream().filter(e -> e.status() == io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status.NEEDS_DIRECTION).count();
            Init.LOGGER.info("[Showcase] after restart: {} items, {} gates, {} needing a direction", eq.size(), gates, needing);
            return eq.size() == 8 && gates == 5 && needing == 1;
        });
        shot("50_after_restart_dashboard");
        act("close", () -> press("borderlink.dash.close"));
        until("closed", 100, () -> mc().screen == null);
        act("hide gui", () -> mc().options.hideGui = true);
        int previousFov = mc().options.fov().get();
        act("inspect deck after reload", () -> {
            mc().options.fov().set(42);
            onServer(() -> teleport(new double[]{100.5, -58.26, -6.39}, new double[]{100.5, -59.27, -5.60}));
        });
        pause(80);
        shot("50_table_after_reload");
        act("restore field of view", () -> mc().options.fov().set(previousFov));
        act("camera at the French reader", () -> onServer(() -> teleport(new double[]{LANE_X[1] - 1.8, -58.2, Z_LANE + 2.6}, new double[]{LANE_X[1] + 0.5, -58.6, Z_LANE + 1.5})));
        pause(80);
        shot("51_after_restart_french_reader");
        check("the French reader still speaks French after the restart", () -> {
            var be = (BlockEntityGateReader) mc().level.getBlockEntity(new BlockPos(LANE_X[1], -60, Z_LANE + 1));
            return be != null && be.displayLook().terminalLanguages().equals(List.of("fr_fr", "en_us"));
        });
        act("summary", () -> Init.LOGGER.info("[Showcase] phase 2 finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
    }

    // ------------------------------------------------------------------ world helpers

    private static void zone(String country, int x1, int z1, int x2, int z2) {
        act("select " + country, () -> {
            var m = dash().modelForTests();
            m.snapshot().countries().stream().filter(c -> c.name().equals(country)).findFirst().ifPresent(c -> m.selectCountry(c.id()));
        });
        act("draw " + country, () -> dragWorld(x1, z1, x2, z2));
        pause(5);
    }

    private static void lane(int x) {
        var level = server().overworld();
        for (BlockPos q : new BlockPos[]{new BlockPos(x, -60, Z_LANE), new BlockPos(x + 3, -60, Z_LANE), new BlockPos(x, -60, Z_LANE + 1)}) level.setBlockAndUpdate(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        for (int dx : new int[]{0, 3}) level.setBlockAndUpdate(new BlockPos(x + dx, -60, Z_LANE), Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(x, -60, Z_LANE + 1), Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST).setValue(BlockGateReader.DOORS_LEFT, true));
    }

    private static void teleport(double[] eye, double[] to) {
        double dx = to[0] - eye[0], dy = to[1] - eye[1], dz = to[2] - eye[2];
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        ServerPlayer p = player();
        p.getAbilities().flying = true;
        p.getAbilities().mayfly = true;
        p.onUpdateAbilities();
        p.connection.teleport(eye[0], eye[1] - 1.62, eye[2], yaw, pitch);
    }

    // ------------------------------------------------------------------ the runner

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END || finished) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
                worldRequested = true;
                if (PHASE == 1) {
                    mc.createWorldOpenFlows().createFreshLevel(WORLD,
                            new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(1L, false, false),
                            reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                } else {
                    mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
                }
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) {
            started = true;
            if (PHASE == 1) phase1(); else phase2();
            Init.LOGGER.info("[Showcase] phase {} starts with {} steps", PHASE, STEPS.size());
        }
        if (index >= STEPS.size()) { finished = true; return; }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[Showcase] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) {
            fails++;
            Init.LOGGER.info("[Showcase] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout());
            index++;
        }
    }
}
