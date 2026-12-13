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
 * DEV ONLY (gametest source set, never shipped): {@code ./gradlew runClient -Pbooth}. Builds a staffed passport booth in a flat creative
 * world with the REAL prefab, lets the client player be the passenger and drives the REAL lane: an approved inspection, a refusal
 * (the passport is revoked at the desk) and an unstaffed booth. Frames are captured when the officer's own animation reaches a named
 * moment (handover half way, the open passport, the raised stamp, the stamp landing, the return), from a camera that is not the
 * passenger so the passenger and the passport proxy are both in shot. The inspection is slowed down for capture only.
 * Output: {@code run/screenshots/booth_*.png}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class BoothShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.booth");
    private static final BlockPos ANCHOR = new BlockPos(10, -60, 10);
    private static final BlockPos DESK = new BlockPos(13, -60, 11), READER = new BlockPos(14, -60, 11);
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
        // elevated: the lane's glass side wall is 1.5 blocks high, so the cameras look down over it
        double[] overviewEye = p(7.0, -58.0, 5.0), overviewTo = p(14.0, -58.8, 12.0);          // the approach, the booth and the next one along
        double[] frontEye = p(12.6, -58.3, 6.4), frontTo = p(12.6, -58.4, 12.0);               // straight on, like a visitor in the queue
        double[] closeEye = p(9.8, -57.5, 9.0), closeTo = p(13.3, -58.9, 11.9);
        double[] sideEye = p(17.6, -57.5, 9.0), sideTo = p(13.7, -58.9, 11.9);
        double[] exitEye = p(18.0, -57.6, 8.0), exitTo = p(14.6, -59.2, 10.6);
        double[] readerEye = p(12.6, -57.8, 8.0), readerTo = p(14.3, -58.7, 11.2);

        server((mc, s) -> {
            BorderLinkConfig.overrideBoothTimingsForTests(new BoothTimings(44, 140, 36, 44));   // slow, for capture only
            build(s);
        });
        until("the booth is staffed and open", (mc, s) -> staffedAndIdle(s));
        camera(overviewEye, overviewTo); settle(900); shot("booth_01_overview_idle");
        camera(frontEye, frontTo); settle(700); shot("booth_01b_front_straight_on");
        camera(closeEye, closeTo); settle(700); shot("booth_02_officer_idle_closeup");
        camera(sideEye, sideTo); settle(700); shot("booth_03_booth_from_the_side");

        // ---- an approved passenger
        enterChamber(false);
        until("awaiting the passport", (mc, s) -> reader(s).phase() == GatePhase.AWAITING_PASSPORT);
        cameraPlayer(0F, 14F); settle(700); shot("booth_04_passenger_view_before_presenting");
        camera(closeEye, closeTo); settle(600);
        server((mc, s) -> desk(s).serve(player(s)));
        untilFrame("handover under way", f -> f.stage() == Choreography.Stage.HANDOVER && f.carry() >= 0.45F && f.carry() <= 0.6F); shot("booth_05_handover_passport_in_flight");
        camera(sideEye, sideTo);
        untilFrame("the officer reads the passport", f -> f.stage() == Choreography.Stage.INSPECT && f.pages() >= 0.99F && f.lookDown() >= 0.6F); shot("booth_06_inspecting_open_passport");
        camera(closeEye, closeTo);
        untilFrame("stamp raised", f -> f.stage() == Choreography.Stage.STAMP && f.raise() >= 0.92F); shot("booth_07_stamp_raised");
        untilFrame("stamp landed", f -> f.stage() == Choreography.Stage.STAMP && f.marked()); settle(120); shot("booth_08_stamp_approved");
        camera(sideEye, sideTo);
        untilFrame("passport on its way back", f -> f.stage() == Choreography.Stage.GIVE_BACK && f.carry() <= 0.55F && f.carry() >= 0.4F); shot("booth_09_passport_handed_back");
        until("the barrier lifts only now", (mc, s) -> exitPhase(s) == DoorPhase.OPEN);
        camera(exitEye, exitTo); settle(800); shot("booth_10_barrier_open_after_the_return");
        server((mc, s) -> crossAndCheck(s));
        until("the crossing is recorded", (mc, s) -> BorderLinkData.get(s).crossings().forHolder(player(s).getUUID(), 100).size() == 1);

        // ---- a refusal: the passport is revoked while the officer holds it
        enterChamber(true);
        until("awaiting the passport", (mc, s) -> reader(s).phase() == GatePhase.AWAITING_PASSPORT);
        camera(closeEye, closeTo); settle(500);
        server((mc, s) -> desk(s).serve(player(s)));
        untilFrame("the officer reads the passport", f -> f.stage() == Choreography.Stage.INSPECT && f.pages() >= 0.99F);
        server((mc, s) -> BorderLinkData.get(s).passports().revoke(heldPassport(s), s.overworld().getGameTime(), "revoked while at the desk"));
        untilFrame("stamp landed (refused)", f -> f.stage() == Choreography.Stage.STAMP && f.marked()); settle(120); shot("booth_11_stamp_refused");
        camera(sideEye, sideTo);
        until("the passenger is sent back", (mc, s) -> entryPhase(s) == DoorPhase.OPEN && reader(s).phase() != GatePhase.PROCESSING);
        settle(600); shot("booth_12_refused_entry_reopens");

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

    private static volatile boolean cond;

    private static void until(String what, BiPredicate<Minecraft, MinecraftServer> p) {
        step((mc, s, ms) -> {
            if (ms < 50) cond = false;   // never carry the previous wait's answer into this one
            s.execute(() -> { try { cond = p.test(mc, s); } catch (RuntimeException e) { cond = false; } });
            if (ms > 120_000) throw new IllegalStateException("timed out waiting for: " + what);
            return cond && ms > 60;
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
        step((mc, s, ms) -> {
            if (ms < 50) {
                s.execute(() -> look(s, eye, to));
                camPlayer = false;
                return false;
            }
            return ms > 400 && useCamera(mc);
        });
    }

    private static void cameraPlayer(float yaw, float pitch) {
        step((mc, s, ms) -> {
            if (ms < 50) {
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
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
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
        return desk(s).staffed() && reader(s).phase() == GatePhase.IDLE && entryPhase(s) == DoorPhase.OPEN;
    }

    private static DoorPhase entryPhase(MinecraftServer s) { return phase(s, ANCHOR); }

    private static DoorPhase exitPhase(MinecraftServer s) { return phase(s, new BlockPos(14, -60, 10)); }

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
        for (int x = 3; x <= 30; x++) for (int z = 2; z <= 18; z++) level.setBlockAndUpdate(new BlockPos(x, -61, z), net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE.defaultBlockState());
        var built = CheckpointPrefab.place(level, ANCHOR, Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.CHAMBER, 3, false, true), null);
        if (!built.placed()) throw new IllegalStateException("the booth did not build: " + built.survey().issues());
        ((BlockEntityGateReader) level.getBlockEntity(built.reader())).bind(CHECKPOINT);
        // a second booth in the row, as at a real concourse (it just stands there with its own officer)
        var second = CheckpointPrefab.place(level, ANCHOR.offset(9, 0, 0), Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.CHAMBER, 3, false, true), null);
        if (second.placed()) ((BlockEntityGateReader) level.getBlockEntity(second.reader())).bind(CHECKPOINT);
        toOutside(s);
        giveFresh(s);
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
        pl.connection.teleport(8.5, -60, 10.5, 270F, 8F);
    }

    /** A new passenger: step outside, wait for the lane to rest open, then walk in (a teleport; the lane only cares where they stand). */
    private static void enterChamber(boolean freshPassport) {
        server((mc, s) -> { toOutside(s); if (freshPassport) giveFresh(s); });
        until("the lane rests open", (mc, s) -> staffedAndIdle(s));
        server((mc, s) -> player(s).connection.teleport(13.5, -60, 10.5, 0F, 14F));
    }

    private static void crossAndCheck(MinecraftServer s) {
        player(s).connection.teleport(16.5, -60, 10.5, 270F, 8F);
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
