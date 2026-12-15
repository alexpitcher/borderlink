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
        ServerPlayer a = rig.player(), b = LaneRig.mockPlayer(h);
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

    private static long receiptsOf(ServerPlayer p, java.util.UUID event) {
        return p.getInventory().items.stream().filter(s -> io.github.alexpitcher.borderlink.item.ItemReceipt.eventId(s).filter(event::equals).isPresent())
                .mapToInt(ItemStack::getCount).sum();
    }

    /** #137: a holder prints a paper receipt of their own crossing once; another player cannot print it; the item is cosmetic. */
    @GameTest(template = "empty")
    public static void aBorderReceiptIsPrintedOnceForTheHoldersOwnCrossingOnly(GameTestHelper h) {
        LaneRig rig = kiosk(h, AUREL);
        ServerPlayer a = rig.player(), b = LaneRig.mockPlayer(h);
        LaneRig.kioskOp(h, a, KIOSK, AUREL, "k_apply", new CompoundTag());
        LaneRig.kioskOp(h, b, KIOSK, AUREL, "k_apply", new CompoundTag());
        ItemStack pa = passportOf(a).orElse(null), pb = passportOf(b).orElse(null);
        expect(h, pa != null && pb != null, "the passports were not issued");
        PassengerSessions.close(a.getUUID());
        PassengerSessions.close(b.getUUID());
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(h.getLevel().getServer());
        var rec = data.passports().get(ItemPassport.passportId(pa).orElseThrow()).orElseThrow();
        java.util.UUID tx = java.util.UUID.randomUUID();
        long now = System.currentTimeMillis();
        var ev = new io.github.alexpitcher.borderlink.core.border.BorderEvent(tx, java.util.UUID.randomUUID(), "", io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY,
                io.github.alexpitcher.borderlink.core.border.Outcome.CLEARED, "", a.getUUID(), a.getGameProfile().getName(), rec.id(), rec.serial(), rec.countryId(), AUREL,
                "cp:test", "Test Central", null, BOREAL, AUREL, now, false);
        data.ledger().add(ev, io.github.alexpitcher.borderlink.core.border.BorderLedger.Retention.UNLIMITED, now);
        CompoundTag args = new CompoundTag();
        args.putUUID("passport", rec.id());
        args.putUUID("event", ev.id());
        PassengerSessions.openBook(a, pa);
        PassengerSessions.handle(a, "print_receipt", args);
        expect(h, receiptsOf(a, ev.id()) == 1, "the holder did not get exactly one receipt, got " + receiptsOf(a, ev.id()));
        // printing the same crossing again while carrying it gives nothing more (one event, one receipt)
        PassengerSessions.handle(a, "print_receipt", args);
        expect(h, receiptsOf(a, ev.id()) == 1, "printing twice gave a second receipt");
        // B holds a passport of their own and asks for A's event: refused, nothing handed over
        CompoundTag stolen = new CompoundTag();
        stolen.putUUID("passport", ItemPassport.passportId(pb).orElseThrow());
        stolen.putUUID("event", ev.id());
        PassengerSessions.openBook(b, pb);
        PassengerSessions.handle(b, "print_receipt", stolen);
        expect(h, receiptsOf(b, ev.id()) == 0, "another player was handed a receipt for someone else's crossing");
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
