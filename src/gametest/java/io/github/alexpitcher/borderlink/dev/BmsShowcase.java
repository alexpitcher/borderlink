package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.BmsSessions;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.bms.BmsClient;
import io.github.alexpitcher.borderlink.client.bms.BmsScreen;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Dev-only real-client walk through of the Border Management System. Everything the screens show comes from real gate
 * transactions on the integrated server: the real player and three server-side mock players tap a real reader, walk
 * a real lane (positions are set directly, nobody presses keys) and the gate machine decides. Nothing is injected into
 * the ledger. {@code ./gradlew runClient -Pbms} runs phase 1 on a fresh world, {@code -Pbms=2} reopens it.
 *
 * <p>Single-player owner = global administrator, so country-scoped access cannot be shown here; that is covered by
 * {@code BmsServiceTest} (service level) only, and is stated as such in the evidence README.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class BmsShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.bms");
    private static final int PHASE = Integer.getInteger("borderlink.bms.phase", 1);
    private static final String WORLD = "bl_bms_showcase";
    private static final String ARRIVALS = "borderlink_example:borealis_to_aurelia";
    private static final String EXIT = "borderlink_bms:aurelia_exit";
    private static final BlockPos TERMINAL = new BlockPos(100, -60, -6);
    private static final int Z = -30, ENTRY_X = 100, EXIT_X = 140;

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static volatile String cachedState = "";
    private static volatile int closedLane = ENTRY_X;
    private static final List<ServerPlayer> MOCKS = new ArrayList<>();
    


    private BmsShowcase() {}

    // ------------------------------------------------------------------ plumbing

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }
    /** Poll a condition on the server thread; the answer of the previous poll is what this tick sees (never a stale answer from another step). */
    private static void serverUntil(String name, int timeout, BooleanSupplier cond) {
        java.util.concurrent.atomic.AtomicBoolean flag = new java.util.concurrent.atomic.AtomicBoolean();
        step(name, timeout, () -> { onServer(() -> { try { flag.set(cond.getAsBoolean()); } catch (RuntimeException e) { flag.set(false); } }); return flag.get(); });
    }

    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; Init.LOGGER.warn("[BmsShowcase] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[BmsShowcase] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(30);
        act("shot " + name, () -> { var mc = mc(); Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[BmsShowcase] {}", c.getString())); });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }
    private static BorderLinkData data() { return BorderLinkData.get(server()); }
    private static BmsScreen bms() { return BmsClient.current(); }

    // ------------------------------------------------------------------ driving the screen like a person

    private static AbstractWidget widget(String key) {
        Screen s = mc().screen;
        if (s == null) return null;
        for (var c : s.children()) {
            if (c instanceof AbstractWidget w && w.visible && w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) return w;
        }
        return null;
    }

    private static void press(String key) {
        if (widget(key) instanceof Button b) { b.onPress(); return; }
        fails++;
        Init.LOGGER.info("[BmsShowcase] FAIL: no button {} on {}", key, mc().screen == null ? "no screen" : mc().screen.getClass().getSimpleName());
    }

    private static void type(String boxKey, String text) {
        if (widget(boxKey) instanceof EditBox e) { e.setValue(text); return; }
        fails++;
        Init.LOGGER.info("[BmsShowcase] FAIL: no text box {}", boxKey);
    }

    private static void tab(BmsScreen.Tab t) {
        act("open tab " + t, () -> bms().show(t));
        until("rows for " + t + " arrive", 200, () -> bms().activeTab() == t);
        pause(25);
    }

    // ------------------------------------------------------------------ world

    private static final int[] DOWN = {0};

    private static void lane(int x, String checkpoint) {
        var level = server().overworld();
        for (int dx : new int[]{0, 3}) level.setBlockAndUpdate(new BlockPos(x + dx, -60, Z), Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(x, -60, Z + 1), Blocks.GATE_READER.get().defaultBlockState()
                .setValue(BlockGateReader.FACING, Direction.EAST).setValue(BlockGateReader.DOORS_LEFT, true).setValue(BlockGateReader.WIDTH, 1));
        // not hand-bound: the territory and the admin's gate setting decide the checkpoint (see configureGates)
    }

    private static BlockEntityGateReader reader(int x) { return (BlockEntityGateReader) server().overworld().getBlockEntity(new BlockPos(x, -60, Z + 1)); }

    private static ServerPlayer mock(String name) {
        var level = server().overworld();
        var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(("bms-showcase:" + name).getBytes()), name);
        ServerPlayer sp = new ServerPlayer(server(), level, profile);
        var conn = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(conn);
        sp.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(server(), conn, sp);
        sp.setGameMode(GameType.SURVIVAL);
        sp.moveTo(0.5, -60, 0.5);
        level.addNewPlayer(sp);
        MOCKS.add(sp);
        return sp;
    }

    private static void at(ServerPlayer p, double x) {
        if (p == player()) { p.connection.teleport(x, -60, Z + 0.5, -90f, 5f); return; }   // the real player's position belongs to the client connection
        p.moveTo(x, -60, Z + 0.5);
    }

    private static String state(int x) {
        var r = reader(x);
        return r == null ? "no reader (block=" + server().overworld().getBlockState(new BlockPos(x, -60, Z + 1)).getBlock() + ")" : "phase=" + r.phase() + " status=" + r.displayKey() + " problem=" + r.problem();
    }

    private static void give(ServerPlayer p, String country) {
        var d = data();
        var c = d.definitions().country("borderlink_example:" + country).orElseThrow();
        var r = Issuance.admin(d.passports(), c, p.getUUID(), p.getGameProfile().getName(), server().overworld().getGameTime(), UUID.randomUUID());
        p.getInventory().add(ItemPassport.create(r.passport().id(), c.displayName(), r.passport().serial(), r.passport().holderName()));
    }

    private static long count(Outcome o, Clearance c) {
        return data().ledger().all().stream().filter(e -> e.outcome() == o && e.clearance() == c).count();
    }

    /** One real crossing of the lane at {@code x} by {@code who} (resolved lazily so mock players exist by then). */
    private static void cross(String label, java.util.function.Supplier<ServerPlayer> who, int x, Outcome expect, Clearance clearance) {
        long[] before = {0};
        act(label + ": tap the reader", () -> onServer(() -> {
            before[0] = count(expect, clearance);
            at(who.get(), x - 2.5);
            reader(x).tap(who.get());
        }));
        serverUntil(label + ": entry opens", 400, () -> reader(x).phase().name().equals("ADMITTING") && server().overworld().getBlockState(new BlockPos(x, -60, Z)).getValue(BlockGateDoor.PHASE) == io.github.alexpitcher.borderlink.block.DoorPhase.OPEN);
        act(label + ": log", () -> onServer(() -> Init.LOGGER.info("[BmsShowcase] {} after tap: {}", label, state(x))));
        act(label + ": walk into the chamber", () -> onServer(() -> at(who.get(), x + 1.5)));
        pause(15);
        act(label + ": log zone", () -> onServer(() -> { var l = reader(x).lane(); var p = who.get(); Init.LOGGER.info("[BmsShowcase] {} zone={} pos={} chamber={} state={}", label, l.layout().zoneOf(p.getX(), p.getY(), p.getZ()), p.position(), l.layout().chamber(), state(x)); }));
        serverUntil(label + ": exit opens", 600, () -> reader(x).phase().name().equals("EXIT_OPEN"));
        act(label + ": log2", () -> onServer(() -> Init.LOGGER.info("[BmsShowcase] {} exit state: {}", label, state(x))));
        act(label + ": walk out", () -> onServer(() -> at(who.get(), x + 5.5)));
        serverUntil(label + ": cleared event recorded", 400, () -> count(expect, clearance) > before[0]);
        act(label + ": leave", () -> onServer(() -> at(who.get(), x + 9.5)));
        pause(40);
    }

    private static void phase1() {
        act("daylight, no hud clutter", () -> { onServer(() -> server().overworld().setDayTime(6000)); mc().options.renderDistance().set(12); mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; mc().getTutorial().stop(); });
        act("lay out the world: terminal, an arrival lane (Aurelia) and a departure lane (Aurelia)", () -> onServer(() -> {
            var d = data();
            var example = ExampleData.load().definitions();
            var cps = new HashMap<>(example.checkpoints());
            d.setDefinitions(new Definitions(example.countries(), cps));
            // Territory the way an administrator draws it: Borealis | Aurelia. Both gates stand in Aurelia and are then configured the way the admin does.
            var map = d.territory().map();
            var dim = "minecraft:overworld";
            var out = map.applyBatch(List.of(
                    new io.github.alexpitcher.borderlink.core.territory.Edit.Add("borderlink_example:borealis", dim, new io.github.alexpitcher.borderlink.core.territory.Rect(-200, -100, 98, 100)),
                    new io.github.alexpitcher.borderlink.core.territory.Edit.Add("borderlink_example:aurelia", dim, new io.github.alexpitcher.borderlink.core.territory.Rect(99, -100, 400, 100))),
                    map.revision(), id -> d.definitions().country(id).isPresent());
            Init.LOGGER.info("[BmsShowcase] territory: {} {}", out.ok(), out.detail());
            d.setDirty();
            server().overworld().setBlockAndUpdate(TERMINAL, Blocks.BORDER_MANAGEMENT.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            lane(ENTRY_X, ARRIVALS);
            lane(EXIT_X, EXIT);
            var p = player();
            p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities();
            p.connection.teleport(100.5, -59, -3.5, 0f, 10f);
        }));
        pause(40);
        check("the world is fresh: no ledger entries from an earlier run (delete run/saves/bl_bms_showcase first)", () -> data().ledger().all().isEmpty());
        act("configure the gates as the Aurelian administrator would", () -> onServer(() -> {
            var actor = io.github.alexpitcher.borderlink.admin.Authorization.actor(player());
            long now = System.currentTimeMillis();
            var a = io.github.alexpitcher.borderlink.admin.TerritoryService.configureGate(data(), actor, reader(ENTRY_X).equipmentId(), io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL, "borderlink_example:borealis", "", io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, now);
            var b = io.github.alexpitcher.borderlink.admin.TerritoryService.configureGate(data(), actor, reader(EXIT_X).equipmentId(), io.github.alexpitcher.borderlink.core.territory.Direction.DEPARTURE, "borderlink_example:borealis", "", io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, now);
            Init.LOGGER.info("[BmsShowcase] configureGate arrival ok={} departure ok={}", a.ok(), b.ok());
        }));
        serverUntil("both readers adopted their checkpoint from the territory", 400, () -> !reader(ENTRY_X).checkpointId().isEmpty() && !reader(EXIT_X).checkpointId().isEmpty());
        act("log bindings", () -> onServer(() -> Init.LOGGER.info("[BmsShowcase] bindings: {} | {}", reader(ENTRY_X).checkpointId(), reader(EXIT_X).checkpointId())));
        act("the real player gets a Borealis passport", () -> onServer(() -> { player().getInventory().clearContent(); give(player(), "borealis"); }));
        pause(10);
        cross("player enters Aurelia", BmsShowcase::player, ENTRY_X, Outcome.CLEARED, Clearance.ENTRY);
        cross("player departs Aurelia", BmsShowcase::player, EXIT_X, Outcome.CLEARED, Clearance.DEPARTURE);
        act("create three other travellers", () -> onServer(() -> { mock("Marta_Kowalski"); mock("Jonas_Berg"); mock("Pierre_Lemaire"); give(MOCKS.get(0), "borealis"); give(MOCKS.get(1), "aurelia"); give(MOCKS.get(2), "borealis"); }));
        pause(10);
        cross("Marta enters Aurelia", () -> MOCKS.get(0), ENTRY_X, Outcome.CLEARED, Clearance.ENTRY);
        cross("Jonas (Aurelian) departs Aurelia", () -> MOCKS.get(1), EXIT_X, Outcome.CLEARED, Clearance.DEPARTURE);
        act("Pierre's passport is revoked by the authority, then he tries the gate", () -> onServer(() -> {
            var pp = data().passports().all().stream().filter(x -> x.holderId().equals(MOCKS.get(2).getUUID())).findFirst().orElseThrow();
            data().passports().revoke(pp.id(), server().overworld().getGameTime(), "lost and found stolen");
            at(MOCKS.get(2), ENTRY_X - 2.5);
            reader(ENTRY_X).tap(MOCKS.get(2));
        }));
        serverUntil("the refusal is recorded", 200, () -> count(Outcome.REFUSED, Clearance.ENTRY) >= 1);
        act("a traveller without any passport taps too", () -> onServer(() -> {
            var nobody = mock("Sam_Okafor");
            at(nobody, ENTRY_X - 2.5);
            reader(ENTRY_X).tap(nobody);
        }));
        serverUntil("the second refusal is recorded", 200, () -> count(Outcome.REFUSED, Clearance.ENTRY) >= 2);
        // Pierre's revoked passport raises the security alarm, which holds the lane; a tap during the hold is ignored, so wait it out.
        serverUntil("the security hold has cleared and the lane is ready again", 1200, () -> reader(ENTRY_X).phase().name().equals("IDLE") && io.github.alexpitcher.borderlink.core.gate.Status.READY.equals(reader(ENTRY_X).displayKey()));
        act("someone is admitted but never steps in (abandoned)", () -> onServer(() -> {
            var late = mock("Lena_Fischer");
            give(late, "borealis");
            at(late, ENTRY_X - 2.5);
            reader(ENTRY_X).tap(late);
        }));
        serverUntil("the abandoned attempt is recorded", 900, () -> count(Outcome.ABANDONED, Clearance.ENTRY) >= 1);
        check("ledger holds 2 entries, 2 departures, 2 refusals, 1 abandoned (all from real gate transactions)", () -> {
            var l = data().ledger().all();
            Init.LOGGER.info("[BmsShowcase] ledger: {}", l.stream().map(e -> e.playerName() + ":" + e.clearance() + ":" + e.outcome() + ":" + e.reason()).toList());
            return count(Outcome.CLEARED, Clearance.ENTRY) == 2 && count(Outcome.CLEARED, Clearance.DEPARTURE) == 2 && count(Outcome.REFUSED, Clearance.ENTRY) == 2 && count(Outcome.ABANDONED, Clearance.ENTRY) == 1
                    && l.stream().noneMatch(e -> e.legacy()) && l.stream().allMatch(e -> e.epochMillisUtc() > 0);
        });

        // ---- use the terminal exactly like a player: right-click opens the session
        act("walk back to the terminal and use it", () -> onServer(() -> { player().connection.teleport(100.5, -59, -3.5, 0f, 10f); BmsSessions.open(player(), TERMINAL); }));
        until("the BMS opens", 200, () -> bms() != null && mc().screen == bms());
        pause(40);
        shot("01_overview");
        tab(BmsScreen.Tab.ENTRIES); shot("02_entry_register");
        act("select the first row", () -> bms().clickRow(0));
        shot("03_entry_detail_with_skin");
        tab(BmsScreen.Tab.DEPARTURES); shot("04_departure_register");
        tab(BmsScreen.Tab.REFUSALS); shot("05_refusals");
        tab(BmsScreen.Tab.INTERRUPTED); shot("06_interrupted_and_abandoned");
        tab(BmsScreen.Tab.VISITORS); shot("07_visitor_register");
        tab(BmsScreen.Tab.ENTRIES);
        act("search by traveller name", () -> type("borderlink.bms.filter.player", "Marta"));
        pause(60);
        check("the search narrows the entry register on the server (1 row, not the whole registry)", () -> bms().visibleRows() == 1);
        shot("08_search_by_player");
        act("clear the search", () -> press("borderlink.bms.filter.clear"));
        tab(BmsScreen.Tab.PEOPLE);
        act("select a traveller", () -> bms().clickRow(0));
        pause(30);
        shot("09_passenger_profile");
        tab(BmsScreen.Tab.PASSPORTS); shot("10_passport_register");
        tab(BmsScreen.Tab.CHECKPOINTS);
        act("log gates", () -> { Init.LOGGER.info("[BmsShowcase] gate rows visible: {}", bms().visibleRows()); onServer(() -> Init.LOGGER.info("[BmsShowcase] reader state: {}", state(ENTRY_X))); });
        act("select the arrival checkpoint", () -> bms().clickRow(0));
        shot("11_checkpoint_monitoring");

        // ---- opening hours (always-open window, so the running scenario is not affected)
        act("type a time that is not a time of day and press Set hours", () -> { type("borderlink.bms.gate.hours.open", "25:00"); type("borderlink.bms.gate.hours.close", "23:59"); press("borderlink.bms.gate.hours.set"); });
        pause(30);
        shot("11a_opening_hours_invalid");
        check("nothing was sent for an invalid time", () -> data().bms().schedules().isEmpty());
        act("type the opening hours and press Set hours", () -> { type("borderlink.bms.gate.hours.open", "00:00"); type("borderlink.bms.gate.hours.close", "23:59"); press("borderlink.bms.gate.hours.set"); });
        until("the server holds the hours", 100, () -> data().bms().schedules().values().stream().anyMatch(h -> h.text().equals("00:00-23:59")));
        pause(40);
        shot("11b_opening_hours_set");
        check("the hours are on the gate list the screen shows", () -> bms().visibleRows() > 0);
        act("press Clear hours", () -> press("borderlink.bms.gate.hours.clear"));
        until("the server dropped the hours", 100, () -> data().bms().schedules().isEmpty());
        pause(40);
        shot("11c_opening_hours_cleared");

        // ---- remote closure
        act("close the selected checkpoint", () -> press("borderlink.bms.gate.close"));
        until("confirmation appears", 100, () -> mc().screen != null && !(mc().screen instanceof BmsScreen));
        shot("12_close_confirmation");
        act("confirm", () -> { if (mc().screen instanceof net.minecraft.client.gui.screens.ConfirmScreen c) { for (var ch : c.children()) if (ch instanceof Button b && b.getMessage().getString().equals(net.minecraft.client.resources.language.I18n.get("gui.yes"))) b.onPress(); } });
        until("back on the BMS", 100, () -> mc().screen == bms());
        pause(40);
        shot("13_checkpoint_closed");
        check("the server now holds a CLOSED override for a real gate", () -> data().bms().overrides().values().stream().anyMatch(o -> o.state() == BmsState.Ops.CLOSED));
        act("a traveller with a valid passport taps the gate that was closed", () -> onServer(() -> {
            var closed = data().bms().overrides().keySet().stream().findFirst().orElse(null);
            closedLane = closed != null && closed.equals(reader(ENTRY_X).equipmentId()) ? ENTRY_X : EXIT_X;
            Init.LOGGER.info("[BmsShowcase] closed equipment {} is the lane at x={}", closed, closedLane);
            var t = mock("Closed_Gate_Tester");
            give(t, "borealis");
            at(t, closedLane - 2.5);
            reader(closedLane).tap(t);
        }));
        pause(80);
        act("record gate state", () -> onServer(() -> cachedState = state(closedLane)));
        pause(5);
        check("the closed gate did not admit anyone and shows 'closed by administrator'", () -> { Init.LOGGER.info("[BmsShowcase] closed gate state: {}", cachedState); return cachedState.contains("closed_by_admin") && !cachedState.contains("ADMITTING"); });
        act("reopen the gate", () -> press("borderlink.bms.gate.reopen"));
        pause(60);
        check("the override is gone after reopening", () -> data().bms().overrides().values().stream().noneMatch(o -> o.state() != BmsState.Ops.NORMAL));

        // ---- export, audit, settings
        tab(BmsScreen.Tab.ENTRIES);
        act("export the register", () -> press("borderlink.bms.export"));
        pause(120);
        check("a CSV file was written to the game directory", () -> {
            try (var s = Files.list(mc().gameDirectory.toPath().resolve("borderlink-exports"))) { return s.anyMatch(f -> f.getFileName().toString().startsWith("bms-")); } catch (Exception e) { return false; }
        });
        shot("14_export_done");
        tab(BmsScreen.Tab.AUDIT); shot("15_audit_log");
        tab(BmsScreen.Tab.SETTINGS); shot("16_notification_settings");
        act("close", () -> mc().setScreen(null));
        act("save the world", () -> onServer(() -> { server().saveEverything(true, true, true); BorderLinkData.flush(server()); }));
        pause(60);
        act("summary", () -> Init.LOGGER.info("[BmsShowcase] phase 1 finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
    }

    private static void phase2() {
        pause(120);
        check("the ledger survived the restart with real timestamps", () -> data().ledger().all().size() >= 7 && data().ledger().all().stream().allMatch(e -> e.epochMillisUtc() > 0));
        act("use the terminal after the restart", () -> onServer(() -> {
            var p = player();
            p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities();
            p.connection.teleport(100.5, -59, -3.5, 0f, 10f);
            BmsSessions.open(p, TERMINAL);
        }));
        until("the BMS opens", 300, () -> bms() != null && mc().screen == bms());
        pause(60);
        shot("20_overview_after_restart");
        tab(BmsScreen.Tab.ENTRIES); shot("21_entries_after_restart");
        check("entries are still listed", () -> bms().visibleRows() >= 2);
        tab(BmsScreen.Tab.AUDIT); shot("22_audit_after_restart");
        act("close", () -> mc().setScreen(null));
        act("summary", () -> Init.LOGGER.info("[BmsShowcase] phase 2 finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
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
                            new WorldOptions(7L, false, false),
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
        if (!started) { started = true; if (PHASE == 1) phase1(); else phase2(); Init.LOGGER.info("[BmsShowcase] phase {} starts with {} steps", PHASE, STEPS.size()); }
        if (index >= STEPS.size()) { finished = true; return; }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[BmsShowcase] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; Init.LOGGER.info("[BmsShowcase] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }
}
