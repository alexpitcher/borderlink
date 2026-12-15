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
 * DEV ONLY (gametest source set, never shipped): places BorderLink sign objects (resourcepacks/borderlink-sign-objects) as MTR Decoration Objects in a
 * real client with the pinned MTR and takes screenshots of placement, orientation, both faces of double-sided signs and modular seams.
 *
 * <pre>
 *   ./gradlew runClient -Psignobjects    -> run/screenshots/signobjects_*.png, "[SignObjects] object ..." lines in run/logs/latest.log
 * </pre>
 * Copy resourcepacks/borderlink-sign-objects to run/resourcepacks, select it in run/options.txt and delete run/saves/bl_signobjects first.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class SignObjectsShowcase {
    private static final boolean ON = Boolean.getBoolean("borderlink.signobjects");
    private static final int Y = -60;          // platform walking level, the flat world's surface; the rail runs one block lower
    private static final String P = "borderlink_sign_";
    private static final String[] OBJECTS = {P + "fr_gantry08_departures_right", P + "gb_gantry06_exit_left", P + "ru_gantry10_passports_ahead", P + "de_wall4x2_welcome",
            P + "be_wall2x1_border", P + "lu_wall6x3_welcome", P + "fr_blade_exit_upright", P + "ru_blade_platforms_rotated", P + "at_row_passports_left", P + "at_row_departures_right",
            P + "at_row_arrivals_ahead", P + "at_row_exit_down", P + "at_tile_passports", P + "at_tile_exit"};

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }
    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;

    private SignObjectsShowcase() {}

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

    private static void deco(ServerLevel level, int x, int y, int z, String facing, String id) { deco(level, x, y, z, facing, id, 0F, 0F, 0F, 0F, 0F, 0F); }

    /** MTR's Decoration Object block ({@code mtrsteamloco:eye_candy}) with translation (blocks) and rotation (degrees) as in its screen. */
    private static void deco(ServerLevel level, int x, int y, int z, String facing, String id, float tx, float ty, float tz, float rx, float ry, float rz) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState st = with(block("mtrsteamloco:eye_candy"), "facing", facing);
        level.setBlockAndUpdate(pos, st);
        var be = level.getBlockEntity(pos);
        if (be == null) { Init.LOGGER.error("[SignObjects] no block entity at {}", pos); return; }
        try {
            be.getClass().getMethod("setData", String.class, float.class, float.class, float.class, float.class, float.class, float.class, boolean.class)
                    .invoke(be, id, tx, ty, tz, rx, ry, rz, true);
        } catch (ReflectiveOperationException e) {
            Init.LOGGER.error("[SignObjects] decoration " + id + " failed", e);
        }
        be.setChanged();
        level.sendBlockUpdated(pos, st, st, 3);
    }

    /** An MTR railway sign board at y = Y + 1 facing north (readable from the south) with the given entries. */
    private static void board(ServerLevel level, int x, String block, String[] ids) {
        BlockPos pos = new BlockPos(x, Y + 1, 3);
        BlockState st = with(block("mtr:" + block), "facing", "north");
        level.setBlockAndUpdate(pos, st);
        var be = level.getBlockEntity(pos);
        if (be == null) { Init.LOGGER.error("[SignObjects] no sign block entity at {}", pos); return; }
        try {
            be.getClass().getMethod("setData", org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet.class, String[].class).invoke(be, new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet(), ids);
        } catch (ReflectiveOperationException e) { Init.LOGGER.error("[SignObjects] board failed", e); }
        be.setChanged();
        level.sendBlockUpdated(pos, st, st, 3);
        Init.LOGGER.info("[SignObjects] board at {} {}: {}", pos, block, String.join(",", ids));
    }

    private static void scene(MinecraftServer s, ServerLevel level) {
        BlockState floor = block("minecraft:smooth_stone"), wall = block("minecraft:stone_bricks"), beam = block("minecraft:smooth_stone");
        for (int x = -40; x <= 40; x++) for (int z = -14; z <= 14; z++) set(level, x, Y - 1, z, floor);
        // a stone-brick wall along z = -7 for the flush panels and modular signs, a ceiling beam along z = 0 for the suspended ones
        for (int x = -40; x <= 40; x++) { for (int y = Y; y <= Y + 7; y++) set(level, x, y, -7, wall); set(level, x, Y + 4, 0, beam); }
        // suspended, double-faced: block at Y+2 so the sign hangs from Y+2..Y+3 and the rods (0.7 long) reach the beam bottom at Y+4 with a +0.3 lift
        deco(level, -24, Y + 2, 0, "north", P + "fr_gantry06_exit_right", 0F, 0.3F, 0F, 0F, 0F, 0F);
        deco(level, -8, Y + 2, 0, "north", P + "gb_gantry08_departures_left", 0F, 0.3F, 0F, 0F, 0F, 0F);
        deco(level, 12, Y + 2, 0, "north", P + "de_gantry10_passports_ahead", 0F, 0.3F, 0F, 0F, 0F, 0F);
        // the same sign set at a different height and turned 90 degrees (mounting flexibility through the object's own translate / rotate fields)
        deco(level, 32, Y + 1, 0, "north", P + "ru_gantry06_arrivals_right", 0F, 1.3F, 0F, 0F, 90F, 0F);
        // flush wall panels (block next to the wall, shifted 0.47 back)
        deco(level, -20, Y + 1, -6, "north", P + "de_wall4x2_welcome", 0F, 0F, -0.47F, 0F, 0F, 0F);
        deco(level, -14, Y + 1, -6, "north", P + "be_wall2x1_border", 0F, 0F, -0.47F, 0F, 0F, 0F);
        deco(level, -9, Y + 1, -6, "north", P + "lu_wall6x3_welcome", 0F, 0F, -0.47F, 0F, 0F, 0F);
        // modular directory: four rows stacked, a tile row beside them, all butted
        String[] rows = {"passports_left", "departures_right", "arrivals_ahead", "exit_down"};
        for (int i = 0; i < rows.length; i++) deco(level, 4, Y + 4 - i, -6, "north", P + "at_row_" + rows[i], 0.5F, 0F, -0.47F, 0F, 0F, 0F);
        String[] tiles = {"passports", "exit", "departures", "arrivals"};
        for (int i = 0; i < tiles.length; i++) deco(level, 7 + i, Y + 1, -6, "north", P + "at_tile_" + tiles[i], 0F, 0F, -0.47F, 0F, 0F, 0F);
        // vertical blades standing on the floor, double-faced
        deco(level, 20, Y, 3, "north", P + "fr_blade_exit_upright");
        deco(level, 22, Y, 3, "north", P + "fr_blade_exit_rotated");
        deco(level, 24, Y, 3, "north", P + "ru_blade_platforms_upright");
        deco(level, 26, Y, 3, "north", P + "de_blade_tickets_rotated");
        // MTR's own railway sign boards with the new pictogram-only entries (compact = small flag, 75 %; square = full 0.5 block cell) and a text entry
        String[] cells = {"passport_control", "exit_right", "platform_access", "international_departures", "scan_passport", "exit_left"};
        board(level, -30, "railway_sign_6_even", java.util.Arrays.stream(cells).map(c -> "borderlink_" + c + "_compact").toArray(String[]::new));
        board(level, -34, "railway_sign_6_even", java.util.Arrays.stream(cells).map(c -> "borderlink_" + c + "_square").toArray(String[]::new));
        board(level, -38, "railway_sign_6_even", new String[] {"borderlink_passport_control_right_fr", "", "", "", "", ""});
        // directional variants on one sign family
        deco(level, 16, Y + 2, 0, "north", P + "fr_gantry06_exit_left", 0F, 0.3F, 0F, 0F, 0F, 0F);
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
            Init.LOGGER.info("[SignObjects] scene built");
        });
        step((mc, s, ms) -> {
            for (String id : OBJECTS) {
                boolean[] found = {false};
                CustomResourceLoader.getObjectById(id, o -> {
                    found[0] = true;
                    Init.LOGGER.info("[SignObjects] object {} loaded by MTR: name='{}'", id, o.getName());
                });
                if (!found[0]) Init.LOGGER.error("[SignObjects] object {} NOT loaded by MTR", id);
            }
            Init.LOGGER.info("[SignObjects] MTR objects total={}", CustomResourceLoader.getObjects().size());
            long mine = CustomResourceLoader.getObjects().stream().filter(o -> o.getId().startsWith(P)).count();
            Init.LOGGER.info("[SignObjects] borderlink sign objects loaded by MTR: {}", mine);
            return true;
        });
        view("signobjects_gantry_fr06_front", -24.0, Y + 2.0, 8.0, -24.0, Y + 2.5, 0.0);
        view("signobjects_gantry_fr06_back", -24.0, Y + 2.0, -6.0, -24.0, Y + 2.5, 0.0);
        view("signobjects_gantry_gb08_front", -8.0, Y + 2.0, 9.0, -8.0, Y + 2.5, 0.0);
        view("signobjects_gantry_gb08_back", -8.0, Y + 2.0, -5.0, -8.0, Y + 2.5, 0.0);
        view("signobjects_gantry_de10_front", 12.0, Y + 2.0, 12.0, 12.0, Y + 2.5, 0.0);
        view("signobjects_gantry_exit_left_right", 16.0, Y + 2.0, 8.0, 16.0, Y + 2.5, 0.0);
        view("signobjects_gantry_rotated_ru", 28.0, Y + 2.0, 6.0, 32.0, Y + 2.0, 0.0);
        view("signobjects_wall_panels", -14.5, Y + 2.0, 0.0, -14.5, Y + 2.0, -6.0);
        view("signobjects_wall_panels_wide", -14.5, Y + 3.0, 7.0, -14.5, Y + 2.0, -6.0);
        view("signobjects_modular_rows", 6.5, Y + 3.0, 4.0, 6.5, Y + 2.5, -6.0);
        view("signobjects_modular_close", 5.0, Y + 3.0, -1.5, 5.0, Y + 3.0, -6.0);
        view("signobjects_blades", 23.0, Y + 1.8, 9.0, 23.0, Y + 1.2, 3.0);
        view("signobjects_blades_back", 23.0, Y + 1.8, -3.0, 23.0, Y + 1.2, 3.0);
        view("signobjects_mtr_boards_compact", -30.0, Y + 1.7, 6.0, -30.0, Y + 1.6, 3.0);
        view("signobjects_mtr_boards_square", -34.0, Y + 1.7, 6.0, -34.0, Y + 1.6, 3.0);
        view("signobjects_mtr_boards_text", -38.0, Y + 1.7, 6.0, -38.0, Y + 1.6, 3.0);
        // MTR's own Decoration Object screen and its object list (how a player finds the signs)
        step((mc, s, ms) -> {
            try {
                var pos = new BlockPos(-24, Y + 2, 0);
                var be = mc.level.getBlockEntity(pos);
                var scr = new org.mtr.mod.screen.EyeCandyScreen(new org.mtr.mapping.holder.BlockPos(pos), (org.mtr.mod.block.BlockEyeCandy.BlockEntity) be);
                mc.setScreen((net.minecraft.client.gui.screens.Screen) scr);
            } catch (Throwable t) { Init.LOGGER.error("[SignObjects] cannot open the Decoration Object screen", t); }
            return true;
        });
        step((mc, s, ms) -> ms > 3000);
        step((mc, s, ms) -> { Screenshot.grab(mc.gameDirectory, "signobjects_gui_object_screen.png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[SignObjects] {}", c.getString())); return true; });
        step((mc, s, ms) -> ms > 800);
        step((mc, s, ms) -> {
            try {
                var f = mc.screen.getClass().getDeclaredField("buttonSelectModel"); f.setAccessible(true);
                var w = (net.minecraft.client.gui.components.AbstractWidget) f.get(mc.screen);
                double x = w.getX() + w.getWidth() / 2.0, y = w.getY() + w.getHeight() / 2.0;
                mc.screen.mouseClicked(x, y, 0); mc.screen.mouseReleased(x, y, 0);
            } catch (Throwable t) { Init.LOGGER.error("[SignObjects] cannot press Select model", t); }
            return true;
        });
        step((mc, s, ms) -> ms > 3000);
        step((mc, s, ms) -> { Screenshot.grab(mc.gameDirectory, "signobjects_gui_object_list.png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[SignObjects] {}", c.getString())); return true; });
        step((mc, s, ms) -> ms > 800);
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
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[SignObjects] {}", c.getString()));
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
                mc.createWorldOpenFlows().createFreshLevel("bl_signobjects",
                        new LevelSettings("bl_signobjects", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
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
