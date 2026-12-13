package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import io.github.alexpitcher.borderlink.client.dashboard.DashboardClient;
import io.github.alexpitcher.borderlink.client.dashboard.DashboardScreen;
import io.github.alexpitcher.borderlink.client.dashboard.layer.DistantTiles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;

/**
 * DEV ONLY. Distant railway coverage in the real client with the real MTR: a railway 6200 blocks east of the player that MTR
 * does not stream to the client (far outside render distance) is drawn on the dashboard map through BorderLink's server tiles.
 * {@code ./gradlew runClient -Pdistant}. Output: {@code run/screenshots/*.png} and {@code [Distant]} PASS/FAIL lines.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class DistantShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.distant");
    private static final String WORLD = "bl_distant_showcase";
    private static final BlockPos TABLE = new BlockPos(100, -60, -6);
    private static final int FAR = 6200;

    private interface Step { boolean run(); }

    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static final List<Long> FAR_PLATFORMS = new ArrayList<>();

    private DistantShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }

    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }

    private static void pause(int ticks) { int[] n = {0}; step("wait " + ticks, ticks + 5, () -> ++n[0] >= ticks); }

    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; Init.LOGGER.warn("[Distant] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[Distant] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(25);
        act("shot " + name, () -> { Minecraft mc = Minecraft.getInstance(); Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[Distant] {}", c.getString())); });
        pause(15);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static MinecraftServer server() { return mc().getSingleplayerServer(); }

    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static DashboardScreen dash() { return DashboardClient.current(); }

    private static void press(String key) {
        var s = mc().screen;
        if (s != null) for (var c : s.children()) if (c instanceof Button b && b.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) { b.onPress(); return; }
        fails++;
        Init.LOGGER.info("[Distant] FAIL: no button {}", key);
    }

    private static void phase() {
        act("daylight", () -> { server().execute(() -> server().overworld().setDayTime(6000)); mc().options.renderDistance().set(10); mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; mc().getTutorial().stop(); });
        act("lay out the world", () -> server().execute(() -> {
            server().overworld().setBlockAndUpdate(TABLE, Blocks.COUNTRY_ADMIN.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            var p = player();
            p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities();
            p.connection.teleport(100, -58, 0, 180f, 20f);
            MtrStage.buildNetwork(server());            // near the player: MTR streams this to the client itself
            MtrStage.buildNetwork(server(), FAR);       // 6200 blocks away: it does not
        }));
        until("MTR streams the near railway", 600, () -> MtrStageClient.stationsSeen() >= 3 && MtrStageClient.railsSeen() >= 5);
        act("ask MTR (server side) which platforms the far railway has", () -> server().execute(() -> {
            org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(server()), new org.mtr.mapping.holder.World(server().overworld()),
                    new DataRequest(java.util.UUID.randomUUID(), new Position(FAR + 100, 0, 10), 500),
                    (DataResponse r) -> {
                        ClientData d = new ClientData();
                        new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(r)), d).write();
                        d.sync();
                        List<Platform> ps = new ArrayList<>(d.platforms);
                        ps.sort((a, b) -> Long.compare(a.getMidPosition().getX(), b.getMidPosition().getX()));
                        Init.LOGGER.info("[Distant] server knows {} far platforms", ps.size());
                        if (ps.size() >= 3) { MtrStage.buildRouteAt(server(), "Far Line|Ligne Lointaine", 0x8E4EC6, ps); FAR_PLATFORMS.add(1L); }
                    }, DataResponse.class);
        }));
        until("the far route was sent", 600, () -> !FAR_PLATFORMS.isEmpty());
        pause(60);
        check("the client's own MTR data has the near stations but NOT the far ones", () -> {
            var d = org.mtr.mod.client.MinecraftClientData.getInstance();
            boolean far = d.stations.stream().anyMatch(s -> s.getMinX() > 3000);
            Init.LOGGER.info("[Distant] MTR streamed to the client: {}; far station present: {}", MtrStageClient.summary(), far);
            return MtrStageClient.stationsSeen() == 3 && !far;
        });
        act("open the dashboard", () -> server().execute(() -> DashboardSessions.open(player(), TABLE)));
        until("dashboard opens", 200, () -> dash() != null && mc().screen == dash());
        act("tiles off, centre on the far railway", () -> { DistantTiles.setEnabled(false); dash().focusMap(FAR + 150, 10, 0.8); });
        pause(40);
        shot("01_before_far_railway_is_not_on_the_map");
        check("without tiles the map holds no far station", () -> DistantTiles.tiles().isEmpty());
        act("tiles on", () -> DistantTiles.setEnabled(true));
        until("a tile arrives", 400, () -> !DistantTiles.tiles().isEmpty());
        pause(60);
        shot("02_after_far_railway_drawn_from_server_tiles");
        check("the far railway is on the map: 3 stations, the far route and its rails came from tiles", () -> {
            var all = io.github.alexpitcher.borderlink.core.dashboard.TransitMerge.merge(io.github.alexpitcher.borderlink.core.dashboard.TransitMap.EMPTY, DistantTiles.tiles(), 0);   // neighbouring tiles overlap: count the merged picture
            var st = all.stations().stream().filter(s -> s.bounds().minX() > 3000).toList();
            var routes = all.routes().stream().filter(r -> r.name().startsWith("Far Line")).toList();
            int rails = all.rails().size();
            Init.LOGGER.info("[Distant] tiles hold {} far stations, {} far routes, {} rails", st.size(), routes.size(), rails);
            return st.size() == 3 && routes.size() == 1 && rails >= 5;
        });
        check("the client's MTR data is untouched by the tiles (still the 3 near stations)", () -> MtrStageClient.stationsSeen() == 3);
        act("zoom out until the view is too wide", () -> dash().focusMap(FAR + 150, 10, 0.05));
        pause(60);
        check("a view too wide for tiles says so and asks for nothing more", DistantTiles::tooWide);
        shot("03_too_wide_asks_to_zoom_in");
        act("back to the near railway", () -> dash().focusMap(100, 10, 1.2));
        pause(60);
        shot("04_near_railway_still_from_mtr_directly");
        act("close", () -> press("borderlink.dash.close"));
        act("summary", () -> Init.LOGGER.info("[Distant] finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END || finished) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(3L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) { started = true; phase(); Init.LOGGER.info("[Distant] starts with {} steps", STEPS.size()); }
        if (index >= STEPS.size()) { finished = true; return; }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[Distant] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; Init.LOGGER.info("[Distant] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }
}
