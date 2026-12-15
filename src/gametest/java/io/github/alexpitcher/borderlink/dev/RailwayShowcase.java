package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.ClientData;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.packet.PacketUpdateData;

/**
 * DEV ONLY (gametest source set, never shipped): a British platform built from the borderlink-railway pack's MTR Decoration
 * Objects (issue #85), in a real client with the pinned MTR.
 *
 * <pre>
 *   ./gradlew runClient -Prailway    -> run/screenshots/railway_*.png, and "[Railway] object ..." lines in run/logs/latest.log
 * </pre>
 *
 * Enable the {@code borderlink-railway} pack in run/options.txt first (see docs/guides/railway-equipment.md). The scene: a raised
 * platform with MTR's UK platform edge beside a real MTR track, five canopy sections, two benches facing the track and a help point.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class RailwayShowcase {
    private static final boolean ON = Boolean.getBoolean("borderlink.railway");
    private static final int Y = -60;          // platform walking level, the flat world's surface; the rail runs one block lower
    private static final String[] OBJECTS = {"borderlink_platform_canopy", "borderlink_platform_bench", "borderlink_help_point",
            "borderlink_ohle_mast", "borderlink_sector_a"};

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }
    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;

    private RailwayShowcase() {}

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(new ResourceLocation(id)).defaultBlockState();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState st, String prop, String value) {
        Property p = st.getBlock().getStateDefinition().getProperty(prop);
        return p == null ? st : st.setValue(p, (Comparable) p.getValue(value).orElseThrow());
    }

    private static void set(ServerLevel level, int x, int y, int z, BlockState st) {
        level.setBlock(new BlockPos(x, y, z), st, 2 | 16);
    }

    /** MTR 4.0.5's Decoration Object block ({@code mtrsteamloco:eye_candy}) showing one object; model +x is to the right of {@code facing}. */
    private static void deco(ServerLevel level, int x, int y, int z, String facing, String id) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState st = with(block("mtrsteamloco:eye_candy"), "facing", facing);
        level.setBlockAndUpdate(pos, st);
        var be = level.getBlockEntity(pos);
        if (be == null) { Init.LOGGER.error("[Railway] no block entity at {}", pos); return; }
        try {
            be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                    .invoke(be, id, 0F, 0F, 0F, 0F, 0F, 0F, false);
        } catch (ReflectiveOperationException e) {
            Init.LOGGER.error("[Railway] decoration " + id + " failed", e);
        }
        be.setChanged();
        level.sendBlockUpdated(pos, st, st, 3);
    }

    private static void scene(MinecraftServer s, ServerLevel level) {
        BlockState deck = block("minecraft:smooth_stone"), base = block("minecraft:stone_bricks"), gravel = block("minecraft:gravel"),
                wall = block("minecraft:bricks"), air = block("minecraft:air"), edge = with(with(block("mtr:platform_uk_1"), "facing", "south"), "door_type", "none");
        for (int x = -24; x <= 24; x++) {
            for (int z = -5; z <= 1; z++) set(level, x, Y - 2, z, base);
            for (int z = -5; z <= 0; z++) set(level, x, Y - 1, z, deck);
            set(level, x, Y - 1, 1, edge);                                  // platform edge, track side to the south (+z)
            for (int z = 2; z <= 6; z++) { set(level, x, Y - 2, z, gravel); set(level, x, Y - 1, z, air); }   // track bed below the deck
            for (int y = Y - 1; y <= Y + 3; y++) set(level, x, y, -6, wall);    // station building wall behind the platform
        }
        // track centre on z = 3, 1.5 blocks from the platform face; MTR keeps a rail only while both node blocks exist
        for (int x : new int[] {-24, 24}) level.setBlockAndUpdate(new BlockPos(x, Y - 1, 3), with(with(block("mtr:rail"), "facing", "true"), "is_connected", "true"));
        ObjectArrayList<String> style = new ObjectArrayList<>();
        style.add("default_3d");
        UpdateDataRequest request = new UpdateDataRequest(new ClientData());
        request.addRail(Rail.newPlatformRail(new Position(-24, Y - 1, 3), Angle.E, new Position(24, Y - 1, 3), Angle.W, Rail.Shape.QUADRATIC, 0, style, TransportMode.TRAIN));
        org.mtr.mod.Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(s), new org.mtr.mapping.holder.World(level), request,
                (UpdateDataResponse response) -> PacketUpdateData.sendDirectlyToClientDepotUpdate(new ServerWorld(level), response), UpdateDataResponse.class);

        // canopy: facing east puts its edge (+x) over the track (+z); 4-block sections join end to end
        for (int x = -10; x <= 10; x += 4) deco(level, x, Y, -1, "east", "borderlink_platform_canopy");
        // benches face the track: facing west turns the seat's front (-x) to +z
        deco(level, -4, Y, -2, "west", "borderlink_platform_bench");
        deco(level, 4, Y, -2, "west", "borderlink_platform_bench");
        // help point face to the track (model z along world z)
        deco(level, 0, Y, -2, "north", "borderlink_help_point");
        // context: a sector sign under a block beyond the canopy, and an OHLE mast on the far side of the track
        set(level, 16, Y + 3, -1, block("minecraft:smooth_stone_slab"));
        deco(level, 16, Y + 2, -1, "east", "borderlink_sector_a");
        deco(level, 8, Y - 1, 6, "west", "borderlink_ohle_mast");
    }

    // ------------------------------------------------------------------------------------------ steps

    static {
        server((mc, s) -> {
            ServerLevel level = s.overworld();
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
            level.setDayTime(5000);
            scene(s, level);
            Init.LOGGER.info("[Railway] scene built");
        });
        step((mc, s, ms) -> {
            for (String id : OBJECTS) {
                boolean[] found = {false};
                CustomResourceLoader.getObjectById(id, o -> {
                    found[0] = true;
                    Init.LOGGER.info("[Railway] object {} loaded by MTR: name='{}'", id, o.getName());
                });
                if (!found[0]) Init.LOGGER.error("[Railway] object {} NOT loaded by MTR", id);
            }
            Init.LOGGER.info("[Railway] MTR objects total={}", CustomResourceLoader.getObjects().size());
            return true;
        });
        view("railway_overview", 9.5, Y + 4.5, 9.5, 0.5, Y + 1.5, -2.0);
        view("railway_along_platform", -14.5, Y + 1.62, 0.2, 4.0, Y + 1.8, -0.8);
        view("railway_track_side", 1.5, Y + 0.8, 5.5, 1.5, Y + 1.6, -2.0);
        view("railway_furniture", 3.0, Y + 1.62, 1.2, 0.5, Y + 0.8, -1.5);
        view("railway_canopy_underside", -1.5, Y + 1.62, -4.5, 0.0, Y + 3.3, 2.0);
        step((mc, s, ms) -> { mc.stop(); return true; });
    }

    /** Teleports the player to the eye position looking at the target, waits for chunks and models, then saves a screenshot. */
    private static void view(String name, double ex, double ey, double ez, double tx, double ty, double tz) {
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        server((mc, s) -> {
            var pl = s.getPlayerList().getPlayers().get(0);
            pl.getAbilities().flying = true;
            pl.onUpdateAbilities();
            pl.connection.teleport(ex, ey - 1.62, ez, yaw, pitch);
        });
        step((mc, s, ms) -> ms > 6000);
        step((mc, s, ms) -> {
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[Railway] {}", c.getString()));
            return true;
        });
        step((mc, s, ms) -> ms > 800);
    }

    private static void step(Step st) { STEPS.add(st); }

    private static void server(java.util.function.BiConsumer<Minecraft, MinecraftServer> a) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) { done[0] = true; s.execute(() -> a.accept(mc, s)); }
            return ms > 300;
        });
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_railway",
                        new LevelSettings("bl_railway", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(85L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 160) return;
        mc.options.hideGui = true;
        long now = System.currentTimeMillis();
        if (step < 0) { step = 0; stepStart = now; }
        if (step >= STEPS.size()) return;
        if (STEPS.get(step).run(mc, mc.getSingleplayerServer(), now - stepStart)) { step++; stepStart = now; }
    }
}
