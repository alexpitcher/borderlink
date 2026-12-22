package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
 * DEV ONLY (gametest source set, never shipped): {@code ./gradlew runClient -Psecurity}. Builds a staffed booth lane in a flat creative world
 * with the real prefab, makes the client player present a REVOKED passport at the desk, and captures the lane while its security alarm runs:
 * door LEDs lit and dark phases of the 4 Hz flash, the action-bar reason, and the lane returning to normal afterwards.
 * Output: {@code run/screenshots/security_*.png}. Sound cannot be captured; the log lines show when the alarm started and ended.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class SecurityShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.security");
    private static final BlockPos ANCHOR = new BlockPos(10, -60, 10);
    private static final BlockPos DESK = new BlockPos(10, -60, 12), READER = new BlockPos(10, -60, 11);
    private static final String CHECKPOINT = "borderlink_example:borealis_to_aurelia";
    /** On with -PsecurityTailgate: the alarm is a tailgate (#259) rather than a revoked passport. */
    private static final boolean TAILGATE = Boolean.getBoolean("borderlink.security.tailgate");

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }

    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;
    private static ArmorStand cam;
    private static int camId = -1;
    private static boolean camPlayer;

    private SecurityShowcase() {}

    private static double[] p(double x, double y, double z) { return new double[]{x, y, z}; }

    static {
        double[] overviewEye = p(3.5, -58.6, 6.0), overviewTo = p(9.0, -57.6, 10.8);     // up the approach to the ceiling row
        double[] lightEye = p(5.2, -58.9, 9.2), lightTo = p(7.2, -57.1, 10.5);            // under the lights, looking up and along
        double[] sideEye = p(5.0, -57.9, 7.4), sideTo = p(7.0, -57.2, 10.5);              // from the side: housing, rim and diffuser
        double[] sounderEye = p(8.2, -58.8, 8.8), sounderTo = p(8.5, -57.2, 10.5);        // the sounder
        double[] doorEye = p(8.0, -59.2, 8.8), doorTo = p(10.3, -59.3, 10.0);             // the gate LED
        double[] beaconEye = p(9.4, -58.7, 11.6), beaconTo = p(9.0, -57.3, 13.0);         // the combined beacon
        double[] laneEye = p(3.0, -58.0, 5.5), laneTo = p(12.5, -59.0, 11.0);             // the whole checkpoint

        server((mc, s) -> {
            BorderLinkConfig.overrideBoothTimingsForTests(new BoothTimings(20, 40, 20, 20));
            longAlarm();
            build(s);
        });
        until("the booth is staffed and idle", (mc, s) -> staffedAndIdle(s));
        server((mc, s) -> bindDevices(s));
        camera(overviewEye, overviewTo); settle(1500);   // the first camera needs time to be tracked by the client
        camera(overviewEye, overviewTo); settle(600); shot("security_01_idle_ceiling_lights_white");
        camera(lightEye, lightTo); settle(500); shot("security_02_idle_light_closeup");
        camera(sideEye, sideTo); settle(500); shot("security_03_idle_light_side");
        camera(sounderEye, sounderTo); settle(500); shot("security_04_sounder_closeup");
        camera(beaconEye, beaconTo); settle(500); shot("security_04b_beacon_idle_closeup");
        camera(laneEye, laneTo); settle(500); shot("security_05_idle_checkpoint");

        // the device screen (the real one, opened by the real right-click path on the server)
        server((mc, s) -> { toOutside(s); player(s).connection.teleport(8.5, -60, 10.5, 270F, -40F); });
        camera(lightEye, lightTo);
        server((mc, s) -> io.github.alexpitcher.borderlink.admin.SecuritySessions.open(player(s), firstLight()));
        settle(1500); shot("security_05b_device_screen");
        server((mc, s) -> { io.github.alexpitcher.borderlink.admin.SecuritySessions.clear(); });
        step((mc, s, ms) -> { mc.execute(() -> mc.setScreen(null)); return ms > 300; });

        server((mc, s) -> player(s).connection.teleport(9.2, -60, 12.5, 270F, 12F));   // at the front of the desk
        if (TAILGATE) {
            // a second person in the chamber (#259): the same alarm as the gate would raise, on the same board, with the same lights
            server((mc, s) -> raiseTailgate(s));
        } else server((mc, s) -> {
            BorderLinkData.get(s).passports().revoke(heldPassport(s), s.overworld().getGameTime(), "blacklisted for the showcase");
            desk(s).serve(player(s));
        });
        until("the alarm is ringing", (mc, s) -> reader(s).securityAlarmActive());
        server((mc, s) -> Init.LOGGER.info("[SecurityShowcase] alarm started, output={}", reader(s).securityOutput()));
        camera(overviewEye, overviewTo);
        untilFlash(true); shot("security_06_alarm_ceiling_bright_red");
        untilFlash(false); shot("security_07_alarm_ceiling_dim_red");
        camera(lightEye, lightTo);
        untilFlash(true); shot("security_08_alarm_light_closeup_bright");
        untilFlash(false); shot("security_09_alarm_light_closeup_dim");
        camera(sideEye, sideTo);
        untilFlash(true); shot("security_10_alarm_light_side");
        camera(beaconEye, beaconTo);
        untilFlash(true); shot("security_10b_alarm_beacon_bright");
        untilFlash(false); shot("security_10c_alarm_beacon_dim");
        camera(doorEye, doorTo);
        untilFlash(true); shot("security_11_alarm_gate_led_on");
        camera(laneEye, laneTo);
        untilFlash(true); shot("security_12_alarm_checkpoint");
        until("the alarm has ended by itself", (mc, s) -> !reader(s).securityAlarmActive());
        server((mc, s) -> Init.LOGGER.info("[SecurityShowcase] alarm ended"));
        camera(overviewEye, overviewTo); settle(1200); shot("security_13_after_alarm_white_again");
        server((mc, s) -> Init.LOGGER.info("[SecurityShowcase] done"));
        step((mc, s, ms) -> { mc.stop(); return true; });
    }

    private static final BlockPos[] LIGHTS = {new BlockPos(6, -57, 9), new BlockPos(6, -57, 11), new BlockPos(8, -57, 9), new BlockPos(8, -57, 11)};
    private static final BlockPos UNBOUND_LIGHT = new BlockPos(6, -57, 14), SOUNDER = new BlockPos(7, -57, 10), BEACON = new BlockPos(9, -57, 13);

    /** Capture only: the camera changes take a second each, so one incident has to ring long enough to be photographed from every angle. */
    /**
     * Raises the tailgate alarm on this lane's board entry, exactly as the reader does when a second player enters the chamber. The
     * reader's ids are private, so they are read the way the other showcase helpers read the reader.
     */
    private static void raiseTailgate(MinecraftServer s) {
        try {
            BlockEntityGateReader r = reader(s);
            var eq = BlockEntityGateReader.class.getDeclaredField("equipmentId"); eq.setAccessible(true);
            var cp = BlockEntityGateReader.class.getDeclaredField("checkpointId"); cp.setAccessible(true);
            io.github.alexpitcher.borderlink.admin.SecurityAlarms.board().raise(null, (java.util.UUID) eq.get(r), (String) cp.get(r),
                    SecurityAlarm.Kind.TAILGATING, s.overworld().getGameTime(), io.github.alexpitcher.borderlink.admin.SecurityAlarms.timing());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not raise the tailgate alarm", e);
        }
    }

    private static void longAlarm() {
        try {
            var f = BorderLinkConfig.class.getDeclaredField("alarmSeconds");
            f.setAccessible(true);
            ((net.minecraftforge.common.ForgeConfigSpec.IntValue) f.get(BorderLinkConfig.SERVER)).set(30);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BlockPos firstLight() { return LIGHTS[0]; }

    /** A ceiling over the approach, four lights and a sounder bound to the lane, and one unbound light for contrast. */
    private static void placeEquipment(ServerLevel level) {
        for (int x = 4; x <= 9; x++) for (int z = 7; z <= 15; z++) level.setBlockAndUpdate(new BlockPos(x, -56, z), net.minecraft.world.level.block.Blocks.SMOOTH_QUARTZ.defaultBlockState());
        for (BlockPos lp : LIGHTS) level.setBlockAndUpdate(lp, io.github.alexpitcher.borderlink.Blocks.SECURITY_CEILING_LIGHT.get().defaultBlockState());
        level.setBlockAndUpdate(UNBOUND_LIGHT, io.github.alexpitcher.borderlink.Blocks.SECURITY_CEILING_LIGHT.get().defaultBlockState());
        level.setBlockAndUpdate(BEACON, io.github.alexpitcher.borderlink.Blocks.SECURITY_BEACON.get().defaultBlockState()
                .setValue(io.github.alexpitcher.borderlink.block.BlockSecurityBeacon.FACING, Direction.DOWN));
        level.setBlockAndUpdate(SOUNDER, io.github.alexpitcher.borderlink.Blocks.SECURITY_SOUNDER.get().defaultBlockState()
                .setValue(io.github.alexpitcher.borderlink.block.BlockSecuritySounder.FACING, Direction.DOWN));
    }

    private static void bindDevices(MinecraftServer s) {
        var level = s.overworld();
        var data = BorderLinkData.get(s);
        var op = new io.github.alexpitcher.borderlink.admin.TerritoryService.Actor(UUID.randomUUID(), "showcase", true, java.util.Set.of());
        var wanted = io.github.alexpitcher.borderlink.core.security.DeviceBinding.lane(reader(s).equipmentId());
        java.util.List<BlockPos> bound = new ArrayList<>(java.util.List.of(LIGHTS));
        bound.add(SOUNDER);
        bound.add(BEACON);
        for (BlockPos bp : bound) {
            if (!(level.getBlockEntity(bp) instanceof io.github.alexpitcher.borderlink.block.BlockEntitySecurityDevice d)) throw new IllegalStateException("no device at " + bp);
            var r = io.github.alexpitcher.borderlink.admin.SecurityDevices.bind(data, op, io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(level), d.binding(), wanted, System.currentTimeMillis());
            if (!r.ok()) throw new IllegalStateException("bind failed: " + r.key());
            d.setBinding(wanted);
        }
        Init.LOGGER.info("[SecurityShowcase] {} devices bound to lane {}", bound.size(), wanted.targetId());
    }

    private static void untilFlash(boolean on) {
        step((mc, s, ms) -> {
            if (ms > 20_000) throw new IllegalStateException("flash phase never seen");
            boolean lit = GateLed.flash(io.github.alexpitcher.borderlink.client.AnimationClock.now(mc.getFrameTime()), 20) > 0.5F;
            return lit == on && ms > 30;
        });
    }

    // step builders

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

    private static void shot(String name) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) {
                done[0] = true;
                Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[SecurityShowcase] {}", c.getString()));
                Init.LOGGER.info("[SecurityShowcase] {} flash={}", name, GateLed.flash(io.github.alexpitcher.borderlink.client.AnimationClock.now(mc.getFrameTime()), 20));
            }
            return ms > 250;
        });
    }

    private static void camera(double[] eye, double[] to) {
        boolean[] placed = {false};
        step((mc, s, ms) -> {
            if (!placed[0]) {
                placed[0] = true;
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
            // the title screen, or (on a CI runner, which opens the accessibility onboarding first) whatever screen sits over it
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_security",
                        new LevelSettings("bl_security", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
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

    private static boolean staffedAndIdle(MinecraftServer s) {
        return desk(s).staffed() && reader(s).phase() == GatePhase.IDLE && entryPhase(s) == DoorPhase.CLOSED;
    }

    private static DoorPhase entryPhase(MinecraftServer s) { return phase(s, ANCHOR); }

    private static DoorPhase phase(MinecraftServer s, BlockPos p) {
        var st = s.overworld().getBlockState(p);
        return st.getBlock() instanceof BlockGateDoor ? st.getValue(BlockGateDoor.PHASE) : null;
    }

    private static UUID heldPassport(MinecraftServer s) { return ItemPassport.passportId(player(s).getMainHandItem()).orElseThrow(); }

    private static void build(MinecraftServer s) {
        var level = s.overworld();
        level.setDayTime(6000);
        BorderLinkData.get(s).setDefinitions(ExampleData.load().definitions());
        // a plain concourse floor (cosmetic); the booth itself, cubicle and canopy included, comes from the real prefab
        for (int x = 3; x <= 30; x++) for (int z = 2; z <= 28; z++) level.setBlockAndUpdate(new BlockPos(x, -61, z), net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE.defaultBlockState());
        var built = CheckpointPrefab.place(level, ANCHOR, Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, false, true), null);
        if (!built.placed()) throw new IllegalStateException("the booth did not build: " + built.survey().issues());
        ((BlockEntityGateReader) level.getBlockEntity(built.reader())).bind(CHECKPOINT);
        // a second booth in the row, as at a real concourse (it just stands there with its own officer)
        var second = CheckpointPrefab.place(level, ANCHOR.offset(9, 0, 0), Direction.EAST, new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, 2, false, true), null);
        if (second.placed()) ((BlockEntityGateReader) level.getBlockEntity(second.reader())).bind(CHECKPOINT);
        placeEquipment(level);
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
        pl.connection.teleport(6.5, -60, 3.5, 270F, 8F);   // out of every camera's way
    }

    /** A new passenger: step outside, wait for the lane to rest open, then walk in (a teleport; the lane only cares where they stand). */
    private static void enterChamber(boolean freshPassport) {
        server((mc, s) -> { toOutside(s); if (freshPassport) giveFresh(s); });
        until("the booth is idle", (mc, s) -> staffedAndIdle(s));
        server((mc, s) -> player(s).connection.teleport(9.2, -60, 12.5, 270F, 12F));
    }

    private static void look(MinecraftServer s, double[] eye, double[] to) {
        // a fresh entity per view: its spawn packet carries the exact position, while moving a tracked armor stand was not reliably followed by the client
        if (cam != null) cam.discard();
        cam = new ArmorStand(s.overworld(), eye[0], eye[1], eye[2]);
        cam.setInvisible(true);
        cam.setNoGravity(true);
        s.overworld().addFreshEntity(cam);
        camId = cam.getId();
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
