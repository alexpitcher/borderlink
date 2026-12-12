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

import java.util.UUID;

/**
 * DEV ONLY (gametest source set, never shipped). When started with {@code -Dborderlink.screenshots=true} it opens a
 * flat world on the integrated server, builds a lane, drives a passenger through it and saves screenshots to
 * {@code run/screenshots}. Used to produce visual evidence from the real client renderer.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class ScreenshotHarness {

    private static final boolean ON = Boolean.getBoolean("borderlink.screenshots");
    private static int tick, joinedAt = -1, step;
    private static boolean worldRequested;
    private static final BlockPos DOOR = new BlockPos(10, -60, 10);

    private ScreenshotHarness() {}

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

        if (t == 120) server.execute(() -> build(server));
        if (t == 200) { place(server, 6.5, 10.5, -90, 4); }
        if (t == 260) shot(mc, "01_idle_french_first");
        if (t == 280) server.execute(() -> tap(server));
        if (t == 330) shot(mc, "02_entry_open_please_enter");
        if (t == 340) server.execute(() -> place(server, 11.5, 10.5, -90, 4));
        if (t == 440) shot(mc, "03_in_chamber_exit_open");
        if (t == 450) server.execute(() -> place(server, 8.0, 7.0, -35, 22));   // overview from the lane's right
        if (t == 520) shot(mc, "04_overview");
        if (t == 530) server.execute(() -> place(server, 6.5, 12.0, -125, 14));   // reader close-up
        if (t == 580) shot(mc, "05_reader_closeup");
        if (t == 600) { Init.LOGGER.info("[ScreenshotHarness] done"); mc.stop(); }
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[ScreenshotHarness] {}", c.getString()));
    }

    private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
        return s.getPlayerList().getPlayers().get(0);
    }

    private static void place(net.minecraft.server.MinecraftServer s, double x, double z, float yaw, float pitch) {
        s.execute(() -> {
            ServerPlayer p = player(s);
            p.getAbilities().flying = true;
            p.getAbilities().mayfly = true;
            p.onUpdateAbilities();
            p.connection.teleport(x, -60.0 + (pitch > 15 ? 3.0 : 0.0), z, yaw, pitch);
        });
    }

    private static void build(net.minecraft.server.MinecraftServer s) {
        var level = s.overworld();
        level.setDayTime(6000);
        BorderLinkData data = BorderLinkData.get(s);
        data.setDefinitions(ExampleData.load().definitions());
        Direction f = Direction.EAST;
        for (int x : new int[]{10, 13}) {
            level.setBlockAndUpdate(new BlockPos(x, -60, 10), Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, f));
        }
        BlockPos reader = new BlockPos(10, -60, 11);
        level.setBlockAndUpdate(reader, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, f).setValue(BlockGateReader.DOORS_LEFT, true));
        ((BlockEntityGateReader) level.getBlockEntity(reader)).bind("borderlink_example:borealis_to_aurelia");
        ServerPlayer p = player(s);
        var country = data.definitions().country("borderlink_example:borealis").orElseThrow();
        var r = Issuance.admin(data.passports(), country, p.getUUID(), p.getGameProfile().getName(), level.getGameTime(), UUID.randomUUID());
        p.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
    }

    private static void tap(net.minecraft.server.MinecraftServer s) {
        var be = (BlockEntityGateReader) s.overworld().getBlockEntity(new BlockPos(10, -60, 11));
        be.tap(player(s));
    }
}
