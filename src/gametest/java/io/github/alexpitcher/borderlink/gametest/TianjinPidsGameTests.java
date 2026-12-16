package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The click guard for Tianjin Metro's PIDS (#211). Needs Tianjin Metro and its Filters API on the GameTest runtime, which are opt-in:
 * {@code ./gradlew runGameTestServer -Ptianjin}. Without them the test passes trivially (there is no such block to click).
 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class TianjinPidsGameTests {

    private static BlockState tianjinPids(Direction facing) {
        Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("tjmetro", "pids_tianjin"));
        if (b == null || b == net.minecraft.world.level.block.Blocks.AIR) return null;
        BlockState s = b.defaultBlockState();
        for (Property<?> p : s.getProperties()) {
            if (p.getName().equals("facing") && p instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dp) s = s.setValue(dp, facing);
        }
        return s;
    }

    /** A server player with a working (embedded) connection, which the click path needs to send its updates. */
    private static ServerPlayer player(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        ServerPlayer sp = new ServerPlayer(server, level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TianjinClicker"));
        var conn = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(conn);
        sp.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(server, conn, sp);
        sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1)));
        sp.moveTo(at.x, at.y, at.z);
        level.addNewPlayer(sp);
        return sp;
    }

    private static InteractionResult click(ServerPlayer p, BlockPos abs) {
        return p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
    }

    @GameTest(template = "empty", batch = "tianjinPids", timeoutTicks = 80)
    public static void aClickOnATianjinPidsWithoutItsDataBlockIsIgnoredInsteadOfCrashing(GameTestHelper h) {
        BlockState south = tianjinPids(Direction.SOUTH);
        if (south == null) { h.succeed(); return; }   // Tianjin Metro is not on this runtime
        BlockPos rel = new BlockPos(2, 2, 2);
        BlockPos abs = h.absolutePos(rel);
        // Facing south keeps its data in the neighbouring block; with only this half placed, that neighbour is empty.
        h.setBlock(rel, south);
        ServerPlayer player = player(h);

        boolean reproduced = false;
        try {
            h.getLevel().getBlockState(abs).use(h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
        } catch (NullPointerException expected) {
            reproduced = true;
        }
        if (!reproduced) { h.fail("The unguarded Tianjin handler no longer fails on a missing data block, so this test no longer proves the guard"); return; }

        InteractionResult result = click(player, abs);   // goes through the Forge event the guard listens to
        if (result != InteractionResult.FAIL) h.fail("The click was not cancelled by the guard: " + result);
        else { player.discard(); h.succeed(); }
    }

    @GameTest(template = "empty", batch = "tianjinPids", timeoutTicks = 80)
    public static void aClickOnATianjinPidsThatHasItsDataBlockIsLeftAlone(GameTestHelper h) {
        BlockState north = tianjinPids(Direction.NORTH);
        if (north == null) { h.succeed(); return; }
        BlockPos rel = new BlockPos(2, 2, 2);
        h.setBlock(rel, north);   // facing north stores its data in itself, and placing it creates the entity
        ServerPlayer player = player(h);
        if (h.getBlockEntity(rel) == null) { h.fail("Placing the PIDS did not create its block entity"); return; }
        InteractionResult result = click(player, h.absolutePos(rel));
        if (result == InteractionResult.FAIL) h.fail("The guard cancelled a click on a PIDS that has its data block");
        else { player.discard(); h.succeed(); }
    }
}
