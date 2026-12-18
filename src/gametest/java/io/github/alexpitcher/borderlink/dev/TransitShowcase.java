package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.core.operation.ArrivalsRequest;
import org.mtr.core.operation.ArrivalsResponse;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongImmutableList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.packet.PacketUpdateData;

/**
 * DEV ONLY. A reusable MTR test railway for the whole passenger experience: three stations with real distances between
 * them, a depot with a siding, two routes (one each way, so every station sees terminating and through services), running
 * trains from MTR's own simulation. Stage 1 (this class): build the network, generate paths, deploy trains and log the real
 * arrival data MTR hands to PIDS (what BorderLink's boards read). {@code ./gradlew runClient -Ptransit}.
 * Uses existing stock only (m_train cars); no rolling stock is created or changed.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class TransitShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.transit");
    private static final String WORLD = "bl_transit_showcase";
    static final int Z = 10, Y = -60;
    /** name, platform x range. Stations are 60 wide around the platform; distances are real (400 and 500 blocks apart). */
    record Stop(String name, int platMin, int platMax, int colour) {}
    static final List<Stop> STOPS = List.of(
            new Stop("Londres Central|London Central", 0, 40, 0x2255CC),
            new Stop("Paris Nord|Paris North", 400, 440, 0xE5484D),
            new Stop("Berlin Hbf|Berlin Central", 900, 940, 0xF5A524));
    static final int SIDING_MIN = -400, SIDING_MAX = -270;
    static final String DEPOT = "Depot Manche";

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}
    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static final List<Platform> PLATFORMS = new ArrayList<>();
    private static final List<Siding> SIDINGS = new ArrayList<>();
    private static final List<Long> ROUTES = new ArrayList<>();
    private static volatile ArrivalsResponse lastArrivals;
    private static volatile boolean haveData;

    private TransitShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int ticks) { int[] n = {0}; step("wait " + ticks, ticks + 5, () -> ++n[0] >= ticks); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }
    private static void log(String f, Object... a) { Init.LOGGER.info("[Transit] " + f, a); }
    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    private static void send(UpdateDataRequest request) {
        MinecraftServer s = server();
        ServerLevel level = s.overworld();
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(level), request,
                (UpdateDataResponse response) -> PacketUpdateData.sendDirectlyToClientDepotUpdate(new ServerWorld(level), response), UpdateDataResponse.class);
    }

    private static Rail track(int x1, int x2, int kind) {   // 0 track, 1 platform, 2 siding
        Position a = new Position(x1, Y, Z), b = new Position(x2, Y, Z);
        ObjectArrayList<String> styles = new ObjectArrayList<>();
        return switch (kind) {
            case 1 -> Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN);
            case 2 -> Rail.newSidingRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, TransportMode.TRAIN);
            default -> Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles, 80, 80, false, false, true, true, false, TransportMode.TRAIN);
        };
    }

    private static void addTrack(UpdateDataRequest r, int from, int to) {
        int n = Math.max(1, (int) Math.ceil((to - from) / 100.0));
        for (int i = 0; i < n; i++) r.addRail(track(from + (to - from) * i / n, from + (to - from) * (i + 1) / n, 0));
    }

    private static void buildNetwork() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        for (Stop s : STOPS) {
            Station st = new Station(scratch);
            st.setName(s.name()); st.setColor(s.colour());
            st.setCorners(new Position(s.platMin() - 20, Y - 2, Z - 25), new Position(s.platMax() + 20, Y + 6, Z + 25));
            r.addStation(st);
            r.addRail(track(s.platMin(), s.platMax(), 1));
        }
        {   // turn-back stub beyond the last platform: trains reverse here and come back through the same platforms
            int end = STOPS.get(STOPS.size() - 1).platMax();
            r.addRail(Rail.newTurnBackRail(new Position(end, Y, Z), Angle.E, new Position(end + 40, Y, Z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
        }
        r.addRail(track(SIDING_MIN, SIDING_MAX, 2));
        addTrack(r, SIDING_MAX, STOPS.get(0).platMin());
        for (int i = 0; i + 1 < STOPS.size(); i++) addTrack(r, STOPS.get(i).platMax(), STOPS.get(i + 1).platMin());
        send(r);
        log("network sent");
    }

    private static void readServerData(Runnable then) {
        MinecraftServer s = server();
        org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(s.overworld()),
                new DataRequest(java.util.UUID.randomUUID(), new Position(450, 0, 10), 1500),
                (DataResponse resp) -> {
                    ClientData d = new ClientData();
                    new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(resp)), d).write();
                    d.sync();
                    PLATFORMS.clear(); SIDINGS.clear();
                    PLATFORMS.addAll(d.platforms); SIDINGS.addAll(d.sidings);
                    PLATFORMS.sort((a, b) -> Long.compare(a.getMidPosition().getX(), b.getMidPosition().getX()));
                    log("server data: {} platforms, {} sidings, {} stations", PLATFORMS.size(), SIDINGS.size(), d.stations.size());
                    for (Depot dp : d.depots) log("  depot '{}' status={} routes={} path={} sidings={}", dp.getName(), dp.getLastGeneratedStatus(), dp.getRouteIds().size(), dp.getPath().size(), dp.savedRails.size());
                    for (Siding sd : d.sidings) log("  siding cars={} manual={} unlimited={}", sd.getVehicleCars().size(), sd.getIsManual(), sd.getIsUnlimited());
                    for (Route rt : d.routes) log("  route '{}' platforms={}", rt.getName(), rt.getRoutePlatforms().size());
                    then.run();
                }, DataResponse.class);
    }

    private static void buildRoutesDepot() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        Route a = new Route(TransportMode.TRAIN, scratch), b = new Route(TransportMode.TRAIN, scratch);
        a.setName("Channel Line|Ligne Manche"); a.setColor(0x30A46C);
        b.setName("Return Line|Ligne Retour"); b.setColor(0x8E4EC6);
        for (int i = 0; i < 3; i++) a.getRoutePlatforms().add(new RoutePlatformData(PLATFORMS.get(i).getId()));
        for (int i = 2; i >= 0; i--) b.getRoutePlatforms().add(new RoutePlatformData(PLATFORMS.get(i).getId()));
        r.addRoute(a); r.addRoute(b);
        ROUTES.add(a.getId()); ROUTES.add(b.getId());
        ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
        cars.add(new VehicleCar("m_train_cab_1", 25, 2, -8.5, 8.5, 0, 0));
        cars.add(new VehicleCar("m_train_trailer", 25, 2, -8.5, 8.5, 0, 0));
        cars.add(new VehicleCar("m_train_cab_2", 25, 2, -8.5, 8.5, 0, 0));
        for (Siding sd : SIDINGS) { sd.setVehicleCars(cars); sd.setUnlimitedVehicles(false); sd.setMaxVehicles(1); r.addSiding(sd); }   // single shared track: one train at a time (opposing trains would deadlock)
        send(r);
        log("routes {} sent; {} sidings given cars", ROUTES, SIDINGS.size());
    }

    /** Second update: the depot names routes that must already exist (MTR drops unknown ids on sync). */
    private static void buildDepot() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        Depot depot = new Depot(TransportMode.TRAIN, scratch);
        depot.setName(DEPOT);
        depot.setCorners(new Position(SIDING_MIN - 15, Y - 2, Z - 12), new Position(SIDING_MAX + 15, Y + 6, Z + 12));
        for (long id : ROUTES) depot.getRouteIds().add(id);
        depot.setRepeatInfinitely(false);
        for (int h = 0; h < 24; h++) depot.setFrequency(h, 6);
        r.addDepot(depot);
        send(r);
        log("depot sent");
    }

    /** Re-sends the depot as a real-time depot (departures every 6 minutes of the day) and regenerates it. */
    private static void switchToRealTime() {
        ClientData scratch = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(scratch);
        Depot depot = new Depot(TransportMode.TRAIN, scratch);
        depot.setName(DEPOT);
        depot.setCorners(new Position(SIDING_MIN - 15, Y - 2, Z - 12), new Position(SIDING_MAX + 15, Y + 6, Z + 12));
        for (long id : ROUTES) depot.getRouteIds().add(id);
        depot.setRepeatInfinitely(false);
        depot.setUseRealTime(true);
        for (int m = 0; m < 24 * 60; m += 6) depot.getRealTimeDepartures().add(m * 60000L);
        r.addDepot(depot);
        send(r);
        log("EVENT realtime depot sent");
        command("mtr generatePath depot " + DEPOT);
    }

    private static void command(String c) {
        try {
            int r = server().getCommands().getDispatcher().execute(c, server().createCommandSourceStack().withPermission(4));
            log("command '{}' -> {}", c, r);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) { log("command '{}' failed: {}", c, ex.getMessage()); }
    }

    private static void pollArrivals() {
        MinecraftServer s = server();
        LongImmutableList ids = new LongImmutableList(PLATFORMS.stream().mapToLong(Platform::getId).toArray());
        org.mtr.mod.Init.sendMessageC2S("arrivals", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(s.overworld()),
                new ArrivalsRequest(ids, 8, 8), (ArrivalsResponse resp) -> { lastArrivals = resp; haveData = true; }, ArrivalsResponse.class);
    }

    /** Schedule-stability probe (-Pschedule): same request MTR's own client cache sends for JCM (10 per platform, no total cap). */
    private static void pollSchedule() {
        MinecraftServer s = server();
        LongImmutableList ids = new LongImmutableList(PLATFORMS.stream().mapToLong(Platform::getId).toArray());
        org.mtr.mod.Init.sendMessageC2S("arrivals", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(s.overworld()),
                new ArrivalsRequest(ids, 10, -1), (ArrivalsResponse resp) -> {
                    long now = resp.getCurrentTime();
                    for (ArrivalResponse a : resp.getArrivals())
                        log("SCHED now={} plat={} route={} idx={} arr={} dep={} dev={} rt={} term={} dest={}", now, a.getPlatformId(), a.getRouteId(), a.getDepartureIndex(),
                                a.getArrival(), a.getDeparture(), a.getDeviation(), a.getRealtime(), a.getIsTerminating(), a.getDestination());
                }, ArrivalsResponse.class);
    }

    private static int rowsLogged;
    private static void logArrivals(String tag) {
        ArrivalsResponse r = lastArrivals;
        if (r == null) { log("{}: no arrivals response yet", tag); return; }
        long now = r.getCurrentTime();
        log("{}: {} arrivals at t={}", tag, r.getArrivals().size(), now);
        for (ArrivalResponse a : r.getArrivals()) {
            rowsLogged++;
            log("  row dest='{}' route='{}' plat='{}' arrIn={}s depIn={}s dev={}s realtime={} terminating={} cars={}",
                    a.getDestination(), a.getRouteName(), a.getPlatformName(), (a.getArrival() - now) / 1000, (a.getDeparture() - now) / 1000,
                    a.getDeviation() / 1000, a.getRealtime(), a.getIsTerminating(), a.getCarCount());
        }
    }

    private static void logClient(String tag) {
        var d = org.mtr.mod.client.MinecraftClientData.getInstance();
        log("{} CLIENT: {} stations {} platforms {} sidings {} routes {} depots {} vehicles", tag, d.stations.size(), d.platforms.size(), d.sidings.size(), d.routes.size(), d.depots.size(), d.vehicles.size());
        for (Depot dp : d.depots) log("  client depot '{}' status={} routeIds={} sidings={} pathLen={}", dp.getName(), dp.getLastGeneratedStatus(), dp.getRouteIds().size(), dp.savedRails.size(), dp.getPath().size());
        for (Siding sd : d.sidings) log("  client siding cars={} unlimited={} deps?", sd.getVehicleCars().size(), sd.getIsUnlimited());
        for (Route rt : d.routes) log("  client route '{}' platforms={}", rt.getName(), rt.getRoutePlatforms().size());
        for (var v : d.vehicles) log("  vehicle moving={} headX={} platform={} route={} doors={}", v.isMoving(), String.format("%.0f", v.getHeadPosition().x), v.vehicleExtraData.getThisPlatformId(), v.vehicleExtraData.getThisRouteName(), v.vehicleExtraData.getDoorMultiplier());
    }

    // ---- stage 2: JCM PIDS boards (needs -Pjcm and the borderlink-pids pack in run/resourcepacks)
    private record Board(String block, int stop, int dx, int dz, String preset, String tag) {
        Board(String block, int stop, int dx, String preset, String tag) { this(block, stop, dx, 0, preset, tag); }
    }
    private static final String[] THEMES = {"fra", "gbr", "deu", "aut", "bel", "irl", "lux", "neutral"};
    private static List<Board> fullBoards() {
        List<Board> l = new ArrayList<>();
        l.add(new Board("jsblock:pids_1a", 0, 0, 0, "borderlink_arrivals_gbr", "c_london_terminating_gbr"));
        l.add(new Board("jsblock:pids_1a", 2, 0, 0, "borderlink_arrivals_deu", "c_berlin_terminating_deu"));
        l.add(new Board("jsblock:pids_1a", 1, 0, 6, "borderlink_arrivals_fra", "c_paris_arrivals_fra"));
        l.add(new Board("jsblock:pids_1a", 1, 0, 12, "borderlink_board_fra", "c_paris_departures_fra"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -6, "borderlink_concourse_arrivals_fra", "p_concourse_arrivals_fra"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -14, "borderlink_concourse_fra", "p_concourse_departures_fra"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -22, "borderlink_arrivals_fra", "p_platform_arrivals_fra"));
        return l;
    }
    /** #106: the Soviet (MPS) boards beside the modern Russian (RZD) ones, on the same live services. {@code -Ptransit -Pjcm -Pfull -Psun}. */
    private static List<Board> sunBoards() {
        List<Board> l = new ArrayList<>();
        l.add(new Board("jsblock:pids_1a", 1, 0, 6, "borderlink_arrivals_sun", "c_paris_arrivals_sun"));
        l.add(new Board("jsblock:pids_1a", 1, 0, 12, "borderlink_board_sun", "c_paris_departures_sun"));
        l.add(new Board("jsblock:pids_1a", 1, 0, 18, "borderlink_board_rus", "c_paris_departures_rus"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -6, "borderlink_board_sun", "p_platform_departures_sun"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -14, "borderlink_concourse_sun", "p_concourse_departures_sun"));
        l.add(new Board("jsblock:pids_projector", 1, 12, -22, "borderlink_board_rus", "p_platform_departures_rus"));
        return l;
    }
    private static final List<Board> BOARDS = Boolean.getBoolean("borderlink.transit.sun") ? sunBoards() : Boolean.getBoolean("borderlink.transit.full") ? fullBoards() : Boolean.getBoolean("borderlink.transit.probe") ? List.of(
            new Board("jsblock:pids_1a", 1, 0, "borderlink_debug", "probe_pids_1a"),
            new Board("jsblock:pids_projector", 1, 10, "borderlink_debug", "probe_projector"),
            new Board("jsblock:rv_pids_sil_1", 1, 20, "borderlink_debug", "probe_rv_sil_1"),
            new Board("jsblock:rv_pids_sil_2", 1, 30, "borderlink_debug", "probe_rv_sil_2"),
            new Board("jsblock:rv_pids_pole", 1, 40, "borderlink_debug", "probe_rv_pole")) : List.of(
            new Board("jsblock:pids_projector", 1, 0, "borderlink_arrivals_fra", "paris_arrivals_projector"),
            new Board("jsblock:pids_projector", 1, 14, "borderlink_board_fra", "paris_departures_projector"),
            new Board("jsblock:pids_1a", 1, 28, "borderlink_arrivals_fra", "paris_arrivals_1a"),
            new Board("jsblock:pids_projector", 2, 0, "borderlink_arrivals_deu", "berlin_arrivals_projector"),
            new Board("jsblock:pids_projector", 0, 0, "borderlink_board_gbr", "london_departures_projector"));

    private static void placeBoard(Board b) {
        ServerLevel level = server().overworld();
        net.minecraft.world.level.block.Block block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(b.block()));
        if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) { log("FAIL: no block {}", b.block()); fails++; return; }
        net.minecraft.core.BlockPos pos = boardPos(b);
        var state = block.defaultBlockState();
        if (state.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) state = state.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, net.minecraft.core.Direction.NORTH);
        level.setBlockAndUpdate(pos, state);
        var be = level.getBlockEntity(pos);
        if (be == null) { log("FAIL: no block entity for {}", b.block()); fails++; return; }
        try {
            int rows = (int) be.getClass().getMethod("getRowAmount").invoke(be);
            var ids = new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet();
            ids.add(PLATFORMS.get(b.stop()).getId());
            String[] msgs = new String[rows]; java.util.Arrays.fill(msgs, "");
            be.getClass().getMethod("setData", String[].class, org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet.class, boolean[].class, boolean.class, String.class)
                    .invoke(be, msgs, ids, new boolean[rows], false, b.preset());
            be.setChanged();
            level.sendBlockUpdated(pos, state, state, 3);
            log("board {} placed at {} rows={} preset={} platform={}", b.tag(), pos, rows, b.preset(), PLATFORMS.get(b.stop()).getId());
        } catch (ReflectiveOperationException ex) { log("FAIL: configuring {}: {}", b.block(), ex.toString()); fails++; }
    }

    private static net.minecraft.core.BlockPos boardPos(Board b) {
        Stop st = STOPS.get(b.stop());
        return new net.minecraft.core.BlockPos(st.platMin() + 6 + b.dx(), Y, Z + 8 + b.dz());
    }

    // ---- Level 2 feasibility spike (-Pspike -Pjcm; pack: docs/evidence/level2-spikes/pack copied to run/resourcepacks/borderlink-spike). Dev only.
    private static Class<?> register() throws ClassNotFoundException { return Class.forName("com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS"); }
    private static void registerPut(String k, String v) { try { register().getMethod("put", String.class, Object.class).invoke(null, k, v); } catch (ReflectiveOperationException ex) { log("FAIL: register put {}: {}", k, ex); fails++; } }
    private static void logRegister(String tag) {
        try {
            @SuppressWarnings("unchecked") var keys = (java.util.Set<String>) register().getMethod("keySet").invoke(null);
            for (String k : new java.util.TreeSet<>(keys)) log("SPIKE {} register[{}] = {}", tag, k, register().getMethod("get", String.class).invoke(null, k));
        } catch (ReflectiveOperationException ex) { log("FAIL: register read: {}", ex); fails++; }
    }
    private static void spike() {
        act("select spike pack", () -> {
            var repo = mc().getResourcePackRepository(); repo.reload();
            List<String> sel = new ArrayList<>(repo.getSelectedIds()); String id = "file/borderlink-spike";
            if (!repo.getAvailableIds().contains(id)) { log("FAIL: pack {} not available ({})", id, repo.getAvailableIds()); fails++; return; }
            if (!sel.contains(id)) sel.add(id);
            repo.setSelected(sel); mc().reloadResourcePacks();
        });
        pause(300);
        act("write the register from BorderLink's side", () -> {
            registerPut("borderlink.cancelled", "42:7:1700000000");
            registerPut("spike.platform", Long.toString(PLATFORMS.get(1).getId()));
        });
        act("place a PIDS 1A and the 10x4 eye-candy board", () -> server().execute(() -> {
            placeBoard(new Board("jsblock:pids_1a", 1, 0, "borderlink_spike", "spike_pids"));
            ServerLevel level = server().overworld();
            var block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("mtrsteamloco:eye_candy"));
            var pos = boardPos(new Board("x", 1, 12, "x", "x"));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var be = level.getBlockEntity(pos);
            try { be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                    .invoke(be, "borderlink_spike_board", 0f, 0f, 0f, 0f, 0f, 0f, true); be.setChanged(); level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
                    log("eye candy placed at {}", pos);
            } catch (ReflectiveOperationException ex) { log("FAIL: eye candy setData {}", ex); fails++; }
        }));
        pause(400);
        act("spike 3: server arrivals with 40 per platform", () -> server().execute(() -> {
            LongImmutableList ids = new LongImmutableList(PLATFORMS.stream().mapToLong(Platform::getId).toArray());
            org.mtr.mod.Init.sendMessageC2S("arrivals", new org.mtr.mapping.holder.MinecraftServer(server()), new org.mtr.mapping.holder.World(server().overworld()),
                    new ArrivalsRequest(ids, 40, -1), (ArrivalsResponse resp) -> {
                        java.util.Map<Long, Integer> per = new java.util.TreeMap<>();
                        for (ArrivalResponse a : resp.getArrivals()) per.merge(a.getPlatformId(), 1, Integer::sum);
                        log("SPIKE3 requested 40 per platform, got per-platform counts {} (thread {})", per, Thread.currentThread().getName());
                    }, ArrivalsResponse.class);
        }));
        pause(100);
        act("register state", () -> logRegister("t1"));
        net.minecraft.core.BlockPos pe = boardPos(new Board("x", 1, 12, "x", "x"));
        act("camera at the eye-candy board", () -> server().execute(() -> player().connection.teleport(pe.getX() + 5.5, -58.0, pe.getZ() + 12.5, 180f, 5f)));
        pause(80);
        act("shot eye", () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, "spike_eye_board.png", mc().getMainRenderTarget(), c -> log("{}", c.getString())));
        pause(40);
        net.minecraft.core.BlockPos pp = boardPos(new Board("x", 1, 0, "x", "x"));
        act("camera at the PIDS", () -> server().execute(() -> player().connection.teleport(pp.getX() + 0.5, -59.0, pp.getZ() + 3.5, 180f, 8f)));
        pause(80);
        act("shot pids", () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, "spike_pids.png", mc().getMainRenderTarget(), c -> log("{}", c.getString())));
        pause(200);
        act("register state later", () -> logRegister("t2"));
        act("quit", () -> mc().stop());
    }

    private static void selectPidsPack() {
        var repo = mc().getResourcePackRepository();
        repo.reload();
        List<String> sel = new ArrayList<>(repo.getSelectedIds());
        String id = "file/borderlink-pids";
        if (!repo.getAvailableIds().contains(id)) { log("FAIL: pack {} not in run/resourcepacks (available: {})", id, repo.getAvailableIds()); fails++; return; }
        if (!sel.contains(id)) sel.add(id);
        repo.setSelected(sel);
        mc().reloadResourcePacks();
        log("selected packs {}", repo.getSelectedIds());
    }

    private static void shotAt(String name, double x, double z) { shotAt(name, x, -59.0, z, 0f, 180f); }
    private static String lastBoardShot = "";
    private static void shotAt(String name, double x, double y, double z, float pitch) { shotAt(name, x, y, z, pitch, 180f); }

    private static void shotAt(String name, double x, double y, double z, float pitch, float yaw) {
        act("camera " + name, () -> server().execute(() -> player().connection.teleport(x, y, z, yaw, pitch)));
        String board = name.replaceAll("_\\d+m$", "");
        // a new board: wait for MTR client data; further shots of the same board: 5 s apart so both phases of the 8 s From/Towards cycle are seen
        pause(Boolean.getBoolean("borderlink.transit.full") ? (board.equals(lastBoardShot) ? 100 : 320) : 200);
        lastBoardShot = board;
        act("client sees " + name, () -> {
            var p = mc().player; var lvl = mc().level;
            log("camera {}: player at {} {} {} yaw={} pitch={}; client block at board = {}; chunk loaded={}", name, p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot(),
                    lvl.getBlockState(net.minecraft.core.BlockPos.containing(x, -60, 18)).getBlock(), lvl.getChunkSource().hasChunk((int) x >> 4, 18 >> 4));
        });
        act("shot " + name, () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, "transit_" + name + ".png", mc().getMainRenderTarget(), c -> log("{}", c.getString())));
        pause(20);
    }

    private static final int[] BOARD_DISTANCES = Boolean.getBoolean("borderlink.transit.probe") ? new int[]{4} : new int[]{3, 6, 10};
    private static void fullShots() {
        // 1A screens face east/west (verified: end-on it is a bare post). Looking west = yaw 90.
        java.util.function.BiConsumer<Board, int[]> side = (b, ds) -> {
            net.minecraft.core.BlockPos p = boardPos(b);
            for (int d : ds) shotAt(b.tag() + "_" + d + "m", p.getX() + 0.5 + d, -59.0, p.getZ() + 0.5, (float) Math.toDegrees(Math.atan(2.0 / d)), 90f);
        };
        for (Board b : BOARDS) {
            if (b.tag().equals("c_paris_arrivals_fra")) side.accept(b, new int[]{3, 4, 5, 6});
            else if (b.tag().startsWith("c_")) side.accept(b, new int[]{3, 5});
            else if (b.tag().startsWith("p_")) { net.minecraft.core.BlockPos p = boardPos(b); shotAt(b.tag() + "_3m", p.getX() + 0.5, -59.0, p.getZ() + 3.5, (float) Math.toDegrees(Math.atan(2.0 / 3)), 180f); shotAt(b.tag() + "_6m", p.getX() + 0.5, -59.0, p.getZ() + 6.5, (float) Math.toDegrees(Math.atan(2.0 / 6)), 180f); }
        }
    }

    private static void boards() {
        act("select the BorderLink PIDS pack", TransitShowcase::selectPidsPack);
        pause(300);
        act("place and configure boards", () -> server().execute(() -> { for (Board b : BOARDS) placeBoard(b); }));
        pause(200);
        if (Boolean.getBoolean("borderlink.transit.full") || Boolean.getBoolean("borderlink.transit.sun")) { pause(1200); fullShots(); return; }
        for (Board b : BOARDS) {
            if (Boolean.getBoolean("borderlink.transit.quick") && !(b.tag().equals("paris_arrivals_projector") || b.tag().equals("paris_departures_projector") || b.tag().startsWith("probe_"))) continue;
            net.minecraft.core.BlockPos p = boardPos(b);
            for (int d : BOARD_DISTANCES) {
                shotAt(b.tag() + "_" + d + "m_from_south", p.getX() + 0.5, -59.0, p.getZ() + 0.5 + d, 0f, 180f);
            }
        }
    }


    // ---- Level 2 stage 3: the whole cancellation process on a real MTR service (-Pcancelflow -Pjcm; dev world only). Drives the REAL screens: the
    // dashboard button, the Railway Services screen, its filters, the confirmation dialogue and Reinstate; then photographs the passenger displays.
    private static Object getF(Object o, String f) { try { var fl = o.getClass().getDeclaredField(f); fl.setAccessible(true); return fl.get(o); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }
    private static Object call(Object o, String m) { try { var me = o.getClass().getDeclaredMethod(m); me.setAccessible(true); return me.invoke(o); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }
    private static void setSel(Object screen, long[] t) { try { var m = screen.getClass().getDeclaredMethod("select", long.class, long.class, long.class); m.setAccessible(true); m.invoke(screen, t[0], t[1], t[2]); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }
    private static boolean press(String key) {
        var screen = mc().screen;
        if (screen == null) return false;
        String want = net.minecraft.network.chat.Component.translatable(key).getString();
        for (var c : screen.children()) if (c instanceof net.minecraft.client.gui.components.Button b && b.active && b.getMessage().getString().equals(want)) { b.onPress(); return true; }
        return false;
    }
    private static void shot(String name) { act("shot " + name, () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, name + ".png", mc().getMainRenderTarget(), c -> log("{}", c.getString()))); pause(30); }
    private static boolean onTimetableScreen() { return mc().screen != null && mc().screen.getClass().getSimpleName().equals("TimetableScreen"); }
    private static final long[][] TARGET = new long[2][3];   // platform, route, scheduled (source clock) of the two services played with
    private static long shiftOf() { return (long) call(getF(mc().screen, "view"), "shift"); }
    private static net.minecraft.core.BlockPos adminPos() { return new net.minecraft.core.BlockPos(STOPS.get(1).platMin() + 4, Y, Z + 5); }
    private static Board cx(String block, int dz, String preset, String tag) { return new Board(block, 1, 12, dz, preset, tag); }

    private static boolean dashShot;
    private static void openTimetable() {
        act("open the dashboard from its block", () -> server().execute(() -> {
            var p = player(); p.connection.teleport(adminPos().getX() + 0.5, -59.0, adminPos().getZ() + 2.5, 180f, 25f);
            io.github.alexpitcher.borderlink.admin.DashboardSessions.open(p, adminPos());
        }));
        until("the dashboard is open", 400, () -> mc().screen != null && mc().screen.getClass().getSimpleName().equals("DashboardScreen"));
        pause(40);
        if (!dashShot) { dashShot = true; shot("cx_ui_0_dashboard"); }
        until("press Railway services", 100, () -> press("borderlink.dash.timetable"));
        until("the Railway Services screen is open", 600, TransitShowcase::onTimetableScreen);
        pause(60);
    }

    private static void closeTimetable() {
        act("close the screens", () -> { mc().setScreen(null); });
        pause(20);
    }

    private static void cancelFlow() {
        act("no tutorial toasts, GUI scale 2", () -> { mc().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE); mc().options.guiScale().set(2); mc().resizeDisplay(); });
        act("select the BorderLink PIDS pack", TransitShowcase::selectPidsPack);
        pause(300);
        List<Board> bs = List.of(cx("jsblock:pids_projector", -6, "borderlink_board_fra", "fra_dep"), cx("jsblock:pids_projector", -14, "borderlink_arrivals_fra", "fra_arr"),
                cx("jsblock:pids_projector", -22, "borderlink_board_deu", "deu_dep"), cx("jsblock:pids_projector", -30, "borderlink_board_rus", "rus_dep"),
                cx("jsblock:pids_projector", -38, "borderlink_board_gbr", "gbr_dep"), cx("jsblock:pids_projector", -46, "borderlink_arrivals_deu", "deu_arr"));
        act("boards and the dashboard block", () -> server().execute(() -> {
            for (Board b : bs) placeBoard(b);
            server().overworld().setBlockAndUpdate(adminPos(), io.github.alexpitcher.borderlink.Blocks.COUNTRY_ADMIN.get().defaultBlockState());
        }));
        pause(1400);   // MTR needs a while before the first services are listed
        // BEFORE: boards as MTR shows them
        // The boards page (8 s a page, 3 rows a page, up to 4 pages): every board is photographed once per page, so the soonest rows are always among the shots.
        java.util.function.BiConsumer<String, List<String>> shotsOf = (tag, only) -> {
            for (Board b : bs) {
                if (!only.isEmpty() && !only.contains(b.tag())) continue;
                net.minecraft.core.BlockPos p = boardPos(b);
                act("camera " + b.tag(), () -> server().execute(() -> player().connection.teleport(p.getX() + 0.5, -59.0, p.getZ() + 2.6, 180f, 24f)));
                pause(100);
                for (int pg = 0; pg < 4; pg++) { shot("cx_" + tag + "_" + b.tag() + "_p" + pg); pause(130); }
            }
        };
        java.util.function.Consumer<String> boardShots = (tag) -> shotsOf.accept(tag, tag.startsWith("1") || tag.startsWith("3") ? List.of() : List.of("fra_dep", "fra_arr"));
        boardShots.accept("0_before");
        openTimetable();
        until("two services at Paris more than 75 s away", 3000, () -> {
            if (!onTimetableScreen()) return false;
            var rows = (List<?>) call(getF(mc().screen, "view"), "rows"); long shift = shiftOf(), wall = System.currentTimeMillis(); int n = 0;
            for (Object r : rows) {
                if (!String.valueOf(call(r, "station")).contains("Paris") || (boolean) call(r, "cancelled")) continue;
                long sched = (long) call(r, "scheduled");
                if (sched + shift > wall + 75_000 && n < 2) { TARGET[n][0] = (long) call(r, "platformId"); TARGET[n][1] = (long) call(r, "routeId"); TARGET[n][2] = sched; n++; }
            }
            return n == 2;
        });
        act("log targets", () -> log("CANCELFLOW targets {} {}", java.util.Arrays.toString(TARGET[0]), java.util.Arrays.toString(TARGET[1])));
        shot("cx_ui_1_list");
        act("filter: station Paris, route text", () -> { ((net.minecraft.client.gui.components.EditBox) getF(mc().screen, "station")).setValue("Paris"); });
        pause(100);
        shot("cx_ui_2_filter");
        act("select service 1 and give a reason", () -> { setSel(mc().screen, TARGET[0]); ((net.minecraft.client.gui.components.EditBox) getF(mc().screen, "reason")).setValue("Signal failure"); });
        pause(30);
        act("press Cancel passenger info", () -> { if (!press("borderlink.timetable.cancel")) { fails++; log("FAIL: cancel button not pressable"); } });
        pause(40);
        shot("cx_ui_3_dialogue");
        act("confirm", () -> { if (!press("borderlink.timetable.confirm.yes")) { fails++; log("FAIL: confirm button missing"); } });
        pause(160);
        act("select service 2 and cancel it", () -> { setSel(mc().screen, TARGET[1]); press("borderlink.timetable.cancel"); });
        pause(30);
        act("confirm 2", () -> press("borderlink.timetable.confirm.yes"));
        pause(160);
        shot("cx_ui_4_cancelled_and_recent");
        closeTimetable();
        act("register as the client holds it", () -> log("CANCELFLOW register after cancelling both: {}", io.github.alexpitcher.borderlink.client.timetable.CancelBridge.lastPublished()));
        pause(120);
        boardShots.accept("1_both_cancelled");
        // reinstate service 2 only
        openTimetable();
        act("select service 2, reinstate", () -> { setSel(mc().screen, TARGET[1]); if (!press("borderlink.timetable.reinstate")) { fails++; log("FAIL: reinstate not pressable"); } });
        pause(160);
        shot("cx_ui_5_reinstated_2");
        closeTimetable();
        pause(120);
        boardShots.accept("2_second_reinstated");
        // wait until MTR has dropped service 1 at its departure while it is still inside the hold
        until("service 1 has left", 60000, () -> {
            var p = player();
            long wall = System.currentTimeMillis();
            var r = lastArrivals;
            if (tick % 40 == 0) server().execute(TransitShowcase::pollArrivals);
            if (r == null) return false;
            long off = r.getCurrentTime() - wall;
            return TARGET[0][2] - off < wall - 20_000;
        });
        act("is MTR still listing service 1?", () -> { var r = lastArrivals; boolean listed = false; if (r != null) for (ArrivalResponse a : r.getArrivals()) if (a.getPlatformId() == TARGET[0][0] && a.getRouteId() == TARGET[0][1] && Math.abs((a.getArrival() - a.getDeviation()) - TARGET[0][2]) < 5000) listed = true; log("CANCELFLOW MTR still lists cancelled service 1: {}", listed); });
        pause(60);
        act("register now", () -> log("CANCELFLOW register after service 1 left: {}", io.github.alexpitcher.borderlink.client.timetable.CancelBridge.lastPublished()));
        boardShots.accept("3_after_departure");
        openTimetable();
        shot("cx_ui_6_after_departure");
        act("reinstate service 1 after MTR dropped it", () -> { setSel(mc().screen, TARGET[0]); if (!press("borderlink.timetable.reinstate")) { fails++; log("FAIL: reinstate (ghost) not pressable"); } });
        pause(160);
        shot("cx_ui_7_all_changes");
        closeTimetable();
        pause(120);
        boardShots.accept("4_all_reinstated");
        act("summary", () -> log("CANCELFLOW finished; fails={}", fails));
        act("quit", () -> mc().stop());
    }

    private static void phase() {
        act("daylight, fly", () -> server().execute(() -> {
            server().overworld().setDayTime(6000);
            var p = player(); p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities();
            p.connection.teleport(20, -50, -5, 0f, 20f);
        }));
        // DEV WORLD ONLY: keep the rail corridor loaded so MTR's trains keep moving while the camera is elsewhere.
        act("forceload the corridor", () -> server().execute(() -> {
            for (int x = -400; x <= 1000; x += 16 * 24) command("forceload add " + x + " 0 " + Math.min(x + 16 * 24 - 1, 1000) + " 31");
        }));
        act("build the network", () -> server().execute(TransitShowcase::buildNetwork));
        pause(100);
        int[] tries = {0};
        until("MTR has made platforms and a siding", 1200, () -> {
            if (tries[0]++ % 40 == 0) server().execute(() -> readServerData(() -> {}));
            return PLATFORMS.size() >= 3 && !SIDINGS.isEmpty();
        });
        act("routes, siding cars", () -> server().execute(TransitShowcase::buildRoutesDepot));
        pause(100);
        act("depot", () -> server().execute(TransitShowcase::buildDepot));
        pause(100);
        act("generate path", () -> server().execute(() -> command("mtr generatePath depot " + DEPOT)));
        pause(200);
        act("depot status", () -> logClient("after generate"));
        pause(40);
        if (Boolean.getBoolean("borderlink.transit.delay")) { delayWatch(); return; }
        act("instant deploy", () -> server().execute(() -> command("mtr instantDeploy depot " + DEPOT)));
        if (Boolean.getBoolean("borderlink.transit.schedule")) {
            // -Pregen: also exercise a depot regeneration (poll 35) and a switch to a real-time depot (poll 70), each marked in the log, to see
            // what the scheduled time of already-listed services does across them. The first run (no -Pregen) is the healthy-line baseline.
            boolean regen = Boolean.getBoolean("borderlink.transit.regen");
            for (int i = 0; i < 110; i++) {
                pause(100);
                final int n = i;
                if (regen && n == 35) act("regen", () -> server().execute(() -> { log("EVENT regen at poll {}", n); command("mtr generatePath depot " + DEPOT); }));
                if (regen && n == 70) act("realtime", () -> server().execute(TransitShowcase::switchToRealTime));
                act("sched " + i, () -> server().execute(TransitShowcase::pollSchedule));
            }
            act("quit", () -> mc().stop());
            return;
        }
        if (Boolean.getBoolean("borderlink.transit.cancelflow")) { pause(200); cancelFlow(); return; }
        if (Boolean.getBoolean("borderlink.transit.delaytest")) { pause(200); delayTest(); return; }
        if (Boolean.getBoolean("borderlink.transit.spike")) { pause(300); spike(); return; }
        if (Boolean.getBoolean("borderlink.transit.large")) { pause(300); largeShowcase(); return; }
        if (Boolean.getBoolean("borderlink.transit.boards")) { pause(600); boards(); pause(400); }
        if (Boolean.getBoolean("borderlink.transit.trains")) {   // do the trains actually move? two top-down shots of the same stretch, a while apart
            shotAt("trains_a", 60.5, -30.0, 10.5, 90f);
            pause(600);
            shotAt("trains_b", 60.5, -30.0, 10.5, 90f);
        }
        for (int i = 0; i < (Boolean.getBoolean("borderlink.transit.boards") ? 2 : 14); i++) {
            pause(400);
            act("arrivals " + i, () -> { logClient("poll"); server().execute(() -> { logArrivals("poll"); pollArrivals(); }); });
        }
        act("summary", () -> log("finished; {} arrival rows logged", rowsLogged));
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
                        new LevelSettings(WORLD, GameType.CREATIVE, true, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(3L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) { started = true; phase(); log("starts with {} steps", STEPS.size()); }
        if (index >= STEPS.size()) { finished = true; return; }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[Transit] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; log("FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }

    /**
     * #82: boards first, then deploy, then wait for MTR to report a row on the Paris platform that is really late (realtime and more than
     * 90 s of deviation, in milliseconds as MTR/JCM hand it over) and photograph the arrivals board at that moment. Nothing is injected:
     * the data is whatever MTR's simulator predicts for its own trains.
     */
    private static void delayWatch() {
        act("select the BorderLink PIDS pack", TransitShowcase::selectPidsPack);
        pause(300);
        act("place the Paris boards", () -> server().execute(() -> { for (Board b : BOARDS) if (b.tag().equals("paris_arrivals_projector") || b.tag().equals("paris_departures_projector")) placeBoard(b); }));
        pause(100);
        Board arr = BOARDS.stream().filter(b -> b.tag().equals("paris_arrivals_projector")).findFirst().orElseThrow();
        net.minecraft.core.BlockPos p = boardPos(arr);
        act("camera 3 m in front of the arrivals board", () -> server().execute(() -> player().connection.teleport(p.getX() + 0.5, -59.0, p.getZ() + 3.5, 180f, 12f)));
        pause(60);
        act("instant deploy", () -> server().execute(() -> command("mtr instantDeploy depot " + DEPOT)));
        int[] n = {0};
        long[] seen = new long[2];
        until("a really late live row on the Paris platform", 8000, () -> {
            if (n[0]++ % 20 == 0) server().execute(TransitShowcase::pollArrivals);
            ArrivalsResponse r = lastArrivals;
            if (r == null || PLATFORMS.size() < 2) return false;
            long platform = PLATFORMS.get(1).getId(), now = r.getCurrentTime();
            for (ArrivalResponse a : r.getArrivals()) {
                if (a.getPlatformId() == platform && a.getRealtime() && Math.abs(a.getDeviation()) > 90_000) {
                    log("LATE ROW: dest='{}' arrIn={}s deviation={} ms ({} s) realtime={} terminating={}", a.getDestination(), (a.getArrival() - now) / 1000, a.getDeviation(), a.getDeviation() / 1000, a.getRealtime(), a.getIsTerminating());
                    seen[0] = a.getDeviation();
                    return true;
                }
            }
            return false;
        });
        pause(30);
        act("log all rows", () -> server().execute(() -> logArrivals("at the late row")));
        act("photograph the arrivals board", () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, "transit_delay_live_arrivals_3m.png", mc().getMainRenderTarget(), c -> log("{}", c.getString())));
        pause(40);
        Board dep = BOARDS.stream().filter(b -> b.tag().equals("paris_departures_projector")).findFirst().orElseThrow();
        net.minecraft.core.BlockPos q = boardPos(dep);
        act("camera 3 m in front of the departures board", () -> server().execute(() -> player().connection.teleport(q.getX() + 0.5, -59.0, q.getZ() + 3.5, 180f, 12f)));
        pause(60);
        act("photograph the departures board", () -> net.minecraft.client.Screenshot.grab(mc().gameDirectory, "transit_delay_live_departures_3m.png", mc().getMainRenderTarget(), c -> log("{}", c.getString())));
        pause(40);
        act("summary", () -> { log("delay watch finished; deviation seen = {} ms", seen[0]); passes++; });
        act("quit", () -> mc().stop());
    }


    // ---- Stage 4a: a live delay that nobody injects. After an instant deploy MTR's own trains start late and catch up (MTR speeds delayed vehicles up and
    // shortens their dwell), so a service's deviation grows or shrinks by itself. This follows one such service on the Paris platform, writes what MTR
    // says each second, counts how often MTR's client clock offset changes (the freshness heuristic), and photographs a departures board whenever the
    // service becomes Delayed, its prediction changes again, and when it is back on schedule. Nothing is set by hand.
    private static final long[] STAR = {Long.MIN_VALUE, Long.MIN_VALUE};   // route, departureIndex
    private static long starDev, starArrIn, starSeenAt; private static boolean starLive;
    private static long lastOffset = Long.MIN_VALUE; private static int offsetChanges; private static long offsetSince;
    private static void sampleOffset() {
        long o = org.mtr.mod.data.ArrivalsCacheClient.INSTANCE.getMillisOffset(), t = System.currentTimeMillis();
        if (o != lastOffset) { if (lastOffset != Long.MIN_VALUE) offsetChanges++; lastOffset = o; }
        if (offsetSince == 0) offsetSince = t;
        if (t - offsetSince >= 10_000) { log("DELAYTEST freshness: MTR clock offset changed {} times in the last {} s (offset {} ms)", offsetChanges, (t - offsetSince) / 1000, o); offsetChanges = 0; offsetSince = t; }
    }
    /** Looks at the latest server answer; returns true when the star service is known. Logs once a second. */
    private static boolean followStar(int[] n, boolean pick) {
        sampleOffset();
        if (n[0]++ % 20 == 0) server().execute(TransitShowcase::pollArrivals);
        ArrivalsResponse r = lastArrivals;
        if (r == null || PLATFORMS.size() < 2) return false;
        long platform = PLATFORMS.get(1).getId(), now = r.getCurrentTime();
        boolean found = false;
        if (n[0] % 200 == 1) { StringBuilder sb = new StringBuilder(); for (ArrivalResponse a : r.getArrivals()) sb.append(a.getPlatformId() == platform ? "P" : "o").append(a.getRealtime() ? "r" : "s").append(a.getIsTerminating() ? "T" : "").append(" dev=").append(a.getDeviation() / 1000).append(" in=").append((a.getArrival() - now) / 1000).append("; "); log("DELAYTEST all arrivals: {}", sb); }
        if (n[0] % 200 == 1) try {
            var ids = new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet(); ids.add(platform);
            var rows = org.mtr.mod.data.ArrivalsCacheClient.INSTANCE.requestArrivals(ids); long off = org.mtr.mod.data.ArrivalsCacheClient.INSTANCE.getMillisOffset(); StringBuilder sb = new StringBuilder();
            for (ArrivalResponse a : rows) sb.append(a.getRealtime() ? "r" : "s").append(a.getIsTerminating() ? "T" : "").append(" dev=").append(a.getDeviation() / 1000).append(" in=").append((a.getArrival() - off - System.currentTimeMillis()) / 1000).append("; ");
            log("DELAYTEST client cache for platform {} (offset {} ms): {}", platform, off, sb);
        } catch (RuntimeException e) { log("DELAYTEST client cache failed {}", e.toString()); }
        for (ArrivalResponse a : r.getArrivals()) {
            if (a.getPlatformId() != platform || !a.getRealtime() || a.getIsTerminating()) continue;
            if (STAR[0] == Long.MIN_VALUE) {
                if (!pick || Math.abs(a.getDeviation()) < 15_000 || a.getArrival() - now < 5_000) continue;   // a service that is already late, not about to depart
                STAR[0] = a.getRouteId(); STAR[1] = a.getDepartureIndex(); log("DELAYTEST following route {} departureIndex {}", STAR[0], STAR[1]);
            }
            if (a.getRouteId() == STAR[0] && a.getDepartureIndex() == STAR[1]) {
                found = true; starDev = a.getDeviation(); starArrIn = (a.getArrival() - now) / 1000; starLive = a.getRealtime(); starSeenAt = now;
                if (n[0] % 20 == 1) log("DELAYTEST t={} scheduled={} expected={} deviation={}s arrivesIn={}s realtime={}", now, a.getArrival() - a.getDeviation(), a.getArrival(), a.getDeviation() / 1000, starArrIn, a.getRealtime());
            }
        }
        return found;
    }
    /** Holds the index-th stopped vehicle (in a stable order) by setting MTR's own manual-driving cooldown; logs which one. Server thread. */
    private static volatile boolean heldOk;
    private static Object heldVehicle;
    /** Puts MTR's own manual-driving cooldown on the index-th stopped vehicle, nearest to the Paris platform first (within 250 blocks); millis 0 releases the one held. Server thread. */
    private static void holdVehicle(int index, long millis) {
        heldOk = false;
        try {
            var mc = org.mtr.core.data.Vehicle.class.getDeclaredField("manualCooldown"); mc.setAccessible(true);
            if (millis == 0) { if (heldVehicle != null) mc.setLong(heldVehicle, 0); heldVehicle = null; return; }
            var mainF = org.mtr.mod.Init.class.getDeclaredField("main"); mainF.setAccessible(true);
            Object main = mainF.get(null);
            var simF = main.getClass().getDeclaredField("simulators"); simF.setAccessible(true);
            var mid = PLATFORMS.get(1).getMidPosition();
            java.util.List<Object[]> found = new ArrayList<>();
            for (Object sim : (Iterable<?>) simF.get(main)) {
                var sidF = org.mtr.core.data.Data.class.getDeclaredField("sidings"); sidF.setAccessible(true);
                for (Object siding : (Iterable<?>) sidF.get(sim)) {
                    var vF = siding.getClass().getDeclaredField("vehicles"); vF.setAccessible(true);
                    for (Object v : (Iterable<?>) vF.get(siding)) {
                        org.mtr.core.data.Vehicle veh = (org.mtr.core.data.Vehicle) v;
                        if (veh.isMoving()) continue;
                        var cars = veh.getVehicleCarsAndPositions();
                        if (cars.isEmpty() || cars.get(0).right().isEmpty()) continue;
                        org.mtr.core.tool.Vector pos = cars.get(0).right().get(0).left();
                        double d = Math.sqrt(Math.pow(pos.x - mid.getX(), 2) + Math.pow(pos.z - mid.getZ(), 2));
                        if (d < 250) found.add(new Object[]{veh, d});
                    }
                }
            }
            found.sort((x, y) -> Double.compare((double) x[1], (double) y[1]));
            if (index >= found.size()) return;
            if (heldVehicle != null) mc.setLong(heldVehicle, 0);
            var veh = (org.mtr.core.data.Vehicle) found.get(index)[0];
            mc.setLong(veh, millis); heldVehicle = veh; heldOk = true;
            log("DELAYTEST held stopped vehicle #{} ({} of {} stopped) id={} standing {} blocks from the Paris platform for {} ms through MTR's manualCooldown", index, index + 1, found.size(), veh.getId(), Math.round((double) found.get(index)[1]), millis);
        } catch (ReflectiveOperationException e) { log("FAIL: hold vehicle: {}", e); fails++; }
    }

    /** Stage 4b: the large Decoration-Object boards on the live Paris platform ({@code -Ptransit -Pjcm -Plarge}): every size, several themes and modes. */
        private static net.minecraft.core.BlockPos largePos(int dx) { Stop st = STOPS.get(1); return new net.minecraft.core.BlockPos(st.platMin() + 6 + dx, Y, -90); }
private static void largeShowcase() {
        act("no tutorial toasts, GUI scale 2", () -> { mc().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE); mc().options.guiScale().set(2); mc().resizeDisplay(); });
        act("select the BorderLink PIDS pack", TransitShowcase::selectPidsPack);
        pause(300);
        String[][] set = {{"fra", "10x4", "both"}, {"gbr", "8x3", "departures"}, {"deu", "6x2", "arrivals"}, {"rus", "3x6", "departures"}, {"neutral", "2x4", "both"},
                {"sun", "10x4", "departures"}, {"aut", "8x3", "both"}, {"bel", "6x2", "departures"}, {"lux", "3x6", "both"}, {"irl", "10x4", "arrivals"}};
        int[] dxs = new int[set.length]; int x = 14;
        for (int i = 0; i < set.length; i++) { dxs[i] = x; x += Integer.parseInt(set[i][1].split("x")[0]) + 3; }
        act("a French PIDS for comparison and the large boards", () -> server().execute(() -> {
            placeBoard(new Board("jsblock:pids_projector", 1, 0, "borderlink_board_fra", "large_compare_fra"));
            ServerLevel level = server().overworld();
            var block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("mtrsteamloco:eye_candy"));
            for (int i = 0; i < set.length; i++) {
                var pos = largePos(dxs[i]);
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                var be = level.getBlockEntity(pos);
                try { be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                        .invoke(be, "borderlink_large_" + set[i][0] + "_" + set[i][1] + "_" + set[i][2], 0f, 0f, 0f, 0f, 0f, 0f, true); be.setChanged(); level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
                    log("LARGE placed {} at {}", String.join(" ", set[i]), pos);
                } catch (ReflectiveOperationException ex) { log("FAIL: eye candy setData {}", ex); fails++; }
            }
        }));
        pause(900);
        for (int i = 0; i < set.length; i++) {
            final int k = i; var pos = largePos(dxs[i]); int w = Integer.parseInt(set[i][1].split("x")[0]);
            act("camera at " + String.join(" ", set[i]), () -> server().execute(() -> player().connection.teleport(pos.getX() + w / 2.0, -59.0, pos.getZ() + 2.5 + w * 0.55, 180f, 2f)));
            pause(500);
            act("log camera", () -> { log("LARGE camera now at {} {} {}", mc().player.getX(), mc().player.getY(), mc().player.getZ()); logRegister("large"); });
            shot("lg_" + (k < 10 ? "0" : "") + k + "_" + set[i][0] + "_" + set[i][1] + "_" + set[i][2]);
            pause(30);
        }
        var cmp = boardPos(new Board("x", 1, 0, "x", "x"));
        act("camera at the PIDS for comparison", () -> server().execute(() -> player().connection.teleport(cmp.getX() + 0.5, -59.0, cmp.getZ() + 3.5, 180f, 8f)));
        pause(100);
        shot("lg_pids_compare");
        act("summary", () -> { log("LARGE finished; fails={}", fails); if (fails == 0) passes++; });
        act("quit", () -> mc().stop());
    }

    private static String fmtHms(long ms) { var t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime(); return String.format("%02d:%02d:%02d", t.getHour(), t.getMinute(), t.getSecond()); }
    private static void delayTest() {
        act("no tutorial toasts, GUI scale 2", () -> { mc().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE); mc().options.guiScale().set(2); mc().resizeDisplay(); });
        act("select the BorderLink PIDS pack", TransitShowcase::selectPidsPack);
        pause(300);
        Board dep = cx("jsblock:pids_projector", -6, "borderlink_board_fra", "fra_dep"), gb = cx("jsblock:pids_projector", -14, "borderlink_board_gbr", "gbr_dep");
        act("boards (no dashboard block, nothing cancelled)", () -> server().execute(() -> { placeBoard(dep); placeBoard(gb); }));
        pause(1400);
        net.minecraft.core.BlockPos p = boardPos(dep), q = boardPos(gb);
        act("camera at the departures board", () -> server().execute(() -> player().connection.teleport(p.getX() + 0.5, -59.0, p.getZ() + 2.6, 180f, 24f)));
        pause(100);
        int[] n = {0};
        // The delay is created inside MTR's own simulation, never in the displays: one vehicle that is standing at a platform is put into
        // MTR's manual-driving hold (Vehicle.manualCooldown, the state a driver handover leaves a train in; MTR keeps a manually held train
        // stationary until the cooldown runs out). Nothing is written to any board, rail, depot or timetable, and the hold ends by itself.
        // Wait until a live service is on its way to the Paris platform (20 to 150 s away), then hold a stopped vehicle: the one standing at the
        // stop before it is the one that service belongs to. The delay shows up on the boards through MTR's own prediction, nothing else.
        // The vehicle that matters is the one whose service is on its way to this platform, which cannot be read from the arrivals; so candidates are tried nearest
        // first: hold one for up to 40 s, and if MTR's own prediction shows no live service 15 s late on this platform, release it and try the next.
        long[] sawEarly = {0};
        for (int k = 0; k < 4; k++) {
            final int kk = k;
            act("hold candidate #" + k, () -> { if (sawEarly[0] == 0) server().execute(() -> holdVehicle(kk, 60_000)); });
            until("MTR shows a live service 15 s or more late on the Paris platform, or 40 s pass", 800, () -> { sampleOffset(); n[0]++; if (n[0] % 20 == 0) server().execute(TransitShowcase::pollArrivals);
                ArrivalsResponse r = lastArrivals; if (sawEarly[0] != 0) return true; if (r == null || PLATFORMS.size() < 2) return false;
                long platform = PLATFORMS.get(1).getId(), now = r.getCurrentTime();
                for (ArrivalResponse a : r.getArrivals()) if (a.getPlatformId() == platform && a.getRealtime() && !a.getIsTerminating() && Math.abs(a.getDeviation()) >= 15_000 && a.getArrival() - now > -10_000) { sawEarly[0] = 1; return true; }
                return false; });
            act("release candidate #" + k + " if it did nothing here", () -> { if (sawEarly[0] == 0) server().execute(() -> holdVehicle(0, 0)); });
        }
        // MTR's own numbers, sampled each second for the Paris platform: the largest deviation among live, non-terminating services still ahead (or at the platform)
        long[] sawMax = {0}, ref = {0};
        java.util.function.LongSupplier liveMax = () -> { ArrivalsResponse r = lastArrivals; if (r == null || PLATFORMS.size() < 2) return 0; long platform = PLATFORMS.get(1).getId(), now = r.getCurrentTime(), m = 0;
            for (ArrivalResponse a : r.getArrivals()) if (a.getPlatformId() == platform && a.getRealtime() && !a.getIsTerminating() && a.getArrival() - now > -10_000) m = Math.max(m, Math.abs(a.getDeviation()));
            sawMax[0] = Math.max(sawMax[0], m);
            if (n[0] % 100 == 3) { StringBuilder sb = new StringBuilder(); for (ArrivalResponse a : r.getArrivals()) if (a.getPlatformId() == platform && a.getRealtime()) sb.append("sched=").append(fmtHms(a.getArrival() - a.getDeviation())).append(" dev=").append(a.getDeviation() / 1000).append("s in=").append((a.getArrival() - now) / 1000).append(a.getIsTerminating() ? "T" : "").append("; "); log("DELAYTEST timeline: {}", sb); }
            return m; };
        until("MTR reports a live service 15 s or more late", 3000, () -> { followStar(n, false); n[0]++; if (n[0] % 20 == 0) server().execute(TransitShowcase::pollArrivals); return liveMax.getAsLong() >= 15_000; });
        act("remember", () -> ref[0] = liveMax.getAsLong());
        java.util.function.Consumer<String> group = tag -> {
            act(tag + ": log", () -> log("DELAYTEST SHOTS {} largest live deviation now {} s", tag, liveMax.getAsLong() / 1000));
            for (int i = 0; i < 3; i++) {
                until("page 1 of the board is up", 1400, () -> { n[0]++; if (n[0] % 20 == 0) server().execute(TransitShowcase::pollArrivals); liveMax.getAsLong(); return (System.currentTimeMillis() / 8000) % 4 == 0 && System.currentTimeMillis() % 8000 < 4500; });
                shot("dl_" + tag + "_fra_" + i); pause(20);
            }
            act(tag + ": camera at the British board", () -> server().execute(() -> player().connection.teleport(q.getX() + 0.5, -59.0, q.getZ() + 2.6, 180f, 24f)));
            until("page 1 of the board is up", 1400, () -> { n[0]++; liveMax.getAsLong(); return (System.currentTimeMillis() / 8000) % 4 == 0 && System.currentTimeMillis() % 8000 < 4500; });
            shot("dl_" + tag + "_gbr_0");
            act(tag + ": camera back at the French board", () -> server().execute(() -> player().connection.teleport(p.getX() + 0.5, -59.0, p.getZ() + 2.6, 180f, 24f)));
            pause(40);
        };
        group.accept("1_delayed");
        until("MTR revises the prediction (the largest deviation moves by 8 s or more)", 4000, () -> { n[0]++; if (n[0] % 20 == 0) server().execute(TransitShowcase::pollArrivals); return Math.abs(liveMax.getAsLong() - ref[0]) >= 8_000; });
        group.accept("2_revised");
        until("back on schedule (every live service within 11 s) after being 30 s or more late", 14000, () -> { n[0]++; if (n[0] % 20 == 0) server().execute(TransitShowcase::pollArrivals); long m = liveMax.getAsLong(); return sawMax[0] >= 30_000 && m < 11_000 && lastArrivals != null; });
        group.accept("3_recovered");
        act("seconds countdown on (server option, published to the pack through the register)", () -> registerPut("borderlink.config", "{\"delay_s\":15,\"secs\":true,\"stale_s\":10}"));
        act("camera at the departures board again", () -> server().execute(() -> player().connection.teleport(p.getX() + 0.5, -59.0, p.getZ() + 2.6, 180f, 24f)));
        pause(60);
        until("a live service 15 to 50 s away", 12000, () -> { followStar(n, false); ArrivalsResponse r = lastArrivals; if (r == null) return false;
            long platform = PLATFORMS.get(1).getId(), now = r.getCurrentTime();
            for (ArrivalResponse a : r.getArrivals()) if (a.getPlatformId() == platform && a.getRealtime() && !a.getIsTerminating() && a.getArrival() - now > 20_000 && a.getArrival() - now < 45_000) return true;
            return false; });
        for (int i = 0; i < 4; i++) { until("page 1 of the board is up", 1400, () -> { followStar(n, false); return (System.currentTimeMillis() / 8000) % 4 == 0 && System.currentTimeMillis() % 8000 < 4500; }); shot("dl_4_seconds_fra_" + i); pause(20); }
        act("summary", () -> { log("DELAYTEST finished; fails={}", fails); if (fails == 0) passes++; });
        act("quit", () -> mc().stop());
    }

}
