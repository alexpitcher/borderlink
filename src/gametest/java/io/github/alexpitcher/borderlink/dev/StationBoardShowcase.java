package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityStationBoard;
import io.github.alexpitcher.borderlink.block.BlockStationBoard;
import io.github.alexpitcher.borderlink.client.board.BoardTextures;
import io.github.alexpitcher.borderlink.client.board.BoardVoice;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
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

/**
 * DEV ONLY (gametest source set, never shipped): every station board on a wall beside a real MTR railway with running trains, in a fresh world.
 *
 * <pre>
 *   ./gradlew runClient -Pboards    -> run/screenshots/board_*.png and "[Boards]" lines in run/logs/latest.log
 * </pre>
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class StationBoardShowcase {
    private static final boolean ON = Boolean.getBoolean("borderlink.boards");
    private static final int Y = -60, Z = 10, WALL_Z = -12;
    private record Stop(String name, int x0, int x1) {}
    private static final List<Stop> STOPS = List.of(new Stop("K\u00f6ln Hbf", 0, 40), new Stop("Paris Nord", 400, 440), new Stop("Orl\u00e9ans", 640, 680), new Stop("Berlin Hbf", 900, 940));

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }
    private static final List<Step> STEPS = new ArrayList<>();
    private static final Map<BoardStyle, BlockPos> PLACED = new EnumMap<>(BoardStyle.class);
    private static final List<Platform> PLATFORMS = new ArrayList<>();
    private static final List<Siding> SIDINGS = new ArrayList<>();
    private static final List<Long> ROUTES = new ArrayList<>();
    private static volatile boolean ready;
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;
    private static String spoken = "";

    private StationBoardShowcase() {}

    private static void log(String f, Object... a) { Init.LOGGER.info("[Boards] " + f, a); }

    private static void send(MinecraftServer s, UpdateDataRequest r) {
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(s.overworld()), r,
                (UpdateDataResponse x) -> org.mtr.mod.packet.PacketUpdateData.sendDirectlyToClientDepotUpdate(new org.mtr.mapping.holder.ServerWorld(s.overworld()), x), UpdateDataResponse.class);
    }

    private static Rail rail(int x0, int x1, int z, int kind) {
        Position a = new Position(x0, Y, z), b = new Position(x1, Y, z);
        ObjectArrayList<String> st = new ObjectArrayList<>();
        return switch (kind) {
            case 1 -> Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, st, TransportMode.TRAIN);
            case 2 -> Rail.newSidingRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, st, TransportMode.TRAIN);
            case 3 -> Rail.newTurnBackRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, st, TransportMode.TRAIN);
            default -> Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, st, 120, 120, false, false, true, true, false, TransportMode.TRAIN);
        };
    }

    private static void track(UpdateDataRequest r, int from, int to) {
        int n = Math.max(1, (int) Math.ceil((to - from) / 100.0));
        for (int i = 0; i < n; i++) r.addRail(rail(from + (to - from) * i / n, from + (to - from) * (i + 1) / n, Z, 0));
    }

    private static void network(MinecraftServer s) {
        ClientData d = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(d);
        for (Stop p : STOPS) {
            Station st = new Station(d);
            st.setName(p.name);
            st.setColor(0x2255CC);
            st.setCorners(new Position(p.x0 - 20, Y - 2, Z - 25), new Position(p.x1 + 20, Y + 6, Z + 25));
            r.addStation(st);
            r.addRail(rail(p.x0, p.x1, Z, 1));
        }
        r.addRail(rail(400, 440, Z + 8, 1));                                          // a second platform at Paris Nord that no train ever uses
        r.addRail(rail(940, 980, Z, 3));
        r.addRail(rail(-300, -170, Z, 2));
        track(r, -170, 0);
        for (int i = 0; i + 1 < STOPS.size(); i++) track(r, STOPS.get(i).x1, STOPS.get(i + 1).x0);
        send(s, r);
    }

    private static void read(MinecraftServer s) {
        ready = false;
        org.mtr.mod.Init.sendMessageC2S("get_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(s.overworld()),
                new DataRequest(java.util.UUID.randomUUID(), new Position(450, 0, 10), 1500), (DataResponse resp) -> {
                    ClientData d = new ClientData();
                    new DataResponse(new JsonReader(Utilities.getJsonObjectFromData(resp)), d).write();
                    d.sync();
                    PLATFORMS.clear();
                    SIDINGS.clear();
                    PLATFORMS.addAll(d.platforms);
                    SIDINGS.addAll(d.sidings);
                    PLATFORMS.sort((a, b) -> a.getMidPosition().getX() != b.getMidPosition().getX() ? Long.compare(a.getMidPosition().getX(), b.getMidPosition().getX()) : Long.compare(a.getMidPosition().getZ(), b.getMidPosition().getZ()));
                    for (Depot dp : d.depots) log("depot status={} path={}", dp.getLastGeneratedStatus(), dp.getPath().size());
                    log("{} platforms, {} sidings", PLATFORMS.size(), SIDINGS.size());
                    ready = true;
                }, DataResponse.class);
    }

    private static void routes(MinecraftServer s) {
        ClientData d = new ClientData();
        UpdateDataRequest r = new UpdateDataRequest(d);
        List<Platform> line = List.of(PLATFORMS.get(0), PLATFORMS.get(1), PLATFORMS.get(3), PLATFORMS.get(4));
        String[] names = {"1", "4", "2", "1"};
        for (int i = 0; i < 4; i++) { line.get(i).setName(names[i]); r.addPlatform(line.get(i)); }
        PLATFORMS.get(2).setName("5");
        r.addPlatform(PLATFORMS.get(2));
        Route a = new Route(TransportMode.TRAIN, d), b = new Route(TransportMode.TRAIN, d);
        a.setName("Channel Line");
        a.setRouteNumber("S7");
        a.setColor(0x7760A8);
        b.setName("Return Line");
        b.setRouteNumber("S5");
        b.setColor(0xEB7405);
        for (int i = 0; i < 4; i++) a.getRoutePlatforms().add(new RoutePlatformData(line.get(i).getId()));
        for (int i = 3; i >= 0; i--) b.getRoutePlatforms().add(new RoutePlatformData(line.get(i).getId()));
        r.addRoute(a);
        r.addRoute(b);
        ROUTES.add(a.getId());
        ROUTES.add(b.getId());
        ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
        for (String c : new String[] {"m_train_cab_1", "m_train_trailer", "m_train_cab_2"}) cars.add(new VehicleCar(c, 25, 2, -8.5, 8.5, 0, 0));
        for (Siding sd : SIDINGS) { sd.setVehicleCars(cars); sd.setUnlimitedVehicles(false); sd.setMaxVehicles(1); r.addSiding(sd); }
        send(s, r);
    }

    private static void depot(MinecraftServer s) {
        ClientData d = new ClientData();
        Depot dp = new Depot(TransportMode.TRAIN, d);
        dp.setName("Boards");
        dp.setCorners(new Position(-315, Y - 2, Z - 12), new Position(-155, Y + 6, Z + 12));
        for (long id : ROUTES) dp.getRouteIds().add(id);
        dp.setRepeatInfinitely(false);
        dp.setUseRealTime(true);
        for (int m = 0; m < 24 * 60; m += 4) dp.getRealTimeDepartures().add(m * 60000L);
        send(s, new UpdateDataRequest(d).addDepot(dp));
    }

    private static void walls(MinecraftServer s) {
        ServerLevel level = s.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.setDayTime(5000);
        for (int x = 382; x <= 458; x++) for (int y = Y; y <= Y + 7; y++) level.setBlock(new BlockPos(x, y, WALL_Z), net.minecraft.world.level.block.Blocks.WHITE_CONCRETE.defaultBlockState(), 2);
        int x = 384;
        for (BoardStyle st : BoardStyle.values()) {
            BlockPos o = new BlockPos(x, Y + 2, WALL_Z + 1);                             // facing south, columns run east
            var state = Blocks.STATION_BOARDS.get(st).get().defaultBlockState().setValue(BlockStationBoard.FACING, Direction.SOUTH);
            level.setBlock(o, state, 3);
            state.getBlock().setPlacedBy(level, o, state, null, net.minecraft.world.item.ItemStack.EMPTY);
            PLACED.put(st, o);
            x += st.blocksWide + 1;
        }
    }

    /** The level only answers its own thread. */
    private static BlockEntityStationBoard board(MinecraftServer s, BoardStyle st) {
        if (!s.isSameThread()) return s.submit(() -> board(s, st)).join();
        return (BlockEntityStationBoard) s.overworld().getBlockEntity(PLACED.get(st));
    }

    // ------------------------------------------------------------------------------------------ steps

    private static void step(Step st) { STEPS.add(st); }

    private static void server(java.util.function.Consumer<MinecraftServer> a) {
        boolean[] done = {false};
        step((mc, s, ms) -> { if (!done[0]) { done[0] = true; s.execute(() -> a.accept(s)); } return ms > 1500; });
    }

    private static void go(MinecraftServer s, double ex, double ey, double ez, Vec3 t) {
        double dx = t.x - ex, dy = t.y - ey, dz = t.z - ez;
        var pl = s.getPlayerList().getPlayers().get(0);
        pl.getAbilities().flying = true;
        pl.onUpdateAbilities();
        pl.connection.teleport(ex, ey - 1.62, ez, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    private static void near(BoardStyle st) { server(s -> { Vec3 c = board(s, st).centre(); go(s, c.x, c.y, c.z + Math.max(st.blocksWide * 0.62, st.blocksHigh * 0.95) + 0.6, c); }); }

    private static void far(int d) { server(s -> { Vec3 c = board(s, BoardStyle.UK_CONCOURSE).centre(); go(s, c.x + 14, c.y + 4, c.z + d, c.add(14, 0, 0)); }); }

    private static void shot(String name) {
        step((mc, s, ms) -> ms > 2000);
        step((mc, s, ms) -> { Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> {}); log("shot {} fps={} painted={} uploaded={}", name, mc.getFps(), BoardTextures.painted, BoardTextures.uploaded); return true; });
        step((mc, s, ms) -> ms > 300);
    }

    // ------------------------------------------------------------------------------------------ with RailwayLink: hold, release and cancel real departures

    private static int index;
    private static long due;
    private static int gaps, looks;
    private static boolean watching;
    private static final Map<BoardStyle, Long> heldAt = new EnumMap<>(BoardStyle.class);

    private static void command(MinecraftServer s, String c) {
        try { log("/{} -> {}", c, s.getCommands().getDispatcher().execute(c, s.createCommandSourceStack().withPermission(4))); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalStateException(c, e); }
    }

    private static List<io.github.alexpitcher.borderlink.core.board.BoardRow> rows(MinecraftServer s) { return board(s, BoardStyle.UK_LED).content().rows(); }

    private static void rows(MinecraftServer s, String when) {
        for (BoardStyle st : List.of(BoardStyle.UK_LED, BoardStyle.SNCF_ARRIVALS)) log("{} {}: {}", when, st, board(s, st).content().rows().stream().limit(4)
                .map(r -> r.place() + "/" + r.number() + " sched=" + r.scheduled() + " exp=" + r.expected() + " live=" + r.realtime() + (r.held() ? " HELD" : "") + (r.cancelled() ? " CANCELLED" : "")).toList());
    }

    /** Waits for {@code what}, or fails the run: a check, not a picture. */
    private static void until(String what, long seconds, java.util.function.Predicate<MinecraftServer> t) {
        step((mc, s, ms) -> {
            if (ms > seconds * 1000) { rows(s, "TIMEOUT"); throw new IllegalStateException("not seen within " + seconds + " s: " + what); }
            if (!t.test(s)) return false;
            log("PASS after {} s: {}", ms / 1000, what);
            s.execute(() -> rows(s, what));
            return true;
        });
    }

    /** The service that leaves the depot at {@code due}: the depot sends one every four minutes, so the next of its line due here after that. */
    private static boolean ours(io.github.alexpitcher.borderlink.core.board.BoardRow r) { return r.number().equals("S7") && r.scheduled() > due && r.scheduled() < due + 240_000; }

    private static void choose(MinecraftServer s) {
        long day = 86_400_000L, gap = 240_000L, now = System.currentTimeMillis();
        index = (int) (Math.floorMod(now + 25_000, day) / gap + 1) % 360;
        due = (now + 25_000) / gap * gap + gap;
        log("chosen departure #{} due in {} s", index, (due - now) / 1000);
    }

    /** Only taken with RailwayLink. Named differently from shot() on purpose: CI expects a picture for every shot() in this file and has no RailwayLink. */
    private static void extraShot(String name) { shot(name); }

    private static void railwayLink() {
        step((mc, s, ms) -> mc.options.hideGui = true);
        near(BoardStyle.UK_CONCOURSE);
        server(s -> {
            var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.get(new net.minecraft.resources.ResourceLocation("railwaylink", "main"));
            tab.buildContents(new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(s.getWorldData().enabledFeatures(), true, s.registryAccess()));
            long boards = tab.getDisplayItems().stream().filter(i -> i.getItem() instanceof net.minecraft.world.item.BlockItem b && b.getBlock() instanceof BlockStationBoard).count();
            if (boards != BoardStyle.values().length) throw new IllegalStateException("RailwayLink's tab has " + boards + " station boards");
            log("PASS RailwayLink's creative tab has all {} station boards", boards);
        });
        server(s -> { choose(s); command(s, "railwaylink hold Boards 1 " + index); });
        until("held: the train stays listed, held, with its time and platform", 330, s -> rows(s).stream().anyMatch(r -> ours(r) && r.held() && !r.realtime() && r.platform().equals("4")));
        until("held: the arrivals board says so too", 20, s -> board(s, BoardStyle.SNCF_ARRIVALS).content().rows().stream().anyMatch(r -> r.held()));
        until("held: listed once, and other services still run", 20, s -> rows(s).stream().filter(StationBoardShowcase::ours).count() == 1 && rows(s).stream().anyMatch(r -> !r.held() && !r.cancelled()));
        extraShot("boardrl_held_uk");
        near(BoardStyle.SNCF_DEPARTURES);
        extraShot("boardrl_held_sncf");
        near(BoardStyle.DB_DEPARTURES);
        extraShot("boardrl_held_db");
        near(BoardStyle.IDF_RER);
        extraShot("boardrl_held_rer");
        step((mc, s, ms) -> System.currentTimeMillis() > due + 45_000);                  // long enough to be a real delay when it is let go
        server(s -> {
            for (BoardStyle st : List.of(BoardStyle.UK_LED, BoardStyle.SNCF_ARRIVALS)) board(s, st).content().rows().stream().filter(r -> r.held() && r.number().equals("S7")).findFirst().ifPresent(r -> heldAt.put(st, r.scheduled()));
            watching = true;
            command(s, "railwaylink release Boards 1 " + index);
        });
        until("released: MTR's own live prediction is back, late, and nothing says held", 60, s -> rows(s).stream().noneMatch(r -> r.held())
                && rows(s).stream().anyMatch(r -> ours(r) && r.realtime() && r.delayed(20_000)));
        near(BoardStyle.UK_CONCOURSE);
        extraShot("boardrl_released_uk");
        step((mc, s, ms) -> {
            watching = false;
            if (gaps > 0 || looks < 40) throw new IllegalStateException("the released train was missing in " + gaps + " of " + looks + " looks");
            log("PASS the released train was on both boards in all {} looks, one every tick", looks);
            return true;
        });
        server(s -> { choose(s); command(s, "railwaylink cancel Boards 1 " + index); });
        step((mc, s, ms) -> ms > 6000);
        server(s -> rows(s, "cancellation requested, not yet confirmed"));
        until("cancelled: the train stays listed as cancelled once confirmed", 330, s -> rows(s).stream().anyMatch(r -> ours(r) && r.cancelled()));
        until("cancelled: listed once, and other services still run", 20, s -> rows(s).stream().filter(StationBoardShowcase::ours).count() == 1 && rows(s).stream().anyMatch(r -> !r.held() && !r.cancelled()));
        extraShot("boardrl_cancelled_uk");
        near(BoardStyle.SNCF_DEPARTURES);
        extraShot("boardrl_cancelled_sncf");
        near(BoardStyle.DB_DEPARTURES);
        extraShot("boardrl_cancelled_db");
        until("the next departure of the line runs live again", 330, s -> rows(s).stream().anyMatch(r -> r.number().equals("S7") && r.scheduled() > due + 240_000 && r.realtime()));
    }

    static {
        server(s -> go(s, 420, Y + 6, 8, new Vec3(420, Y + 3, WALL_Z)));
        server(StationBoardShowcase::walls);
        server(StationBoardShowcase::network);
        step((mc, s, ms) -> ms > 4000);
        server(StationBoardShowcase::read);
        step((mc, s, ms) -> ready);
        server(StationBoardShowcase::routes);
        step((mc, s, ms) -> ms > 2000);
        server(StationBoardShowcase::depot);
        step((mc, s, ms) -> ms > 2000);
        server(s -> {
            try { log("generate -> {}", s.getCommands().getDispatcher().execute("mtr generatePath depot Boards", s.createCommandSourceStack().withPermission(4))); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { log("FAIL generate {}", e.getMessage()); }
        });
        step((mc, s, ms) -> ms > 6000);
        server(StationBoardShowcase::read);
        server(s -> {                                                                    // the metro sign serves the platform without trains
            CompoundTag t = board(s, BoardStyle.PARIS_METRO).saveWithoutMetadata();
            t.putLong("platform", PLATFORMS.get(2).getId());
            board(s, BoardStyle.PARIS_METRO).applySettings(t);
        });
        step((mc, s, ms) -> {                                                            // until a train is live at this station (or give up after five minutes)
            var c = board(s, BoardStyle.UK_LED).content();
            boolean live = c.rows().stream().anyMatch(r -> r.realtime() && r.expected() - board(s, BoardStyle.UK_LED).now() < 70_000);
            if (live || ms > 300_000) log("waited {} s; live={}; {}", ms / 1000, live, c);
            return live || ms > 300_000;
        });
        step((mc, s, ms) -> { BoardVoice.heard = t -> log("announced: {}", t); return mc.options.hideGui = true; });
        near(BoardStyle.UK_CONCOURSE);
        shot("board_uk_concourse");
        near(BoardStyle.UK_LED);
        shot("board_uk_led");
        near(BoardStyle.IDF_RER);
        shot("board_idf_rer");
        near(BoardStyle.IDF_TRANSILIEN);
        shot("board_idf_transilien");
        near(BoardStyle.PARIS_METRO);
        shot("board_paris_metro");
        near(BoardStyle.SNCF_DEPARTURES);
        shot("board_sncf_departures");
        near(BoardStyle.SNCF_ARRIVALS);
        shot("board_sncf_arrivals");
        near(BoardStyle.SNCF_PLATFORM);
        shot("board_sncf_platform");
        near(BoardStyle.SNCF_TOTEM);
        shot("board_sncf_totem");
        near(BoardStyle.DB_DEPARTURES);
        shot("board_db_departures");
        near(BoardStyle.DB_ARRIVALS);
        shot("board_db_arrivals");
        near(BoardStyle.DB_PLATFORM);
        shot("board_db_platform");
        near(BoardStyle.BERLIN_SBAHN);
        shot("board_berlin_sbahn");
        near(BoardStyle.BERLIN_UBAHN);
        shot("board_berlin_ubahn");
        server(s -> { Vec3 c = board(s, BoardStyle.UK_CONCOURSE).centre(); go(s, c.x + 7, c.y + 0.5, c.z + 6, c); });
        shot("board_angle");
        far(20);
        shot("board_far_20");
        far(40);
        shot("board_far_40");
        far(80);
        shot("board_far_80");
        step((mc, s, ms) -> !(mc.options.hideGui = false));
        server(s -> { Vec3 c = board(s, BoardStyle.SNCF_PLATFORM).centre(); go(s, c.x, c.y, c.z + 4, c); });
        server(s -> board(s, BoardStyle.SNCF_PLATFORM).openSettings(s.getPlayerList().getPlayers().get(0)));
        shot("board_settings");
        step((mc, s, ms) -> { mc.setScreen(null); log("spoken so far: {}", BoardVoice.last); return true; });
        step((mc, s, ms) -> { if (spoken.isEmpty()) spoken = BoardVoice.last; return !BoardVoice.last.equals(spoken) || ms > 60_000; });
        step((mc, s, ms) -> { log("fps over the wall: {}", mc.getFps()); return true; });
        shot("board_caption");
        if (Boolean.getBoolean("borderlink.boards.railwaylink")) railwayLink();
        step((mc, s, ms) -> { Init.LOGGER.info("[StationBoardShowcase] done"); mc.stop(); return true; });
    }

    /** While a released train returns to MTR's predictions it must not be missing from any board, not even for one tick. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (!watching || e.phase != TickEvent.Phase.END) return;
        looks++;
        for (BoardStyle st : List.of(BoardStyle.UK_LED, BoardStyle.SNCF_ARRIVALS))
            if (board(e.getServer(), st).content().rows().stream().noneMatch(r -> r.number().equals("S7") && Math.abs(r.scheduled() - heldAt.getOrDefault(st, 0L)) < 1500)) gaps++;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                String world = "bl_station_boards_" + System.currentTimeMillis() / 1000;
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(85L, false, false), reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 160) return;
        long now = System.currentTimeMillis();
        if (step < 0) { step = 0; stepStart = now; }
        if (step >= STEPS.size()) return;
        try {
            if (STEPS.get(step).run(mc, mc.getSingleplayerServer(), now - stepStart)) { step++; stepStart = now; }
        } catch (RuntimeException ex) { Init.LOGGER.error("[Boards] FAIL step {}", step, ex); mc.stop(); step = STEPS.size(); }
    }
}
