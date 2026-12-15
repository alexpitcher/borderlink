package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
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
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.VehicleSelectorScreen;

/**
 * DEV ONLY (#80). Verifies on a real Minecraft 1.20.1 + MTR 4.0.5 client:
 * 1) Upgraded-instance pack activation (`borderlink-gbr` + `mtr4_great_british_railways_387_pack_hotfix.zip` with `pack_format: 6`
 *    in `incompatibleResourcePacks`, preserving unrelated `options.txt` settings).
 * 2) All 18 `borderlink_gbr_*` vehicles and all 4 `class_387_gbr_southern_*` vehicles registered in MTR's `CustomResourceLoader`.
 * 3) MTR's real `VehicleSelectorScreen` finds the fleet when searching `"Great British Railways"` and `"GBR"`.
 * 4) Three parallel British station tracks spawn live 3-car GBR Class 800 Intercity, Class 387 Regional, and Class 730 Commuter
 *    trainsets and capture in-game screenshots to `run/screenshots/gbr_ingame_*.png`.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class GbrShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.gbr");
    private static final String WORLD = "bl_gbr_showcase";
    private static final int Y = -60;
    private static final int[] TRACK_Z = {0, 14, 28};

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static volatile boolean dataReady;
    private static final List<Platform> PLATFORMS = new ArrayList<>();
    private static final List<Siding> SIDINGS = new ArrayList<>();
    private static final List<Long> ROUTES = new ArrayList<>();

    private GbrShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int ticks) { int[] n = {0}; step("wait " + ticks, ticks + 5, () -> ++n[0] >= ticks); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }
    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r = false;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { Init.LOGGER.warn("[GBR] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[GBR] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name, boolean hideHud) {
        act("hud " + name, () -> mc().options.hideGui = hideHud);
        pause(20);
        act("shot " + name, () -> Screenshot.grab(mc().gameDirectory, name + ".png", mc().getMainRenderTarget(),
                c -> Init.LOGGER.info("[GBR] {}", c.getString())));
        pause(10);
    }

    private static void aim(double x, double y, double z, float yaw, float pitch) {
        act("aim " + nameOf(x, z), () -> {
            server().execute(() -> {
                ServerPlayer sp = player();
                sp.setGameMode(GameType.SPECTATOR);
                sp.teleportTo(server().overworld(), x, y, z, yaw, pitch);
            });
            if (mc().player != null) {
                mc().options.setCameraType(CameraType.FIRST_PERSON);
                mc().player.setPos(x, y, z);
                mc().player.setYRot(yaw);
                mc().player.setXRot(pitch);
            }
        });
        pause(25);
    }

    private static String nameOf(double x, double z) { return String.format("(%.0f,%.0f)", x, z); }

    private static void send(UpdateDataRequest request) {
        MinecraftServer s = server();
        ServerLevel level = s.overworld();
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(s),
                new org.mtr.mapping.holder.World(level), request,
                (UpdateDataResponse response) -> PacketUpdateData.sendDirectlyToClientDepotUpdate(new ServerWorld(level), response),
                UpdateDataResponse.class);
    }

    private static Rail rail(int x1, int x2, int z, int kind) {
        Position a = new Position(x1, Y, z), b = new Position(x2, Y, z);
        ObjectArrayList<String> styles = new ObjectArrayList<>();
        return switch (kind) {
            case 1 -> Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN);
            case 2 -> Rail.newSidingRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN);
            case 3 -> Rail.newTurnBackRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN);
            default -> Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, 80, 80, false, false, true, true, false, TransportMode.TRAIN);
        };
    }

    private static void buildStationScene() {
        ServerLevel level = server().overworld();
        level.setDayTime(3500L);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server());
        level.setWeatherParameters(6000, 0, false, false);

        // Clean British platform islands & ballast bed along all 3 parallel tracks
        for (int x = -115; x <= 145; x++) {
            for (int z = -10; z <= 40; z++) {
                level.setBlock(new BlockPos(x, Y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
            }
            for (int tz : TRACK_Z) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(new BlockPos(x, Y - 1, tz + dz), Blocks.ANDESITE.defaultBlockState(), 2);
                }
                for (int pz = tz + 3; pz <= tz + 7; pz++) {
                    level.setBlock(new BlockPos(x, Y, pz), Blocks.POLISHED_ANDESITE.defaultBlockState(), 2);
                }
                level.setBlock(new BlockPos(x, Y, tz + 3), Blocks.SMOOTH_QUARTZ.defaultBlockState(), 2);
            }
        }
    }

    private static void buildTracks() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        String[] stNames = {"London St Pancras International", "Brighton Central", "Birmingham Moor Street"};
        int[] colours = {0x12264E, 0xC8122E, 0x1E4B9B};
        for (int i = 0; i < 3; i++) {
            int z = TRACK_Z[i];
            Station st = new Station(scratch);
            st.setName(stNames[i]);
            st.setColor(colours[i]);
            st.setCorners(new Position(10, Y - 2, z - 5), new Position(105, Y + 8, z + 8));
            r.addStation(st);
            r.addRail(rail(-100, -10, z, 2)); // 90 m siding
            r.addRail(rail(-10, 15, z, 0));
            r.addRail(rail(15, 95, z, 1));    // 80 m platform
            r.addRail(rail(95, 130, z, 3));   // turn-back
        }
        send(r);
    }

    private static void fetchServerData() {
        dataReady = false;
        MinecraftServer s = server();
        org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(s),
                new org.mtr.mapping.holder.World(s.overworld()),
                new DataRequest(java.util.UUID.randomUUID(), new Position(0, Y, 14), 500),
                (DataResponse resp) -> {
                    ClientData d = new ClientData();
                    new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(resp)), d).write();
                    d.sync();
                    PLATFORMS.clear();
                    SIDINGS.clear();
                    PLATFORMS.addAll(d.platforms);
                    SIDINGS.addAll(d.sidings);
                    PLATFORMS.sort((a, b) -> Long.compare(a.getMidPosition().getZ(), b.getMidPosition().getZ()));
                    SIDINGS.sort((a, b) -> Long.compare(a.getMidPosition().getZ(), b.getMidPosition().getZ()));
                    Init.LOGGER.info("[GBR] synced {} platforms and {} sidings", PLATFORMS.size(), SIDINGS.size());
                    dataReady = PLATFORMS.size() >= 3 && SIDINGS.size() >= 3;
                }, DataResponse.class);
    }

    private static VehicleCar car(String id) {
        VehicleResource[] found = new VehicleResource[1];
        CustomResourceLoader.getVehicleById(TransportMode.TRAIN, id, pair -> found[0] = pair.left());
        VehicleResource v = found[0];
        if (v == null) throw new IllegalStateException("Missing MTR vehicle resource: " + id);
        return new VehicleCar(id, v.getLength(), v.getWidth(), v.getBogie1Position(), v.getBogie2Position(),
                v.getCouplingPadding1(), v.getCouplingPadding2());
    }

    private static void assignTrainsAndRoutes() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        String[][] consists = {
                {"borderlink_gbr_800_cab_1", "borderlink_gbr_800_first_trailer", "borderlink_gbr_800_cab_2"},
                {"borderlink_gbr_387_cab_1", "borderlink_gbr_387_accessible_trailer", "borderlink_gbr_387_cab_2"},
                {"borderlink_gbr_730_cab_1", "borderlink_gbr_730_trailer_1", "borderlink_gbr_730_cab_2"},
        };
        String[] routeNames = {"GBR Intercity", "GBR Regional", "GBR Commuter"};
        ROUTES.clear();
        for (int i = 0; i < 3; i++) {
            Route rt = new Route(TransportMode.TRAIN, scratch);
            rt.setName(routeNames[i]);
            rt.setColor(0xC8122E);
            rt.getRoutePlatforms().add(new RoutePlatformData(PLATFORMS.get(i).getId()));
            r.addRoute(rt);
            ROUTES.add(rt.getId());

            ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
            for (String cid : consists[i]) cars.add(car(cid));
            Siding sd = SIDINGS.get(i);
            sd.setVehicleCars(cars);
            sd.setIsManual(true);
            sd.setUnlimitedVehicles(false);
            sd.setMaxVehicles(1);
            r.addSiding(sd);
        }
        send(r);
    }

    private static void createDepots() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        for (int i = 0; i < 3; i++) {
            int z = TRACK_Z[i];
            Depot dp = new Depot(TransportMode.TRAIN, scratch);
            dp.setName("GBR Depot " + (i + 1));
            dp.setCorners(new Position(-105, Y - 2, z - 4), new Position(-5, Y + 8, z + 4));
            dp.getRouteIds().add(ROUTES.get(i));
            dp.setRepeatInfinitely(false);
            for (int h = 0; h < 24; h++) dp.setFrequency(h, 20);
            r.addDepot(dp);
        }
        send(r);
    }

    private static void openSelectorWithSearch(String query) {
        Siding sd = SIDINGS.get(0);
        VehicleSelectorScreen screen = new VehicleSelectorScreen(sd, null);
        mc().setScreen(screen);
        try {
            Field fAvail = DashboardListSelectorScreen.class.getDeclaredField("availableList");
            fAvail.setAccessible(true);
            DashboardList avail = (DashboardList) fAvail.get(screen);
            Field fSearch = DashboardList.class.getDeclaredField("textFieldSearch");
            fSearch.setAccessible(true);
            EditBox box = (EditBox) fSearch.get(avail);
            box.setValue(query);
            // Hover the first matching row so MTR renders the vehicle's description card on the right
            screen.mouseMoved2(avail.x + 30, avail.y + 34);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not drive VehicleSelectorScreen search", e);
        }
    }

    private static int filteredCountInSelector() {
        try {
            Field fAvail = DashboardListSelectorScreen.class.getDeclaredField("availableList");
            fAvail.setAccessible(true);
            DashboardList avail = (DashboardList) fAvail.get(mc().screen);
            Field fFiltered = DashboardList.class.getDeclaredField("dataFiltered");
            fFiltered.setAccessible(true);
            Map<?, ?> m = (Map<?, ?>) fFiltered.get(avail);
            return m.size();
        } catch (ReflectiveOperationException e) {
            Init.LOGGER.warn("[GBR] filteredCountInSelector failed", e);
            return -1;
        }
    }

    private static void buildPlan() {
        check("upgraded options.txt activated borderlink-gbr + pack_format 6 GBR 387 and preserved unrelated settings", () -> {
            boolean hasOwn = mc().options.resourcePacks.stream().anyMatch(s -> s.startsWith("file/borderlink-gbr-"));
            boolean has387 = mc().options.resourcePacks.contains("file/mtr4_great_british_railways_387_pack_hotfix.zip");
            boolean incomp387 = mc().options.incompatibleResourcePacks.contains("file/mtr4_great_british_railways_387_pack_hotfix.zip");
            boolean notIncompOwn = mc().options.incompatibleResourcePacks.stream().noneMatch(s -> s.startsWith("file/borderlink-gbr-"));
            boolean keptUserPack = mc().options.resourcePacks.contains("file/user-custom-pack.zip");
            int maxFps = mc().options.framerateLimit().get();
            Init.LOGGER.info("[GBR] options check: own={} gbr387={} incomp387={} notIncompOwn={} userPack={} maxFps={}",
                    hasOwn, has387, incomp387, notIncompOwn, keptUserPack, maxFps);
            return hasOwn && has387 && incomp387 && notIncompOwn && keptUserPack && maxFps == 90;
        });

        check("MTR CustomResourceLoader registered all 18 borderlink_gbr vehicles and all 4 GBR Southern 387 vehicles", () -> {
            Map<String, String> found = new LinkedHashMap<>();
            CustomResourceLoader.iterateVehicles(TransportMode.TRAIN, v -> {
                String id = v.getId();
                if (id.startsWith("borderlink_gbr_") || id.startsWith("class_387_gbr_southern")) {
                    found.put(id, v.getName().getString());
                }
            });
            long ownCount = found.keySet().stream().filter(k -> k.startsWith("borderlink_gbr_")).count();
            long extCount = found.keySet().stream().filter(k -> k.startsWith("class_387_gbr_southern")).count();
            Init.LOGGER.info("[GBR] registered GBR vehicles: own={} thirdParty387={} sample={}", ownCount, extCount, found);
            return ownCount == 18 && extCount == 4;
        });

        act("build 3-track British station & ballast", () -> server().execute(GbrShowcase::buildStationScene));
        pause(20);
        act("send MTR tracks, platforms & sidings", () -> server().execute(GbrShowcase::buildTracks));
        pause(40);
        act("fetch MTR server data", GbrShowcase::fetchServerData);
        until("wait for 3 platforms & 3 sidings", 200, () -> dataReady);
        act("assign GBR 800, 387 and 730 trainsets", () -> server().execute(GbrShowcase::assignTrainsAndRoutes));
        pause(35);
        act("create MTR depots to spawn & dispatch trains", () -> server().execute(GbrShowcase::createDepots));

        until("wait for client vehicles on sidings", 300, () -> MinecraftClientData.getInstance().vehicles.size() >= 3);
        pause(40);

        // 1. Open MTR's real VehicleSelectorScreen and search "United Kingdom — GBR"
        act("open VehicleSelectorScreen searching United Kingdom — GBR", () -> openSelectorWithSearch("United Kingdom — GBR"));
        pause(15);
        check("searching 'United Kingdom — GBR' in VehicleSelectorScreen matches all 18 GBR vehicles", () -> {
            int n = filteredCountInSelector();
            Init.LOGGER.info("[GBR] search 'United Kingdom — GBR' matched {} entries", n);
            return n >= 18;
        });
        shot("gbr_ingame_01_selector_uk_gbr", false);

        // 2. Search "GBR" to verify both BorderLink's 18 GBR cars and the 4 Southern GBR 387 cars appear together (22 total)
        act("search 'GBR' in VehicleSelectorScreen", () -> openSelectorWithSearch("GBR"));
        pause(15);
        check("searching 'GBR' in VehicleSelectorScreen matches all 22 GBR vehicles (18 BorderLink + 4 Southern 387)", () -> {
            int n = filteredCountInSelector();
            Init.LOGGER.info("[GBR] search 'GBR' matched {} entries", n);
            return n >= 22;
        });
        shot("gbr_ingame_02_selector_all_gbr", false);
        act("close selector screen", () -> mc().setScreen(null));
        pause(15);

        // 3. Photograph live spawned 3-car GBR trainsets in-world on MTR tracks!
        act("snap camera to live train positions", () -> {
            for (var v : MinecraftClientData.getInstance().vehicles) {
                Init.LOGGER.info("[GBR] live vehicle head=({}, {}, {})",
                        String.format("%.1f", v.getHeadPosition().x),
                        String.format("%.1f", v.getHeadPosition().y),
                        String.format("%.1f", v.getHeadPosition().z));
            }
        });

        trackCamera(35, () -> {
            double hx = MinecraftClientData.getInstance().vehicles.stream()
                    .mapToDouble(v -> v.getHeadPosition().x).max().orElse(-20.0);
            lookFromTo(hx + 18.0, Y + 10.5, -14.0, hx - 22.0, Y + 2.2, 14.0);
        });
        shot("gbr_ingame_03_fleet_lineup", true);

        trackCamera(30, () -> {
            double hx = headXNearZ(TRACK_Z[0]);
            lookFromTo(hx + 11.5, Y + 3.4, TRACK_Z[0] - 6.8, hx - 16.0, Y + 2.1, TRACK_Z[0] + 0.5);
        });
        shot("gbr_ingame_04_class800", true);

        trackCamera(30, () -> {
            double hx = headXNearZ(TRACK_Z[1]);
            lookFromTo(hx + 9.5, Y + 3.2, TRACK_Z[1] - 6.2, hx - 13.0, Y + 2.0, TRACK_Z[1] + 0.5);
        });
        shot("gbr_ingame_05_class387", true);

        trackCamera(30, () -> {
            double hx = headXNearZ(TRACK_Z[2]);
            lookFromTo(hx + 10.5, Y + 3.3, TRACK_Z[2] - 6.5, hx - 15.0, Y + 2.0, TRACK_Z[2] + 0.5);
        });
        shot("gbr_ingame_06_class730", true);
    }

    private static void trackCamera(int ticks, Runnable aimFn) {
        int[] n = {0};
        step("track camera " + ticks, ticks + 10, () -> {
            aimFn.run();
            return ++n[0] >= ticks;
        });
    }

    private static double headXNearZ(int targetZ) {
        return MinecraftClientData.getInstance().vehicles.stream()
                .filter(v -> Math.abs(v.getHeadPosition().z - targetZ) < 5.0)
                .mapToDouble(v -> v.getHeadPosition().x)
                .findFirst()
                .orElse(-20.0);
    }

    private static void lookFromTo(double cx, double cy, double cz, double tx, double ty, double tz) {
        double dx = tx - cx, dy = ty - cy, dz = tz - cz;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, Math.hypot(dx, dz)));
        server().execute(() -> {
            ServerPlayer sp = player();
            sp.setGameMode(GameType.SPECTATOR);
            sp.teleportTo(server().overworld(), cx, cy, cz, yaw, pitch);
        });
        if (mc().player != null) {
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            mc().player.setPos(cx, cy, cz);
            mc().player.setYRot(yaw);
            mc().player.setYHeadRot(yaw);
            mc().player.setXRot(pitch);
        }
    }

    private static int titleTicks;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ON || event.phase != TickEvent.Phase.END || finished) return;
        Minecraft mc = mc();
        if (!worldRequested && mc.screen instanceof TitleScreen && ++titleTicks > 50) {
            worldRequested = true;
            LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1L, false, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            return;
        }
        if (!started) {
            if (mc.player == null || mc.level == null || server() == null || server().getPlayerList().getPlayers().isEmpty()) return;
            if (joinedAt < 0) joinedAt = mc.player.tickCount;
            if (mc.player.tickCount - joinedAt < 40) return;
            started = true;
            buildPlan();
            Init.LOGGER.info("[GBR] starting {} steps", STEPS.size());
        }
        if (index >= STEPS.size()) {
            finished = true;
            mc.options.hideGui = false;
            Init.LOGGER.info("[GBR] COMPLETE passes={} fails={}", passes, fails);
            mc.stop();
            return;
        }
        Timed cur = STEPS.get(index);
        if (cur.step().run()) {
            index++;
        } else if (++cur.left()[0] > cur.timeout()) {
            fails++;
            Init.LOGGER.error("[GBR] TIMEOUT on step '{}'", cur.name());
            index++;
        }
    }
}
