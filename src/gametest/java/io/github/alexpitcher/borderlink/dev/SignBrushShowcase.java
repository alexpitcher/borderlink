package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * DEV ONLY (#81). Drives MTR 4.0.5's own sign-selection screen with BorderLink's sign pack enabled, the way a player does:
 * right-click a real MTR sign block holding MTR's brush (client game mode -> server {@code onUse} -> MTR's own open-screen packet -> the client opens
 * {@code RailwaySignScreen}), pick a slot, page to a BorderLink sign in the screen's own list, click it, close the screen (MTR's own
 * update packet), then check what the server-side block entity holds and look at the placed board.
 *
 * <p>Needs the {@code borderlink-mtr-signs} resource pack selected in {@code run/options.txt}. Run
 * {@code ./gradlew runClient -Psignbrush} on a fresh {@code run/saves/bl_signbrush_showcase}. Output: {@code run/screenshots/signbrush_*.png}.
 * Nobody presses keys; mouse clicks are delivered to the screen's own widgets. MTR only opens the screen for a player holding its brush item
 * ({@code IBlock.checkHoldingBrush}), and the click must hit the board's front or back.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class SignBrushShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.signbrush");
    private static final String WORLD = "bl_signbrush_showcase";
    private static final BlockPos SIGN = new BlockPos(0, -60, 0);
    /** One per slot of a six-cell board: territories, an arrow, a flag-bearing one and exit. */
    private static final String[] WANTED = {
            "borderlink_passport_control_fr", "borderlink_passport_control_right_uk", "borderlink_border_control_de",
            "borderlink_eu_passports_fr", "borderlink_exit_de", "borderlink_arrival_passport_control_uk"};

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;
    private static volatile String serverBoard = "";

    private SignBrushShowcase() {}

    // ------------------------------------------------------------------ plumbing

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; Init.LOGGER.warn("[SignBrush] check threw", e); }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[SignBrush] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(30);
        act("shot " + name, () -> { var mc = mc(); Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[SignBrush] {}", c.getString())); });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static void onServer(Runnable r) { server().execute(r); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }

    // ------------------------------------------------------------------ the real screen

    private static boolean screenOpen() { return mc().screen != null && mc().screen.getClass().getName().endsWith("RailwaySignScreen"); }

    private static Object field(String name) {
        try {
            Field f = mc().screen.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(mc().screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("RailwaySignScreen has no field " + name, e);
        }
    }

    private static int intField(String name) { return (Integer) field(name); }

    @SuppressWarnings("unchecked")
    private static List<String> allSignIds() { return (List<String>) field("allSignIds"); }

    private static void click(Object widget) {
        AbstractWidget w = (AbstractWidget) widget;
        double x = w.getX() + w.getWidth() / 2.0, y = w.getY() + w.getHeight() / 2.0;
        mc().screen.mouseClicked(x, y, 0);
        mc().screen.mouseReleased(x, y, 0);
    }

    private static Object[] widgets(String name) { return (Object[]) field(name); }

    /** Pick {@code want} for board slot {@code slot} using only the screen's own buttons. */
    private static void pick(int slot, String want, boolean shotOfGrid) {
        act("slot " + slot + ": open the slot", () -> click(widgets("buttonsEdit")[slot]));
        // The screen skips some leading entries, so a page number cannot be computed from the list index. Page towards the target by
        // looking at which selection buttons are visible, and give the render pass (which refreshes visibility) time after each click.
        int[] cooldown = {10};
        until("slot " + slot + ": " + want + " is on the visible page", 400, () -> {
            if (cooldown[0] > 0) { cooldown[0]--; return false; }
            int idx = allSignIds().indexOf(want);
            if (idx < 0) return true;   // reported by the check below
            Object[] cells = widgets("buttonsSelection");
            int min = Integer.MAX_VALUE, max = -1;
            for (int i = 0; i < cells.length; i++) if (((AbstractWidget) cells[i]).visible) { min = Math.min(min, i); max = Math.max(max, i); }
            if (max < 0) return false;
            if (idx >= min && idx <= max) return true;
            click(idx > max ? field("buttonNextPage") : field("buttonPrevPage"));
            cooldown[0] = 12;
            return false;
        });
        if (shotOfGrid) shot("signbrush_03_borderlink_signs_in_the_list");
        act("slot " + slot + ": click " + want, () -> {
            int idx = allSignIds().indexOf(want);
            if (idx >= 0) click(widgets("buttonsSelection")[idx]);
        });
        pause(5);
        check("slot " + slot + " holds " + want + " on the screen", () -> {
            Object[] ids = (Object[]) field("signIds");
            return want.equals(ids[slot]);
        });
    }

    // ------------------------------------------------------------------ scenario

    private static Block mtr(String path) { return ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mtr", path)); }

    private static void scenario() {
        act("no tutorial toast", () -> { mc().options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; mc().getTutorial().stop(); });
        act("daylight, put an MTR sign board in front of the player", () -> onServer(() -> {
            var level = server().overworld();
            level.setDayTime(6000);
            Block block = mtr("railway_sign_6_even");
            BlockState state = block.defaultBlockState();
            for (var p : state.getProperties()) if (p instanceof DirectionProperty dp && dp.getName().equals("facing") && dp.getPossibleValues().contains(Direction.NORTH)) state = state.setValue(dp, Direction.NORTH);
            level.setBlockAndUpdate(SIGN, state);
            player().connection.teleport(SIGN.getX() + 0.5, -60, SIGN.getZ() + 3.5, 180f, 5f);
            // MTR only opens the sign screen for a player holding its brush (IBlock.checkHoldingBrush)
            player().getInventory().setItem(0, new net.minecraft.world.item.ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("mtr", "brush"))));
            player().getInventory().selected = 0;
        }));
        until("the client holds the brush", 200, () -> mc().player != null && !mc().player.getMainHandItem().isEmpty());
        until("the client has the sign block entity", 200, () -> mc().level != null && mc().level.getBlockEntity(SIGN) != null);
        check("BorderLink's signs are in MTR's list (the resource pack is enabled)", () -> {
            var ids = org.mtr.mod.client.CustomResourceLoader.getSortedSignIds();
            for (String w : WANTED) if (!ids.contains(w)) { Init.LOGGER.info("[SignBrush] missing {}", w); return false; }
            return true;
        });
        shot("signbrush_01_empty_board");
        act("right-click the sign block (the real use path)", () -> {
            var hit = new BlockHitResult(Vec3.atCenterOf(SIGN).add(0, 0, 0.45), Direction.SOUTH, SIGN, false);
            mc().gameMode.useItemOn(mc().player, InteractionHand.MAIN_HAND, hit);
        });
        until("MTR's sign screen opens", 200, SignBrushShowcase::screenOpen);
        shot("signbrush_02_screen_open");
        for (int i = 0; i < WANTED.length; i++) pick(i, WANTED[i], i == 0);
        shot("signbrush_04_all_six_chosen");
        act("close the screen (sends MTR's update packet)", () -> mc().screen.onClose());
        until("the screen is closed", 60, () -> mc().screen == null);
        pause(30);
        act("read the board on the server thread", () -> onServer(() -> {
            // Level.getBlockEntity returns null off the server thread, so this cannot be done from the client tick
            var be = server().overworld().getBlockEntity(SIGN);
            if (be == null) { serverBoard = "no block entity"; return; }
            try {
                serverBoard = java.util.Arrays.toString((String[]) be.getClass().getMethod("getSignIds").invoke(be));
            } catch (ReflectiveOperationException ex) {
                serverBoard = "cannot read " + be.getClass().getName() + ": " + ex;
            }
        }));
        pause(10);
        check("the server-side board holds exactly the six BorderLink signs", () -> {
            Init.LOGGER.info("[SignBrush] server board: {}", serverBoard);
            return serverBoard.equals(java.util.Arrays.toString(WANTED));
        });
        act("look at the finished board", () -> onServer(() -> player().connection.teleport(SIGN.getX() + 1.5, -60, SIGN.getZ() + 4.5, 180f, 22f)));
        pause(20);
        shot("signbrush_05_placed_board");
        act("closer", () -> onServer(() -> player().connection.teleport(SIGN.getX() + 1.5, -60, SIGN.getZ() + 2.6, 180f, 32f)));
        shot("signbrush_06_placed_board_close");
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
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) { started = true; scenario(); Init.LOGGER.info("[SignBrush] starts with {} steps", STEPS.size()); }
        if (index >= STEPS.size()) {
            finished = true;
            Init.LOGGER.info("[SignBrush] finished: {} passed, {} failed", passes, fails);
            return;
        }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[SignBrush] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; Init.LOGGER.info("[SignBrush] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }
}
