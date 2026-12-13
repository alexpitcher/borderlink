package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.PassengerSessions;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** The passenger surface at the server: kiosk sessions, holder isolation between two players, and sessions that must end. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class PassengerGameTests {

    private static final String AUREL = "borderlink_example:aurelia", BOREAL = "borderlink_example:borealis";
    private static final BlockPos KIOSK = new BlockPos(1, 2, 1);

    private static void expect(GameTestHelper h, boolean ok, String msg) { if (!ok) h.fail(msg); }

    private static LaneRig kiosk(GameTestHelper h, String country) {
        LaneRig rig = new LaneRig(h, Direction.EAST, 1, null);
        h.setBlock(KIOSK, Blocks.PASSPORT_KIOSK.get());
        ((BlockEntityPassportKiosk) h.getBlockEntity(KIOSK)).bind(country);
        PassengerSessions.clear();
        return rig;
    }

    private static Optional<ItemStack> passportOf(ServerPlayer p) {
        return p.getInventory().items.stream().filter(s -> ItemPassport.passportId(s).isPresent()).findFirst();
    }

    @GameTest(template = "empty")
    public static void twoPlayersCannotReadOrUseEachOthersPassport(GameTestHelper h) {
        LaneRig rig = kiosk(h, AUREL);
        ServerPlayer a = rig.player(), b = h.makeMockServerPlayerInLevel();
        LaneRig.kioskOp(h, a, KIOSK, AUREL, "k_apply", new CompoundTag());
        ItemStack mine = passportOf(a).orElse(null);
        expect(h, mine != null, "player A was not issued a passport");
        PassengerSessions.close(a.getUUID());
        // B holds a copy of A's item (dropped, traded, duplicated): the booklet must not open for B, and must for A
        ItemStack copy = mine.copy();
        PassengerSessions.openBook(b, copy);
        expect(h, !PassengerSessions.isOpen(b.getUUID()), "a copied passport opened a booklet for another player");
        PassengerSessions.openBook(a, mine);
        expect(h, PassengerSessions.isOpen(a.getUUID()), "the holder's own booklet did not open");
        // a booklet session cannot drive the kiosk, and B cannot ride A's session
        PassengerSessions.handle(b, "k_apply", new CompoundTag());
        expect(h, passportOf(b).isEmpty(), "player B was issued a passport through someone else's session");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aKioskSessionEndsWhenTheBlockIsGoneOrThePassengerWalksAway(GameTestHelper h) {
        LaneRig rig = kiosk(h, AUREL);
        ServerPlayer p = rig.player();
        BlockPos abs = h.absolutePos(KIOSK);
        p.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 1.5);
        PassengerSessions.openKiosk(p, abs, AUREL);
        expect(h, PassengerSessions.isOpen(p.getUUID()), "session did not open");
        p.setPos(abs.getX() + 40.5, abs.getY(), abs.getZ() + 1.5);
        PassengerSessions.handle(p, "k_apply", new CompoundTag());
        expect(h, !PassengerSessions.isOpen(p.getUUID()) && passportOf(p).isEmpty(), "walking away must end the session and issue nothing");
        p.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 1.5);
        PassengerSessions.openKiosk(p, abs, AUREL);
        h.setBlock(KIOSK, net.minecraft.world.level.block.Blocks.AIR);
        PassengerSessions.handle(p, "k_apply", new CompoundTag());
        expect(h, !PassengerSessions.isOpen(p.getUUID()) && passportOf(p).isEmpty(), "a removed kiosk must end the session and issue nothing");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aSpectatorAtAKioskIsRefused(GameTestHelper h) {
        LaneRig rig = kiosk(h, AUREL);
        ServerPlayer p = rig.player();
        BlockPos abs = h.absolutePos(KIOSK);
        p.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 1.5);
        PassengerSessions.openKiosk(p, abs, AUREL);
        p.setGameMode(GameType.SPECTATOR);
        PassengerSessions.handle(p, "k_apply", new CompoundTag());
        expect(h, passportOf(p).isEmpty() && !PassengerSessions.isOpen(p.getUUID()), "a spectator was served");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aKioskThatChangesCountryWhileOpenAppliesNothingToTheNewCountry(GameTestHelper h) {
        LaneRig rig = kiosk(h, AUREL);
        ServerPlayer p = rig.player();
        BlockPos abs = h.absolutePos(KIOSK);
        p.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 1.5);
        PassengerSessions.openKiosk(p, abs, AUREL);
        ((BlockEntityPassportKiosk) h.getBlockEntity(KIOSK)).bind(BOREAL);   // another country takes the kiosk while the screen is open
        PassengerSessions.handle(p, "k_apply", new CompoundTag());
        expect(h, passportOf(p).isEmpty(), "a stale session applied against the kiosk's new country");
        h.succeed();
    }
}
