package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * DEV ONLY (gametest source set, never shipped): {@code ./gradlew runClient -Pbooth}. Builds a pair of staffed passport booths (one with
 * its gate on the left, one on the right) in a flat creative world with the REAL prefab, lets the client player be the passenger who walks
 * up to the front of a booth, and drives the REAL lane: an approved inspection, a refusal (the passport is revoked at the desk) and an
 * unstaffed booth. Frames are captured when the officer's own animation reaches a named
 * moment (handover half way, the open passport, the raised stamp, the stamp landing, the return), from a camera that is not the
 * passenger so the passenger and the passport proxy are both in shot. The inspection is slowed down for capture only.
 * Output: {@code run/screenshots/booth_*.png}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class BoothShowcase {

    /** On with -Dborderlink.booth=true (./gradlew runClient -Pbooth), or a file named {@code borderlink-booth-showcase} in the game directory (a launcher instance). */
    private static final boolean ON = Boolean.getBoolean("borderlink.booth") || java.nio.file.Files.exists(java.nio.file.Path.of("borderlink-booth-showcase"));
    private static final BlockPos ANCHOR = new BlockPos(10, -60, 10);
    private static final BlockPos DESK = new BlockPos(10, -60, 12), READER = new BlockPos(10, -60, 11);
    private static final String CHECKPOINT = "borderlink_example:borealis_to_aurelia";

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }

    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;
    private static ArmorStand cam;
    private static int camId = -1;
    private static boolean camPlayer;

    private BoothShowcase() {}

    private static double[] p(double x, double y, double z) { return new double[]{x, y, z}; }

    // ------------------------------------------------------------------------------------------ the script

    static {
        // elevated: the lane's glass side wall is 1.5 blocks high, so the cameras look down over it. The booth faces west (the approach);
        // its lane lies on its north side (the passenger's left), and a mirrored second booth stands beside it with its lane on the right.
        double[] overviewEye = p(3.0, -56.8, 4.5), overviewTo = p(12.0, -59.3, 15.0);          // the two booths from the concourse
        double[] frontEye = p(3.6, -58.1, 13.0), frontTo = p(10.0, -58.5, 13.0);               // straight on, like a visitor in the queue
        double[] closeEye = p(7.4, -58.6, 11.4), closeTo = p(11.0, -59.0, 12.6);
        double[] sideEye = p(12.0, -57.2, 6.0), sideTo = p(11.5, -59.0, 12.0);                 // from beside the lane, over its glass
        double[] exitEye = p(18.0, -57.6, 7.0), exitTo = p(13.0, -59.2, 10.4);
        double[] readerEye = p(4.2, -58.2, 12.2), readerTo = p(10.0, -58.4, 12.6);
        double[] inspectEye = p(8.0, -58.1, 10.0), inspectTo = p(10.9, -58.9, 12.4);   // sign, gate, tray and officer in one frame, the passenger beside

        server((mc, s) -> {
            BorderLinkConfig.overrideBoothTimingsForTests(new BoothTimings(44, 140, 36, 44));   // slow, for capture only
            build(s);
        });
        until("the booth is staffed and open", (mc, s) -> staffedAndIdle(s));
        camera(frontEye, frontTo); settle(900);
        camera(overviewEye, overviewTo); settle(900); shot("booth_01_overview_idle");
        camera(frontEye, frontTo); settle(700); shot("booth_01b_front_straight_on");
        camera(closeEye, closeTo); settle(700); shot("booth_02_officer_idle_closeup");
        camera(sideEye, sideTo); settle(700); shot("booth_03_booth_from_the_side");
        server((mc, s) -> s.overworld().setDayTime(18000));
        camera(overviewEye, overviewTo); settle(1500); shot("booth_03b_night");
        camera(closeEye, closeTo); settle(900); shot("booth_03c_night_closeup");
        camera(p(8.6, -58.7, 12.9), p(11.6, -57.05, 12.9)); settle(900); shot("booth_03d_night_ceiling_lights");
        server((mc, s) -> s.overworld().setDayTime(6000));
        // someone walks up: the officer looks at them, the tray brightens
        server((mc, s) -> player(s).connection.teleport(7.2, -60, 12.6, 270F, 6F));
        camera(inspectEye, inspectTo); settle(1500); shot("booth_03e_officer_watches_you_approach");

        // ---- an approved passenger
        enterChamber(false);
        cameraPlayer(270F, 12F); settle(700); shot("booth_04_passenger_view_before_presenting");
        camera(closeEye, closeTo); settle(600);
        server((mc, s) -> desk(s).serve(player(s)));
        untilFrame("handover under way", f -> f.stage() == Choreography.Stage.HANDOVER && f.carry() >= 0.45F && f.carry() <= 0.6F); shot("booth_05_handover_passport_in_flight");
        camera(inspectEye, inspectTo);
        untilFrame("the officer reads the passport", f -> f.stage() == Choreography.Stage.INSPECT && f.pages() >= 0.99F && f.lookDown() >= 0.6F); shot("booth_06_inspecting_open_passport");
        camera(inspectEye, inspectTo);
        untilFrame("stamp raised", f -> f.stage() == Choreography.Stage.STAMP && f.raise() >= 0.92F); shot("booth_07_stamp_raised");
        untilFrame("stamp landed", f -> f.stage() == Choreography.Stage.STAMP && f.marked()); settle(120); shot("booth_08_stamp_approved");
        camera(inspectEye, inspectTo);
        untilFrame("passport on its way back", f -> f.stage() == Choreography.Stage.GIVE_BACK && f.carry() <= 0.55F && f.carry() >= 0.4F); shot("booth_09_passport_handed_back");
        until("the gate opens beside the booth only now", (mc, s) -> entryPhase(s) == DoorPhase.OPEN);
        camera(inspectEye, inspectTo); settle(500); shot("booth_10_gate_opens_after_the_return");
        server((mc, s) -> player(s).connection.teleport(11.5, -60, 10.5, 270F, 8F));   // the passenger steps to the side and through
        until("the exit opens", (mc, s) -> exitPhase(s) == DoorPhase.OPEN);
        camera(exitEye, exitTo); settle(600); shot("booth_10b_exit_open");
        server((mc, s) -> crossAndCheck(s));
        settle(800);
        server((mc, s) -> { var r = reader(s); var pl = player(s); Init.LOGGER.info("[BoothShowcase] after crossing: phase={} status={} pos={} zone={} crossings={}", r.phase(), r.displayKey(), pl.position(), r.lane() == null ? "-" : r.lane().layout().zoneOf(pl.getX(), pl.getY(), pl.getZ()), BorderLinkData.get(s).crossings().forHolder(pl.getUUID(), 100).size()); });
        until("the crossing is recorded", (mc, s) -> BorderLinkData.get(s).crossings().forHolder(player(s).getUUID(), 100).size() == 1);

        // ---- a refusal: the passport is revoked while the officer holds it
        enterChamber(true);
        camera(inspectEye, inspectTo); settle(500);
        server((mc, s) -> desk(s).serve(player(s)));
        untilFrame("the officer reads the passport", f -> f.stage() == Choreography.Stage.INSPECT && f.pages() >= 0.99F);
        server((mc, s) -> BorderLinkData.get(s).passports().revoke(heldPassport(s), s.overworld().getGameTime(), "revoked while at the desk"));
        untilFrame("stamp landed (refused)", f -> f.stage() == Choreography.Stage.STAMP && f.marked()); settle(120); shot("booth_11_stamp_refused");
        until("the lane is refused and at rest", (mc, s) -> reader(s).phase() == GatePhase.IDLE && !reader(s).machineForTests().verifying());
        settle(600); shot("booth_12_refused_gate_stays_shut");

        // ---- unstaffed
        server((mc, s) -> { toOutside(s); });
        until("idle again", (mc, s) -> staffedAndIdle(s));
        server((mc, s) -> officer(s).discard());
        camera(readerEye, readerTo);
        until("the booth is unavailable", (mc, s) -> reader(s).phase() == GatePhase.OUT_OF_SERVICE);
        settle(900); shot("booth_13_unstaffed_display");
        camera(overviewEye, overviewTo); settle(700); shot("booth_14_unstaffed_overview");
        until("a new officer takes the post", (mc, s) -> staffedAndIdle(s));
        settle(700); shot("booth_15_officer_back_at_the_post");
        // the administrator's view: an empty hand at the desk opens the gate's setup with the booth section
        server((mc, s) -> {
            ServerPlayer pl = player(s);
            s.getPlayerList().op(pl.getGameProfile());
            pl.getInventory().selected = 8;
            pl.connection.teleport(9.2, -60, 12.5, 270F, 12F);
            desk(s).serve(pl);
        });
        settle(1500);
        step((mc, s, ms) -> { mc.options.hideGui = false; return ms > 200; });
        shot("booth_16_admin_settings");
        step((mc, s, ms) -> { if (mc.screen != null) mc.execute(() -> mc.screen.onClose()); mc.options.hideGui = true; return ms > 400; });
        // a sign with two wordings: they take turns on the second row (with the lane's category line)
        server((mc, s) -> desk(s).apply(new io.github.alexpitcher.borderlink.core.booth.BoothSettings("1", "Border Control | Contrôle aux frontières", true, 0, 0)));
        camera(frontEye, frontTo); settle(2500); shot("booth_17_sign_wording_a");
        settle(3600); shot("booth_17_sign_wording_b");
        settle(3600); shot("booth_17_sign_wording_c");
        // eight single-lane gates side by side, each with its own sign band over it (#257): the band repeats every cell of a manned
        // lane, and every third cell of an automated one, so these unmanned lanes show the every-third-cell rule
        double[] laneFrontEye = p(3.6, -58.1, 40.0), laneFrontTo = p(10.0, -58.5, 40.0);
        double[] laneRowEyeA = p(3.0, -50.0, 44.0), laneRowToA = p(12.0, -59.5, 80.0);
        double[] laneRowEyeB = p(3.0, -50.0, 80.0), laneRowToB = p(12.0, -59.5, 116.0);
        server((mc, s) -> buildLanes(s));
        settle(1200);
        camera(laneFrontEye, laneFrontTo); settle(900); shot("booth_18_lanes_front_of_lane_one");
        // the band over lane one from the side, close: an unmanned band repeats its title every three cells, so a row of blocks shows it more than once
        camera(p(6.6, -58.2, 42.5), p(10.4, -58.6, 42.5)); settle(900); shot("booth_18b_lane_one_band_close");
        camera(laneRowEyeA, laneRowToA); settle(900); shot("booth_19_lanes_one_to_five");
        camera(laneRowEyeB, laneRowToB); settle(900); shot("booth_20_lanes_five_to_eight");
        // lane one's band, extended to a long run of cells: an automated band repeats its title every third cell (#261), so it shows the copies
        camera(p(4.6, -58.1, 45.0), p(10.4, -58.6, 45.0)); settle(900); shot("booth_21_long_automated_band");
        camera(p(4.4, -57.9, 42.0), p(10.4, -58.6, 46.5)); settle(900); shot("booth_21b_long_automated_band_from_the_row");
        // MTR's brush on a booth band opens the dashboard on the booth's title (#261): the band's own use(), the way a right-click reaches it
        server((mc, s) -> {
            var p = player(s);
            var brush = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("mtr", "brush"));
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(brush));
            // the staffed booth's own band: the lead cell whose link is this booth's reader (lane one is an automated lane, with no title)
            BlockPos lead = null;
            for (int z = 4; z <= 20 && lead == null; z++) for (int x = 6; x <= 14 && lead == null; x++) {
                var at = new BlockPos(x, -58, z);
                if (s.overworld().getBlockEntity(at) instanceof io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia f && f.lead() && READER.equals(f.linkedReader())) lead = at;
            }
            if (lead == null) throw new IllegalStateException("no booth band is linked to the booth's reader");
            var st = s.overworld().getBlockState(lead);
            st.getBlock().use(st, s.overworld(), lead, p, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(lead), Direction.UP, lead, false));
        });
        until("the dashboard opens on the booth's gate", (mc, s) -> mc.screen != null && mc.screen.getClass().getSimpleName().equals("GateScreen"));
        settle(600);
        shot("booth_22_brush_opens_the_booth_dashboard");
        server((mc, s) -> Init.LOGGER.info("[BoothShowcase] done"));
        step(( mc, s, ms) -> { mc.stop(); return true; });
    }

    // ------------------------------------------------------------------------------------------ step builders

    private static void step(Step st) { STEPS.add(st); }

    private static void server(java.util.function.BiConsumer<Minecraft, MinecraftServer> a) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) { done[0] = true; s.execute(() -> a.accept(mc, s)); }
            return ms > 150;
        });
    }

    private static void settle(long millis) { step((mc, s, ms) -> ms >= millis); }

    private static void until(String what, BiPredicate<Minecraft, MinecraftServer> p) {
        var met = new java.util.concurrent.atomic.AtomicBoolean();   // this wait's own answer: a shared one could still hold the previous wait's when a tick came late
        step((mc, s, ms) -> {
            s.execute(() -> { try { met.set(p.test(mc, s)); } catch (RuntimeException e) { met.set(false); } });
            if (ms > 120_000) throw new IllegalStateException("timed out waiting for: " + what);
            return met.get() && ms > 60;
        });
    }

    private static void untilFrame(String what, java.util.function.Predicate<Choreography.Frame> p) {
        step((mc, s, ms) -> {
            if (ms > 120_000) throw new IllegalStateException("timed out waiting for: " + what);
            ImmigrationOfficer o = clientOfficer(mc);
            return o != null && p.test(o.frame(mc.getFrameTime()));
        });
    }

    private static void shot(String name) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) {
                done[0] = true;
                Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[BoothShowcase] {}", c.getString()));
                ImmigrationOfficer o = clientOfficer(mc);
                Init.LOGGER.info("[BoothShowcase] {} frame={} verdict={}", name, o == null ? "none" : o.frame(mc.getFrameTime()), o == null ? "-" : o.verdict());
            }
            return ms > 250;
        });
    }

    private static void camera(double[] eye, double[] to) {
        boolean[] sent = {false};
        step((mc, s, ms) -> {
            if (!sent[0]) {   // once per step, however late the first tick of the step comes
                sent[0] = true;
                s.execute(() -> look(s, eye, to));
                camPlayer = false;
                return false;
            }
            return ms > 400 && useCamera(mc);
        });
    }

    private static void cameraPlayer(float yaw, float pitch) {
        boolean[] sent = {false};
        step((mc, s, ms) -> {
            if (!sent[0]) {
                sent[0] = true;
                s.execute(() -> { ServerPlayer pl = player(s); pl.connection.teleport(pl.getX(), pl.getY(), pl.getZ(), yaw, pitch); });
                camPlayer = true;
                mc.execute(() -> mc.setCameraEntity(mc.player));
                return false;
            }
            return ms > 500;
        });
    }

    // ------------------------------------------------------------------------------------------ world and helpers

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (tick % 200 == 0) Init.LOGGER.info("[BoothShowcase] tick {} screen={} level={} step={}/{}", tick, mc.screen == null ? "none" : mc.screen.getClass().getName(), mc.level != null, step, STEPS.size());
        if (mc.level == null) {
            // the title screen, or (in a modpack) whatever screen sits over it once the game has settled
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_booth",
                        new LevelSettings("bl_booth", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 160) return;
        mc.options.hideGui = true;
        MinecraftServer server = mc.getSingleplayerServer();
        long now = System.currentTimeMillis();
        if (step < 0) { step = 0; stepStart = now; }
        if (step >= STEPS.size()) return;
        if (STEPS.get(step).run(mc, server, now - stepStart)) { step++; stepStart = now; }
    }

    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().get(0); }

    private static BlockEntityGateReader reader(MinecraftServer s) { return (BlockEntityGateReader) s.overworld().getBlockEntity(READER); }

    private static BlockEntityBoothDesk desk(MinecraftServer s) { return (BlockEntityBoothDesk) s.overworld().getBlockEntity(DESK); }

    private static ImmigrationOfficer officer(MinecraftServer s) { return desk(s).officer(); }

    private static boolean staffedAndIdle(MinecraftServer s) {
        return desk(s).staffed() && reader(s).phase() == GatePhase.IDLE && entryPhase(s) == DoorPhase.CLOSED;
    }

    private static DoorPhase entryPhase(MinecraftServer s) { return phase(s, ANCHOR); }

    private static DoorPhase exitPhase(MinecraftServer s) { return phase(s, new BlockPos(13, -60, 10)); }

    private static DoorPhase phase(MinecraftServer s, BlockPos p) {
        var st = s.overworld().getBlockState(p);
        return st.getBlock() instanceof BlockGateDoor ? st.getValue(BlockGateDoor.PHASE) : null;
    }

    private static ImmigrationOfficer clientOfficer(Minecraft mc) {
        if (mc.level == null) return null;
        var list = mc.level.getEntitiesOfClass(ImmigrationOfficer.class, new AABB(DESK).inflate(4, 3, 4));
        return list.isEmpty() ? null : list.get(0);
    }

    private static UUID heldPassport(MinecraftServer s) { return ItemPassport.passportId(player(s).getMainHandItem()).orElseThrow(); }

    private static void build(MinecraftServer s) {
        var level = s.overworld();
        level.setDayTime(6000);
        BorderLinkData.get(s).setDefinitions(ExampleData.load().definitions());
        // a plain concourse floor (cosmetic); the booth itself, cubicle and canopy included, comes from the real prefab
        for (int x = 0; x <= 30; x++) for (int z = 2; z <= 28; z++) level.setBlockAndUpdate(new BlockPos(x, -61, z), net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE.defaultBlockState());
        var built = CheckpointPrefab.place(level, ANCHOR, Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, false, true), null);
        if (!built.placed()) throw new IllegalStateException("the booth did not build: " + built.survey().issues());
        ((BlockEntityGateReader) level.getBlockEntity(built.reader())).bind(CHECKPOINT);
        ((BlockEntityGateReader) level.getBlockEntity(built.reader())).setLaneLabel("1");   // an administrator's lane number, shown on the booth's sign
        // its mirror image beside it, with its gate on the other side: a left booth and a right booth, as at a real concourse
        var second = CheckpointPrefab.place(level, ANCHOR.offset(0, 0, 12), Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, true, true), null);
        if (second.placed()) {
            ((BlockEntityGateReader) level.getBlockEntity(second.reader())).bind(CHECKPOINT);
            ((BlockEntityGateReader) level.getBlockEntity(second.reader())).setLaneLabel("2");
        }
        toOutside(s);
        giveFresh(s);
    }

    /**
     * Eight unmanned single-lane gates, a cell apart every 12 blocks, each with its sign band above the lane: the band comes from the
     * same fascia pieces as a staffed booth's, placed by hand because the prefab only emits them for a staffed booth. The lanes are
     * built from z = 40 so they sit clear of the two booths above.
     */
    private static void buildLanes(MinecraftServer s) {
        var level = s.overworld();
        for (int x = 0; x <= 30; x++) for (int z = 36; z <= 130; z++) level.setBlockAndUpdate(new BlockPos(x, -61, z), net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE.defaultBlockState());
        for (int i = 0; i < 8; i++) {
            BlockPos at = new BlockPos(ANCHOR.getX(), ANCHOR.getY(), 40 + 12 * i);
            boolean mirror = i % 2 == 1;
            var spec = new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, mirror, false);
            var built = CheckpointPrefab.place(level, at, Direction.EAST, spec, null);
            if (!built.placed()) throw new IllegalStateException("lane " + (i + 1) + " did not build: " + built.survey().issues());
            var reader = (BlockEntityGateReader) level.getBlockEntity(built.reader());
            reader.bind(CHECKPOINT);
            reader.setLaneLabel(String.valueOf(i + 1));
            var staffedSpec = new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, mirror, true);
            for (CheckpointPlan.Piece piece : CheckpointPlan.pieces(staffedSpec)) {
                if (piece.kind() != CheckpointPlan.Kind.FASCIA) continue;
                level.setBlockAndUpdate(CheckpointPrefab.pos(at, Direction.EAST, spec, piece),
                        Blocks.BOOTH_FASCIA.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockBoothFascia.FACING, Direction.WEST));
            }
        }
        // lane one's band, carried on along the front to the length of one sign: an automated band, so its title repeats every third cell (#261).
        // The extra cells are the same fascia blocks, placed past the band's far edge in the same row.
        var laneOneSpec = new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, false, true);
        BlockPos farEdge = null;
        int bandCells = 0;
        for (CheckpointPlan.Piece piece : CheckpointPlan.pieces(laneOneSpec)) {
            if (piece.kind() != CheckpointPlan.Kind.FASCIA) continue;
            bandCells++;
            BlockPos q = CheckpointPrefab.pos(new BlockPos(ANCHOR.getX(), ANCHOR.getY(), 40), Direction.EAST, laneOneSpec, piece);
            if (farEdge == null || q.getZ() > farEdge.getZ()) farEdge = q;
        }
        // carry lane one's stretch on to one full-length sign (MAX_SPAN cells); a longer stretch would be split into further signs
        for (int j = 1; j <= io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia.MAX_SPAN - bandCells; j++) {
            level.setBlockAndUpdate(farEdge.offset(0, 0, j),
                    Blocks.BOOTH_FASCIA.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockBoothFascia.FACING, Direction.WEST));
        }
        toOutside(s);
    }

    private static void giveFresh(MinecraftServer s) {
        ServerPlayer pl = player(s);
        BorderLinkData data = BorderLinkData.get(s);
        pl.getInventory().clearContent();
        var country = data.definitions().country("borderlink_example:borealis").orElseThrow();
        var r = Issuance.admin(data.passports(), country, pl.getUUID(), pl.getGameProfile().getName(), s.overworld().getGameTime(), UUID.randomUUID());
        pl.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
        pl.getInventory().selected = 0;
    }

    private static void toOutside(MinecraftServer s) {
        ServerPlayer pl = player(s);
        pl.getAbilities().flying = false;
        pl.getAbilities().mayfly = false;
        pl.onUpdateAbilities();
        pl.connection.teleport(6.5, -60, 3.5, 270F, 8F);   // out of every camera's way
    }

    /** A new passenger: step outside, wait for the booth to be ready, then walk up to the front of the desk (a teleport; the desk only cares who asks). */
    private static void enterChamber(boolean freshPassport) {
        server((mc, s) -> { toOutside(s); if (freshPassport) giveFresh(s); });
        until("the booth is ready", (mc, s) -> staffedAndIdle(s));
        server((mc, s) -> player(s).connection.teleport(9.2, -60, 12.5, 270F, 12F));
    }

    private static void crossAndCheck(MinecraftServer s) {
        player(s).connection.teleport(15.5, -60, 10.5, 270F, 8F);
    }

    private static void look(MinecraftServer s, double[] eye, double[] to) {
        if (cam == null) {
            cam = new ArmorStand(s.overworld(), eye[0], eye[1], eye[2]);
            cam.setInvisible(true);
            cam.setNoGravity(true);
            s.overworld().addFreshEntity(cam);
            camId = cam.getId();
        }
        double dx = to[0] - eye[0], dy = to[1] - eye[1], dz = to[2] - eye[2];
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        cam.moveTo(eye[0], eye[1] - cam.getEyeHeight(), eye[2], yaw, pitch);
        cam.setYHeadRot(yaw);
        cam.yHeadRotO = yaw;
    }

    private static boolean useCamera(Minecraft mc) {
        if (camPlayer || camId < 0 || mc.level == null) return true;
        var e = mc.level.getEntity(camId);
        if (e == null) return false;
        mc.setCameraEntity(e);
        return true;
    }
}
