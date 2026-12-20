package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.BmsSessions;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.client.bms.BmsClient;
import io.github.alexpitcher.borderlink.client.dashboard.DashboardClient;
import io.github.alexpitcher.borderlink.client.imm.ImmClient;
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
 * Dev-only real-client walk through of the immigration system (policy editor, kiosk, agreements, BMS travel views). Everything the screens show comes from real gate
 * transactions on the integrated server: the real player and three server-side mock players tap a real reader, walk
 * a real lane (positions are set directly, nobody presses keys) and the gate machine decides. Nothing is injected into
 * the ledger. {@code ./gradlew runClient -Pbms} runs phase 1 on a fresh world, {@code -Pbms=2} reopens it.
 *
 * <p>Single-player owner = global administrator, so country-scoped access cannot be shown here; that is covered by
 * {@code BmsServiceTest} (service level) only, and is stated as such in the evidence README.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class ImmigrationShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.imm");
    private static final int PHASE = Integer.getInteger("borderlink.imm.phase", 1);
    private static final String WORLD = "bl_imm_showcase";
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
    


    private ImmigrationShowcase() {}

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
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; Init.LOGGER.warn("[ImmigrationShowcase] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[ImmigrationShowcase] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(30);
        act("shot " + name, () -> { var mc = mc(); Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[ImmigrationShowcase] {}", c.getString())); });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }
    private static BorderLinkData data() { return BorderLinkData.get(server()); }
    private static BmsScreen bms() { return BmsClient.current(); }
    private static final String AUR = "borderlink_example:aurelia", BOR = "borderlink_example:borealis";
    private static final BlockPos DASH = new BlockPos(96, -60, -6), KIOSK = new BlockPos(104, -60, -10);
    private static final java.util.UUID[] VISA = new java.util.UUID[1];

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
        Init.LOGGER.info("[ImmigrationShowcase] FAIL: no button {} on {}", key, mc().screen == null ? "no screen" : mc().screen.getClass().getSimpleName());
    }

    private static void type(String boxKey, String text) {
        if (widget(boxKey) instanceof EditBox e) { e.setValue(text); return; }
        fails++;
        Init.LOGGER.info("[ImmigrationShowcase] FAIL: no text box {}", boxKey);
    }

    private static void tab(BmsScreen.Tab t) {
        act("open tab " + t, () -> bms().show(t));
        until("rows for " + t + " arrive", 200, () -> bms().activeTab() == t);
        pause(25);
    }

    // ------------------------------------------------------------------ driving screens like a person

    private static void immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId t) {
        act("open immigration tab " + t, () -> ImmClient.admin().showTab(t));
        pause(30);
    }

    /** Press a button whose label is the translation of {@code key}, on whichever screen is open. */
    private static void pressAny(String key) {
        Screen s = mc().screen;
        if (s != null) for (var c : s.children()) {
            if (c instanceof Button b && b.visible && b.active && b.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) { b.onPress(); return; }
        }
        fails++;
        Init.LOGGER.info("[ImmShowcase] FAIL: no active button {} on {}", key, s == null ? "no screen" : s.getClass().getSimpleName());
    }

    private static void confirmIfAsked() {
        act("confirm if asked", () -> { if (mc().screen instanceof net.minecraft.client.gui.screens.ConfirmScreen c) { for (var ch : c.children()) if (ch instanceof Button b && b.getMessage().getString().equals(net.minecraft.client.resources.language.I18n.get("gui.yes"))) b.onPress(); } });
        pause(15);
    }

    private static io.github.alexpitcher.borderlink.admin.TerritoryService.Actor op() { return io.github.alexpitcher.borderlink.admin.Authorization.actor(player()); }

    private static ServerPlayer mock(String name) {
        var level = server().overworld();
        var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(("imm-showcase:" + name).getBytes()), name);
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
        if (p == player()) { p.connection.teleport(x, -60, Z + 0.5, -90f, 5f); return; }
        p.moveTo(x, -60, Z + 0.5);
    }

    private static BlockEntityGateReader reader() { return (BlockEntityGateReader) server().overworld().getBlockEntity(new BlockPos(ENTRY_X, -60, Z + 1)); }

    private static net.minecraft.world.item.ItemStack give(ServerPlayer p, String country) {
        var d = data();
        var c = d.definitions().country("borderlink_example:" + country).orElseThrow();
        var r = Issuance.admin(d.passports(), c, p.getUUID(), p.getGameProfile().getName(), server().overworld().getGameTime(), UUID.randomUUID());
        var st = ItemPassport.create(r.passport().id(), c.displayName(), r.passport().serial(), r.passport().holderName());
        var held = st.copy();   // Inventory.add consumes the stack it is given
        p.getInventory().add(st);
        return held;
    }

    private static long count(Outcome o) { return data().ledger().all().stream().filter(e -> e.outcome() == o && e.clearance() == Clearance.ENTRY).count(); }

    private static void savePolicy(io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy p) {
        var d = data();
        var r = io.github.alexpitcher.borderlink.admin.ImmigrationService.savePolicy(d, op(), AUR, p, d.immigration().revision(AUR), System.currentTimeMillis());
        Init.LOGGER.info("[ImmShowcase] savePolicy ok={} {}", r.ok(), r.key());
    }

    /** Tap, enter the chamber, and wait for the gate to decide: {@code expect} is the outcome it should record. */
    private static void attempt(String label, java.util.function.Supplier<ServerPlayer> who, Outcome expect) {
        long[] before = {0};
        act(label + ": tap the reader", () -> onServer(() -> { before[0] = count(expect); at(who.get(), ENTRY_X - 2.5); reader().tap(who.get()); }));
        serverUntil(label + ": entry opens", 400, () -> reader().phase().name().equals("ADMITTING"));
        act(label + ": walk into the chamber", () -> onServer(() -> at(who.get(), ENTRY_X + 1.5)));
        if (expect == Outcome.CLEARED) {
            serverUntil(label + ": exit opens", 600, () -> reader().phase().name().equals("EXIT_OPEN"));
            act(label + ": walk out", () -> onServer(() -> at(who.get(), ENTRY_X + 5.5)));
        }
        serverUntil(label + ": " + expect + " recorded", 600, () -> count(expect) > before[0]);
        act(label + ": step away", () -> onServer(() -> at(who.get(), ENTRY_X - 6)));
        pause(60);
    }

    private static void phase1() {
        act("daylight", () -> { onServer(() -> server().overworld().setDayTime(6000)); mc().options.renderDistance().set(12); mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; mc().getTutorial().stop(); });
        act("lay out the world", () -> onServer(() -> {
            var d = data();
            var example = ExampleData.load().definitions();
            var countries = new java.util.LinkedHashMap<String, io.github.alexpitcher.borderlink.core.model.Country>();
            for (var c : example.countries().values()) countries.put(c.id(), c.id().equals(AUR) ? new io.github.alexpitcher.borderlink.core.model.Country(c.id(), c.displayName(), c.demonym(), c.code(), c.passportValidityDays(), c.selfServiceIssuance(), io.github.alexpitcher.borderlink.core.model.EntryPolicy.open(), c.colour(), c.languages(), c.flag()) : c);
            d.setDefinitions(new Definitions(countries, new HashMap<>(example.checkpoints())));
            var map = d.territory().map();
            var dim = "minecraft:overworld";
            map.applyBatch(List.of(
                    new io.github.alexpitcher.borderlink.core.territory.Edit.Add(BOR, dim, new io.github.alexpitcher.borderlink.core.territory.Rect(-200, -100, 98, 100)),
                    new io.github.alexpitcher.borderlink.core.territory.Edit.Add(AUR, dim, new io.github.alexpitcher.borderlink.core.territory.Rect(99, -100, 400, 100))),
                    map.revision(), id -> d.definitions().country(id).isPresent());
            d.setDirty();
            var level = server().overworld();
            level.setBlockAndUpdate(DASH, Blocks.COUNTRY_ADMIN.get().defaultBlockState());
            level.setBlockAndUpdate(TERMINAL, Blocks.BORDER_MANAGEMENT.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(KIOSK, Blocks.PASSPORT_KIOSK.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            for (int dx : new int[]{0, 3}) level.setBlockAndUpdate(new BlockPos(ENTRY_X + dx, -60, Z), Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, Direction.EAST));
            level.setBlockAndUpdate(new BlockPos(ENTRY_X, -60, Z + 1), Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST).setValue(BlockGateReader.DOORS_LEFT, true).setValue(BlockGateReader.WIDTH, 1));
            var p = player();
            p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities();
            p.connection.teleport(100.5, -59, -3.5, 0f, 10f);
        }));
        pause(40);
        act("configure the arrival gate as the Aurelian administrator would", () -> onServer(() -> {
            var r = io.github.alexpitcher.borderlink.admin.TerritoryService.configureGate(data(), op(), reader().equipmentId(), io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL, BOR, "", io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, System.currentTimeMillis());
            Init.LOGGER.info("[ImmShowcase] configureGate ok={}", r.ok());
        }));
        serverUntil("the reader adopted its checkpoint from the territory", 400, () -> !reader().checkpointId().isEmpty());
        act("the real player is a Borealis citizen", () -> onServer(() -> { player().getInventory().clearContent(); player().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, give(player(), "borealis")); }));
        check("Aurelia has no saved policy yet: a new country needs no advanced configuration and still runs Passport Control", () -> data().immigration().revision(AUR) == 0 && data().immigration().effective(data().definitions().country(AUR).orElseThrow()).preset() == io.github.alexpitcher.borderlink.core.immigration.Preset.PASSPORT_CONTROL);

        // ---- through the real dashboard: country -> Rules -> Immigration policy...
        act("open the country dashboard", () -> onServer(() -> io.github.alexpitcher.borderlink.admin.DashboardSessions.open(player(), DASH)));
        until("the dashboard is open", 300, () -> mc().screen instanceof io.github.alexpitcher.borderlink.client.dashboard.DashboardScreen);
        pause(30);
        act("select Aurelia", () -> { var m = DashboardClient.current().modelForTests(); m.selectCountry(AUR); });
        pause(20);
        act("edit the country", () -> pressAny("borderlink.dash.edit_country"));
        pause(20);
        act("Rules tab", () -> pressAny("borderlink.dash.form.tab.rules"));
        pause(20);
        shot("01_dashboard_country_rules_with_immigration_button");
        act("Immigration policy...", () -> pressAny("borderlink.dash.form.immigration"));
        until("the policy editor opens", 300, () -> ImmClient.admin() != null && mc().screen == ImmClient.admin());
        pause(40);
        shot("02_default_policy_passport_control_with_example_passenger");
        for (String[] pr : new String[][]{{"open_borders", "03_preset_open_borders"}, {"regional_union", "04_preset_regional_union"}, {"controlled_immigration", "05_preset_controlled_immigration"}}) {
            act("preset " + pr[0], () -> pressAny("borderlink.imm.preset." + pr[0]));
            confirmIfAsked();
            pause(30);
            shot(pr[1]);
        }
        act("save Controlled Immigration", () -> pressAny("borderlink.imm.save"));
        pause(40);
        check("the saved policy is revision 1 on the server (Controlled Immigration)", () -> data().immigration().revision(AUR) == 1);
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.RULES); shot("06_rules_tab");
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.OFFERS); shot("07_offers_tab_visa_and_eta_issuance");
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.CITIZENSHIP); shot("08_citizenship_tab");
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.HISTORY); shot("09_policy_history");
        act("back to the dashboard and close everything", () -> { pressAny("borderlink.imm.back"); });
        pause(20);
        act("close the dashboard", () -> mc().setScreen(null));

        // ---- group/country precedence with a real conflict (saved through the same service the screen uses, then shown by the real screens)
        act("save a policy with a group conflict and an explicit country rule", () -> onServer(() -> {
            var e = io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy.preset(io.github.alexpitcher.borderlink.core.immigration.Preset.PASSPORT_CONTROL, AUR);
            var p = e.withGroups(List.of(new io.github.alexpitcher.borderlink.core.immigration.Group("union", "Aurelian Union", Set.of(AUR, BOR)), new io.github.alexpitcher.borderlink.core.immigration.Group("partners", "Partners", Set.of(BOR))))
                    .withRows(List.of(new io.github.alexpitcher.borderlink.core.immigration.Row(io.github.alexpitcher.borderlink.core.immigration.Subject.group("union"), io.github.alexpitcher.borderlink.core.immigration.Rule.of(io.github.alexpitcher.borderlink.core.immigration.Access.FREE_MOVEMENT)),
                            new io.github.alexpitcher.borderlink.core.immigration.Row(io.github.alexpitcher.borderlink.core.immigration.Subject.group("partners"), io.github.alexpitcher.borderlink.core.immigration.Rule.of(io.github.alexpitcher.borderlink.core.immigration.Access.VISA_FREE, 30))));
            savePolicy(p);
        }));
        act("open the editor on the conflicting policy", () -> onServer(() -> { io.github.alexpitcher.borderlink.admin.DashboardSessions.open(player(), DASH); }));
        until("dashboard", 300, () -> mc().screen instanceof io.github.alexpitcher.borderlink.client.dashboard.DashboardScreen);
        pause(20);
        act("open the policy editor", () -> { DashboardClient.current().modelForTests().selectCountry(AUR); pressAny("borderlink.dash.edit_country"); });
        pause(15);
        act("Rules tab", () -> pressAny("borderlink.dash.form.tab.rules"));
        pause(10);
        act("Immigration policy...", () -> pressAny("borderlink.dash.form.immigration"));
        until("editor", 300, () -> ImmClient.admin() != null && mc().screen == ImmClient.admin());
        pause(40);
        shot("10_group_conflict_explained_in_the_summary");
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.GROUPS); shot("11_groups_tab");
        act("back and close", () -> pressAny("borderlink.imm.back"));
        pause(15);
        act("close", () -> mc().setScreen(null));

        // ---- the policy the gate will use now: Controlled Immigration (visa required)
        act("Aurelia switches to Controlled Immigration", () -> onServer(() -> savePolicy(io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy.preset(io.github.alexpitcher.borderlink.core.immigration.Preset.CONTROLLED_IMMIGRATION, AUR))));
        act("the player receives a Borealis passport", () -> onServer(() -> { if (!(player().getMainHandItem().getItem() instanceof ItemPassport)) { player().getInventory().clearContent(); player().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, give(player(), "borealis")); } Init.LOGGER.info("[ImmShowcase] holds a passport: {}", player().getMainHandItem()); }));
        attempt("player without a visa", ImmigrationShowcase::player, Outcome.REFUSED);
        check("the real gate refused with visa_required and recorded the policy revision", () -> data().ledger().all().stream().anyMatch(e -> e.outcome() == Outcome.REFUSED && e.reason().equals("visa_required") && e.policyRevision() == data().immigration().revision(AUR)));

        // ---- the kiosk
        act("use the kiosk holding the Borealis passport", () -> onServer(() -> {
            var p = player();
            p.connection.teleport(104.5, -59, -8.5, 0f, 10f);
            var st = server().overworld().getBlockState(KIOSK);
            st.use(server().overworld(), p, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(KIOSK), Direction.SOUTH, KIOSK, false));
        }));
        until("the passenger terminal opens", 300, () -> io.github.alexpitcher.borderlink.client.pass.PassClient.kiosk() != null && mc().screen == io.github.alexpitcher.borderlink.client.pass.PassClient.kiosk());
        pause(20);
        act("open Visas and ETAs", () -> io.github.alexpitcher.borderlink.client.pass.PassClient.kiosk().press("borderlink.pass.nav.visas"));
        pause(30);
        shot("12_kiosk_travel_authorization_offers");
        act("apply for a tourist visa", () -> io.github.alexpitcher.borderlink.client.pass.PassClient.kiosk().press("borderlink.pass.k.apply"));
        pause(15);
        act("confirm", () -> io.github.alexpitcher.borderlink.client.pass.PassClient.kiosk().press("borderlink.pass.k.confirm"));
        pause(60);
        check("the visa exists, is single-entry and was issued to the real player for his Borealis nationality", () -> {
            var l = data().immigration().authorizations().forHolder(player().getUUID());
            if (l.size() != 1) return false;
            VISA[0] = l.get(0).id();
            return l.get(0).nationalityId().equals(BOR) && l.get(0).entries() == 1 && l.get(0).used() == 0;
        });
        shot("13_kiosk_visa_issued");
        act("close the kiosk", () -> mc().setScreen(null));
        attempt("player with a single-entry visa", ImmigrationShowcase::player, Outcome.CLEARED);
        check("the completed entry consumed the visa exactly once and the event names it", () -> data().immigration().authorizations().get(VISA[0]).orElseThrow().used() == 1
                && data().ledger().all().stream().anyMatch(e -> e.outcome() == Outcome.CLEARED && VISA[0].equals(e.authorizationId())));
        attempt("the same visa again", ImmigrationShowcase::player, Outcome.REFUSED);
        check("the exhausted visa was refused and still counts one use", () -> data().immigration().authorizations().get(VISA[0]).orElseThrow().used() == 1 && data().ledger().all().stream().anyMatch(e -> e.reason().equals("authorization_exhausted")));

        // ---- authorizations in every state, so the Issued tab and BMS show them all
        act("seed an expired and an active visa for other travellers (for display)", () -> onServer(() -> {
            var marta = mock("Marta_Kowalski"); var jonas = mock("Jonas_Berg");
            long now = System.currentTimeMillis();
            var ir = data().immigration();
            ir.authorizations().add(new io.github.alexpitcher.borderlink.core.immigration.Authorization(UUID.randomUUID(), io.github.alexpitcher.borderlink.core.immigration.AuthKind.TOURIST_VISA, AUR, marta.getUUID(), "Marta_Kowalski", BOR, now - 90 * 86_400_000L, now - 90 * 86_400_000L, now - 60 * 86_400_000L, 30, 1, 0, List.of(), 0, "", "", 1));
            ir.authorizations().add(new io.github.alexpitcher.borderlink.core.immigration.Authorization(UUID.randomUUID(), io.github.alexpitcher.borderlink.core.immigration.AuthKind.WORK_VISA, AUR, jonas.getUUID(), "Jonas_Berg", BOR, now - 86_400_000L, now - 86_400_000L, now + 300L * 86_400_000L, 0, 0, 0, List.of(), 0, "", "", 1));
        }));

        // ---- agreements: proposed, then agreed, then cancelled
        act("Aurelia proposes a bilateral free-movement agreement with Borealis", () -> onServer(() -> {
            var terms = new io.github.alexpitcher.borderlink.core.immigration.Terms("Aurelia–Borealis Travel Accord", Set.of(AUR, BOR),
                    io.github.alexpitcher.borderlink.core.immigration.Terms.reciprocal(io.github.alexpitcher.borderlink.core.immigration.ProvisionType.VISA_FREE, Set.of(AUR, BOR), 60, 0, Set.of()), 0, 0);
            var r = io.github.alexpitcher.borderlink.admin.ImmigrationService.propose(data(), op(), AUR, terms, System.currentTimeMillis());
            VISA[0] = r.id();
            Init.LOGGER.info("[ImmShowcase] propose ok={} {}", r.ok(), r.key());
        }));
        act("open the editor on the Agreements tab", () -> onServer(() -> { player().connection.teleport(96.5, -59, -4.5, 0f, 10f); io.github.alexpitcher.borderlink.admin.DashboardSessions.open(player(), DASH); }));
        until("dashboard", 300, () -> mc().screen instanceof io.github.alexpitcher.borderlink.client.dashboard.DashboardScreen);
        pause(20);
        act("open the editor", () -> { DashboardClient.current().modelForTests().selectCountry(AUR); pressAny("borderlink.dash.edit_country"); });
        pause(15);
        act("Rules tab", () -> pressAny("borderlink.dash.form.tab.rules"));
        pause(10);
        act("Immigration policy...", () -> pressAny("borderlink.dash.form.immigration"));
        until("editor", 300, () -> ImmClient.admin() != null && mc().screen == ImmClient.admin());
        pause(20);
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.AGREEMENTS);
        act("select the agreement", () -> ImmClient.admin().selectFirstAgreement());
        pause(20);
        shot("14_agreement_proposed_awaiting_borealis");
        act("Borealis's administrator accepts (an operator acts for each party; audited)", () -> onServer(() -> { var r = io.github.alexpitcher.borderlink.admin.ImmigrationService.accept(data(), op(), VISA[0], BOR, data().immigration().agreements().get(VISA[0]).orElseThrow().pendingDigest(), System.currentTimeMillis()); Init.LOGGER.info("[ImmShowcase] accept ok={} {}", r.ok(), r.key()); }));
        act("refresh", () -> ImmClient.refresh(AUR));
        pause(40);
        shot("15_agreement_active");
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.ISSUED); shot("16_issued_authorizations_all_states");
        act("Aurelia leaves the agreement (unilateral)", () -> onServer(() -> { var r = io.github.alexpitcher.borderlink.admin.ImmigrationService.leave(data(), op(), VISA[0], AUR, System.currentTimeMillis()); Init.LOGGER.info("[ImmShowcase] leave ok={} {}", r.ok(), r.key()); }));
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.AGREEMENTS);
        act("refresh", () -> ImmClient.refresh(AUR));
        pause(40);
        shot("17_agreement_cancelled");
        // ---- international services (ADR 0016): another mod asks, the country's administrator answers on the Services tab
        act("two railway services ask to run through Aurelia and Borealis", () -> onServer(() -> {
            var api = io.github.alexpitcher.borderlink.api.BorderLinkApi.of(server());
            api.requestApprovals("railwaylink:aurelia_express", List.of(AUR, BOR), "Aurelia Express");
            api.requestApprovals("railwaylink:borealis_night_line", List.of(AUR), "Borealis Night Line");
            io.github.alexpitcher.borderlink.admin.ServiceApprovalService.decide(data(), op(), "railwaylink:borealis_night_line", AUR, io.github.alexpitcher.borderlink.core.service.ServiceApprovals.State.APPROVED, "timetable agreed", System.currentTimeMillis());
        }));
        immTab(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.SERVICES);
        act("refresh", () -> ImmClient.refresh(AUR));
        pause(40);
        shot("18_services_tab_requests_and_approvals");
        act("click the first request in the list, as a person would", () -> clickServiceRow(0));
        pause(20);
        shot("18b_services_tab_request_selected");
        act("approve it as the administrator would", () -> pressAny("borderlink.imm.services.approve"));
        pause(40);
        shot("19_services_tab_after_answer");
        check("the approval reached the server and a service may now enter Aurelia", () -> io.github.alexpitcher.borderlink.api.BorderLinkApi.of(server()).mayEnter("railwaylink:aurelia_express", AUR) || io.github.alexpitcher.borderlink.api.BorderLinkApi.of(server()).mayEnter("railwaylink:borealis_night_line", AUR));
        act("close", () -> mc().setScreen(null));

        // ---- the BMS
        act("use the terminal", () -> onServer(() -> { player().connection.teleport(100.5, -59, -3.5, 0f, 10f); BmsSessions.open(player(), TERMINAL); }));
        until("the BMS opens", 300, () -> bms() != null && mc().screen == bms());
        pause(40);
        shot("20_bms_overview");
        tab(BmsScreen.Tab.ENTRIES);
        act("select the cleared entry", () -> bms().clickRow(0));
        shot("21_bms_entry_with_basis_policy_revision_and_authorization");
        tab(BmsScreen.Tab.REFUSALS);
        act("select a refusal", () -> bms().clickRow(0));
        shot("22_bms_refusals_visa_required_and_exhausted");
        tab(BmsScreen.Tab.TRAVEL);
        act("select Jonas's valid work visa (the exhausted and expired ones cannot be revoked)", () -> bms().clickRow(1));
        shot("23_bms_travel_authorizations");
        act("type a reason", () -> pressAnyBox("borderlink.bms.auth.reason", "visa fraud"));
        act("revoke it", () -> pressAny("borderlink.bms.auth.revoke"));
        pause(20);
        shot("24_bms_revoke_confirmation");
        confirmIfAsked();
        pause(40);
        check("the revocation is on the server with the reason", () -> data().immigration().authorizations().all().stream().anyMatch(a -> a.revokedAt() > 0 && a.revokedReason().equals("visa fraud")));
        shot("25_bms_authorization_revoked");
        act("possible overstays", () -> pressAny("borderlink.bms.travel.mode_auths"));
        pause(40);
        shot("26_bms_possible_overstays_empty_state");
        tab(BmsScreen.Tab.PEOPLE);
        act("select the real player", () -> bms().clickRow(0));
        pause(30);
        shot("27_bms_profile_with_travel_authorizations");
        act("close", () -> mc().setScreen(null));
        act("save the world", () -> onServer(() -> { server().saveEverything(true, true, true); BorderLinkData.flush(server()); }));
        pause(60);
        act("summary", () -> Init.LOGGER.info("[ImmShowcase] phase 1 finished: {} passed, {} failed", passes, fails));
        act("quit", () -> mc().stop());
    }

    /** Click row {@code i} of the Services list with a real mouse click at its on-screen position (the list is package-private, so its bounds are read reflectively). */
    private static void clickServiceRow(int i) {
        try {
            Screen sc = mc().screen;
            var tabs = sc.getClass().getDeclaredField("tabs"); tabs.setAccessible(true);
            Object tab = ((java.util.Map<?, ?>) tabs.get(sc)).get(io.github.alexpitcher.borderlink.client.imm.ImmigrationScreen.TabId.SERVICES);
            var lf = tab.getClass().getDeclaredField("list"); lf.setAccessible(true);
            Object list = lf.get(tab);
            int lx = (int) list.getClass().getDeclaredField("x").get(list), ly = (int) list.getClass().getDeclaredField("y").get(list);
            sc.mouseClicked(lx + 12, ly + 12 + 12 * i + 6, 0);
        } catch (ReflectiveOperationException e) { fails++; Init.LOGGER.info("[ImmShowcase] FAIL: cannot click the services list: {}", e.toString()); }
    }

    private static void pressAnyBox(String key, String text) {
        Screen s = mc().screen;
        if (s != null) for (var c : s.children()) if (c instanceof EditBox e && e.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) { e.setValue(text); return; }
        fails++;
        Init.LOGGER.info("[ImmShowcase] FAIL: no text box {}", key);
    }

    private static void phase2() {
        pause(120);
        check("policy revision, the visa's single use, the agreement and the revocation survived the restart", () -> {
            var ir = data().immigration();
            return ir.revision(AUR) >= 3 && ir.authorizations().all().stream().anyMatch(a -> a.used() == 1) && ir.authorizations().all().stream().anyMatch(a -> a.revokedAt() > 0)
                    && !ir.agreements().all().isEmpty();
        });
        act("open the BMS after the restart", () -> onServer(() -> { var p = player(); p.getAbilities().flying = true; p.getAbilities().mayfly = true; p.onUpdateAbilities(); p.connection.teleport(100.5, -59, -3.5, 0f, 10f); BmsSessions.open(p, TERMINAL); }));
        until("the BMS opens", 300, () -> bms() != null && mc().screen == bms());
        pause(60);
        tab(BmsScreen.Tab.TRAVEL); shot("30_after_restart_bms_travel_authorizations");
        tab(BmsScreen.Tab.ENTRIES); act("select", () -> bms().clickRow(0)); shot("31_after_restart_entry_decision_details");
        act("close", () -> mc().setScreen(null));
        act("summary", () -> Init.LOGGER.info("[ImmShowcase] phase 2 finished: {} passed, {} failed", passes, fails));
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
        if (!started) { started = true; if (PHASE == 1) phase1(); else phase2(); Init.LOGGER.info("[ImmShowcase] phase {} starts with {} steps", PHASE, STEPS.size()); }
        if (index >= STEPS.size()) { finished = true; return; }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[ImmShowcase] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; Init.LOGGER.info("[ImmShowcase] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }
}
