package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.gate.GateTimings;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (gametest source set, never shipped). When started with {@code -Dborderlink.screenshots=true} it opens a
 * flat world on the integrated server, builds a lane, drives a passenger through it and saves screenshots to
 * {@code run/screenshots}. Used to produce visual evidence from the real client renderer.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class ScreenshotHarness {

    private static final boolean ON = Boolean.getBoolean("borderlink.screenshots");
    private static int tick, joinedAt = -1;
    private static boolean worldRequested, built;
    private static final BlockPos ENTRY = new BlockPos(10, -60, 10), EXIT = new BlockPos(13, -60, 10), READER = new BlockPos(10, -60, 11);

    /** One screenshot: optional server action, camera (eye position looking at a target), settle time (ms), file name. */
    private record Scene(String name, Runnable action, Runnable client, double[] eye, double[] target, int settleMs) {}

    private static void sc(String name, Runnable action, double[] eye, double[] target, int ms) { SCENES.add(new Scene(name, action, null, eye, target, ms)); }

    private static final List<Scene> SCENES = new ArrayList<>();
    private static volatile String SERVER_STATE = "?";
    private static int sceneIdx = -1;
    private static long sceneStart, endAt;

    private ScreenshotHarness() {}

    private static double[] p(double x, double y, double z) { return new double[]{x, y, z}; }

    private static GateTimings timings(int processing, int door) {
        return new GateTimings(2400, 8, processing, door, 8, 2400, 10, 40, 2400);
    }

    private static void forced(String name, String key, String phase, double[] eye, double[] target, String... args) {
        Runnable client = () -> {
            var be = Minecraft.getInstance().level.getBlockEntity(READER);
            if (be instanceof BlockEntityGateReader r) {
                var tag = r.getUpdateTag();
                tag.putString("status", key);
                tag.putString("phase", phase);
                var l = new net.minecraft.nbt.ListTag();
                for (String a : args) l.add(net.minecraft.nbt.StringTag.valueOf(a));
                tag.put("args", l);
                r.handleUpdateTag(tag);
            }
        };
        SCENES.add(new Scene(name, () -> {}, client, eye, target, 1200));
    }

    private static void scenes(MinecraftServer srv) {
        double[] gateEye = p(8.4, -58.5, 10.5), gateTo = p(10.5, -59.2, 10.5);
        double[] rdrEye = p(8.5, -58.2, 11.5), rdrTo = p(10.5, -58.6, 11.5);
        Runnable fresh = () -> { clearVillagers(srv); rebuildLane(srv, true); };
        Runnable ready = () -> { BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)); fresh.run(); };

        sc("00_warmup", () -> { day(srv, 6000); ready.run(); }, p(7.0, -58.7, 13.2), p(11.0, -59.3, 10.8), 2500);
        sc("01_lane_overview_idle", () -> { day(srv, 6000); ready.run(); }, p(7.0, -58.7, 13.2), p(11.0, -59.3, 10.8), 1500);
        sc("02_lane_from_chamber_side", () -> {}, p(11.5, -58.2, 7.4), p(11.5, -59.3, 10.8), 1500);
        sc("03_reader_front_idle", () -> {}, p(8.2, -58.2, 11.5), p(10.5, -58.6, 11.5), 1500);
        sc("04_reader_closeup_angled", () -> {}, p(8.9, -57.9, 12.7), p(10.5, -58.6, 11.5), 1500);
        sc("05_gate_closed_front", () -> {}, gateEye, gateTo, 1500);
        sc("06_gate_indicator_closeup", () -> {}, p(9.0, -58.4, 9.0), p(10.5, -58.6, 10.1), 1500);
        // Door animation through the REAL state machine: tap -> 1 s checking -> entry opens over 80 ticks (4 s, slowed so
        // intermediate frames can be captured at software-rendering frame rates).
        sc("07_gate_opening_early", () -> { BorderLinkConfig.overrideTimingsForTests(timings(20, 80)); fresh.run(); }, gateEye, gateTo, 1500);
        sc("08_gate_opening_early", () -> tap(srv), gateEye, gateTo, 1650);
        sc("09_gate_opening_mid", () -> {}, gateEye, gateTo, 700);
        sc("10_gate_opening_late", () -> {}, gateEye, gateTo, 700);
        sc("11_gate_open", () -> {}, gateEye, gateTo, 2200);
        sc("12_gate_open_oblique", () -> {}, p(8.2, -57.6, 12.4), p(10.5, -59.0, 10.4), 800);
        sc("13_player_scale_passenger_in_lane", () -> villager(srv, 11.5, 10.5, -90), p(11.5, -58.2, 6.8), p(11.5, -59.2, 10.7), 1500);
        sc("14_player_scale_front", () -> {}, p(7.0, -58.4, 10.5), p(11.0, -59.0, 10.5), 800);
        // Reader state sequence: each scene starts from a freshly built lane and drives the real machine.
        sc("20_reader_state_ready", () -> { BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)); fresh.run(); }, rdrEye, rdrTo, 2500);
        sc("21_reader_state_checking", () -> tap(srv), rdrEye, rdrTo, 1800);
        sc("22_reader_state_please_enter", () -> { BorderLinkConfig.overrideTimingsForTests(timings(1, 10)); fresh.run(); tap(srv); }, rdrEye, rdrTo, 2500);
        sc("23_reader_state_denied_no_passport", () -> { BorderLinkConfig.overrideTimingsForTests(timings(2400, 10)); clearVillagers(srv); rebuildLane(srv, false); tap(srv); }, rdrEye, rdrTo, 2500);
        sc("24_reader_state_out_of_service", () -> { fresh.run(); srv.overworld().setBlockAndUpdate(EXIT, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()); }, rdrEye, rdrTo, 3000);
        // Display gallery: states that need a person inside the chamber or odd timing are forced onto the CLIENT block entity
        // (rendering showcase only; the real server states are covered by the scenes above and by the GameTests).
        forced("50_display_checking", "borderlink.status.checking", "CHECKING", rdrEye, rdrTo);
        forced("51_display_approved", "borderlink.status.approved", "EXITING", rdrEye, rdrTo);
        forced("52_display_return_to_entrance", "borderlink.status.return_to_entrance", "RETURN_OPEN", rdrEye, rdrTo);
        forced("53_display_denied_expired", "borderlink.denial.document_expired", "IDLE", rdrEye, rdrTo);
        forced("54_display_denied_wrong_lane", "borderlink.denial.wrong_lane", "IDLE", rdrEye, rdrTo, "Aurelia");
        forced("55_display_emergency", "borderlink.status.emergency", "EMERGENCY", rdrEye, rdrTo);
        // Kiosk + night
        sc("30_kiosk_front", () -> kiosk(srv), p(13.5, -58.4, 16.2), p(13.5, -58.7, 14.5), 2000);
        sc("31_kiosk_angled", () -> {}, p(15.4, -58.2, 16.0), p(13.5, -58.9, 14.5), 800);
        sc("40_night_lane_overview", () -> { day(srv, 18000); rebuildLane(srv, true); }, p(7.0, -58.7, 13.2), p(11.0, -59.3, 10.8), 3000);
        sc("41_night_reader_closeup", () -> {}, p(8.9, -57.9, 12.4), p(10.5, -58.6, 11.5), 1500);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_shots",
                        new LevelSettings("bl_shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        int t = tick - joinedAt;
        mc.options.hideGui = true;
        var server = mc.getSingleplayerServer();

        if (t == 120) { server.execute(() -> { build(server); scenes(server); built = true; }); return; }
        if (!built || t < 200) return;
        long now = System.currentTimeMillis();
        server.execute(() -> sampleServer(server));
        if (sceneIdx < 0) { startScene(server, 0, now); return; }
        if (sceneIdx < SCENES.size() && now - sceneStart >= SCENES.get(sceneIdx).settleMs()) {
            shot(mc, SCENES.get(sceneIdx).name());
            startScene(server, sceneIdx + 1, now);
        } else if (sceneIdx >= SCENES.size() && now - endAt > 3000) {
            Init.LOGGER.info("[ScreenshotHarness] done");
            mc.stop();
        }
    }

    private static void startScene(MinecraftServer server, int idx, long now) {
        sceneIdx = idx;
        sceneStart = endAt = now;
        if (idx >= SCENES.size()) return;
        Scene sc = SCENES.get(idx);
        server.execute(sc.action());
        if (sc.client() != null) Minecraft.getInstance().execute(sc.client());
        server.execute(() -> look(server, sc.eye(), sc.target()));
    }

    private static void sampleServer(MinecraftServer server) {
        if (server.overworld().getBlockEntity(READER) instanceof BlockEntityGateReader be) SERVER_STATE = be.phase() + "/" + be.machineForTests().statusKey();
    }

    private static void shot(Minecraft mc, String name) {
        var cbe = mc.level.getBlockEntity(READER);
        Init.LOGGER.info("[ScreenshotHarness] {} clientBE={} server={}", name,
                cbe instanceof BlockEntityGateReader cb ? cb.displayPhase() + "/" + cb.displayKey() : String.valueOf(cbe), SERVER_STATE);
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[ScreenshotHarness] {}", c.getString()));
    }

    private static ServerPlayer player(MinecraftServer s) {
        return s.getPlayerList().getPlayers().get(0);
    }

    private static void look(MinecraftServer s, double[] eye, double[] to) {
        double dx = to[0] - eye[0], dy = to[1] - eye[1], dz = to[2] - eye[2];
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        ServerPlayer p = player(s);
        p.getAbilities().flying = true;
        p.getAbilities().mayfly = true;
        p.onUpdateAbilities();
        p.connection.teleport(eye[0], eye[1] - 1.62, eye[2], yaw, pitch);
    }

    private static void day(MinecraftServer s, int time) { s.overworld().setDayTime(time); }

    private static void door(MinecraftServer s, BlockPos pos, boolean open, int ticks) { BlockGateDoor.setTarget(s.overworld(), pos, open, ticks); }

    private static void tap(MinecraftServer s) {
        if (s.overworld().getBlockEntity(READER) instanceof BlockEntityGateReader be) be.tap(player(s));
    }

    private static void villager(MinecraftServer s, double x, double z, float yaw) {
        clearVillagers(s);
        var v = EntityType.VILLAGER.create(s.overworld());
        v.moveTo(x, -60, z, yaw, 0);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setSilent(true);
        v.setYHeadRot(yaw);
        s.overworld().addFreshEntity(v);
    }

    private static void clearVillagers(MinecraftServer s) {
        for (var e : s.overworld().getEntities(EntityType.VILLAGER, a -> true)) e.discard();
    }

    private static void kiosk(MinecraftServer s) {
        s.overworld().setBlockAndUpdate(new BlockPos(13, -60, 14), Blocks.PASSPORT_KIOSK.get().defaultBlockState());
    }

    private static void build(MinecraftServer s) {
        s.overworld().setDayTime(6000);
        BorderLinkData.get(s).setDefinitions(ExampleData.load().definitions());
        rebuildLane(s, true);
    }

    /** Removes and re-places the lane so every scene starts from a clean controller; optionally (re)issues the player a passport. */
    private static void rebuildLane(MinecraftServer s, boolean withPassport) {
        var level = s.overworld();
        BorderLinkData data = BorderLinkData.get(s);
        for (BlockPos pos : new BlockPos[]{ENTRY, EXIT, READER}) level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        Direction f = Direction.EAST;
        for (BlockPos pos : new BlockPos[]{ENTRY, EXIT}) {
            level.setBlockAndUpdate(pos, Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, f));
        }
        level.setBlockAndUpdate(READER, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, f).setValue(BlockGateReader.DOORS_LEFT, true));
        ((BlockEntityGateReader) level.getBlockEntity(READER)).bind("borderlink_example:borealis_to_aurelia");
        ServerPlayer p = player(s);
        p.getInventory().clearContent();
        if (withPassport) {
            var country = data.definitions().country("borderlink_example:borealis").orElseThrow();
            var r = Issuance.admin(data.passports(), country, p.getUUID(), p.getGameProfile().getName(), level.getGameTime(), UUID.randomUUID());
            p.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
        }
    }
}
