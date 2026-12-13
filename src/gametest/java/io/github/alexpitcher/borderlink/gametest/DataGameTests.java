package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.registry.Retention;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistence and kiosk behaviour against real NBT classes (these need the remapped Minecraft jar, so they run in-game). */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class DataGameTests {

    private static void expect(GameTestHelper h, boolean ok, String msg) {
        if (!ok) h.fail(msg);
    }

    @GameTest(template = "empty")
    public static void worldDataRoundTrips(GameTestHelper h) {
        var defs = ExampleData.load().definitions();
        var passports = new PassportRegistry();
        UUID holder = UUID.randomUUID();
        var rec = passports.issue(UUID.randomUUID(), holder, "Alex", defs.country("borderlink_example:aurelia").orElseThrow(), 100).orElseThrow();
        passports.revoke(rec.id(), 200, "test");
        var log = new CrossingLog();
        var tx = UUID.randomUUID();
        log.add(new CrossingRecord(tx, rec.id(), holder, "borderlink_example:borealis_to_aurelia", "borderlink_example:borealis", "borderlink_example:aurelia", 300), Retention.UNLIMITED);

        CompoundTag saved = DataNbt.write(passports, log, defs);
        saved.putInt("schema", 2);   // a pre-ledger save: the crossing log is migrated into the ledger
        saved.remove("ledger");
        var back = DataNbt.read(saved);

        expect(h, back.problems().isEmpty(), "no problems expected: " + back.problems());
        expect(h, back.ledger().hasTransaction(tx), "the crossing must be migrated into the ledger");
        expect(h, back.definitions().countries().equals(defs.countries()), "countries differ");
        expect(h, back.definitions().checkpoints().equals(defs.checkpoints()), "checkpoints differ");
        expect(h, back.passports().get(rec.id()).orElseThrow().status() == PassportStatus.REVOKED, "revoked status must survive");
        expect(h, back.crossings().contains(tx), "crossing must survive");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void newerSchemaIsRefusedNotDropped(GameTestHelper h) {
        CompoundTag t = DataNbt.write(new PassportRegistry(), new CrossingLog(), ExampleData.load().definitions());
        t.putInt("schema", DataNbt.SCHEMA + 1);
        try {
            DataNbt.read(t);
            h.fail("a newer schema must be refused");
        } catch (DataNbt.UnsupportedSchemaException expected) {
            h.succeed();
        }
    }

    @GameTest(template = "empty")
    public static void oneDamagedRecordDoesNotLoseTheRest(GameTestHelper h) {
        var defs = ExampleData.load().definitions();
        var passports = new PassportRegistry();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(passports.issue(UUID.randomUUID(), UUID.randomUUID(), "p" + i, defs.country("borderlink_example:aurelia").orElseThrow(), 1).orElseThrow().id());
        }
        CompoundTag saved = DataNbt.write(passports, new CrossingLog(), defs);
        ListTag list = saved.getList("passports", 10);
        list.getCompound(1).remove("holder"); // damage the middle record
        saved.getList("countries", 10).getCompound(0).putString("mode", "NOT_A_MODE");
        var back = DataNbt.read(saved);
        expect(h, back.passports().size() == 2, "the two intact passports must load, got " + back.passports().size());
        expect(h, back.problems().size() == 2, "both problems must be reported: " + back.problems());
        expect(h, back.definitions().countries().size() == defs.countries().size() - 1, "the damaged country is skipped, the other kept");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void kioskIssuesOnceAndReplacementInvalidatesTheOldPassport(GameTestHelper h) {
        LaneRig rig = new LaneRig(h, Direction.EAST, 1, null);
        BlockPos kiosk = new BlockPos(1, 2, 1);
        h.setBlock(kiosk, Blocks.PASSPORT_KIOSK.get());
        ((BlockEntityPassportKiosk) h.getBlockEntity(kiosk)).bind("borderlink_example:aurelia");
        ServerPlayer p = rig.player();

        String aurelia = "borderlink_example:aurelia";
        LaneRig.kioskOp(h, p, kiosk, aurelia, "k_apply", new net.minecraft.nbt.CompoundTag());
        var held = p.getInventory().items.stream().filter(s -> ItemPassport.passportId(s).isPresent()).toList();
        expect(h, held.size() == 1, "first apply issues exactly one passport, got " + held.size());
        UUID first = ItemPassport.passportId(held.get(0)).orElseThrow();
        expect(h, rig.data.passports().get(first).orElseThrow().holderId().equals(p.getUUID()), "bound to the player's UUID");

        LaneRig.kioskOp(h, p, kiosk, aurelia, "k_apply", new net.minecraft.nbt.CompoundTag());
        long count = p.getInventory().items.stream().filter(s -> ItemPassport.passportId(s).isPresent()).count();
        expect(h, count == 1, "applying again must not hand out a duplicate, got " + count);

        net.minecraft.nbt.CompoundTag lost = new net.minecraft.nbt.CompoundTag();
        lost.putUUID("passport", first);
        LaneRig.kioskOp(h, p, kiosk, aurelia, "k_replace", lost);
        expect(h, rig.data.passports().get(first).orElseThrow().status() == PassportStatus.REPLACED, "old passport must be replaced");
        expect(h, rig.data.passports().activeFor(p.getUUID(), aurelia).isPresent(), "a new active passport exists");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unboundKioskIssuesNothing(GameTestHelper h) {
        LaneRig rig = new LaneRig(h, Direction.EAST, 1, null);
        BlockPos kiosk = new BlockPos(1, 2, 1);
        h.setBlock(kiosk, Blocks.PASSPORT_KIOSK.get());
        ServerPlayer p = rig.player();
        h.useBlock(kiosk, p);
        expect(h, p.getInventory().items.stream().noneMatch(s -> ItemPassport.passportId(s).isPresent()), "unbound kiosk must not issue");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void passportItemWithGarbageNbtIsNotADocument(GameTestHelper h) {
        var stack = new net.minecraft.world.item.ItemStack(io.github.alexpitcher.borderlink.Items.PASSPORT.get());
        expect(h, ItemPassport.passportId(stack).isEmpty(), "bare item has no id");
        stack.getOrCreateTag().putString(ItemPassport.KEY_ID, "not-a-uuid");
        expect(h, ItemPassport.passportId(stack).isEmpty(), "garbage id must be rejected, not thrown");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void savedFileRestoresEverythingAfterAProcessRestart(GameTestHelper h) throws Exception {
        var data = new io.github.alexpitcher.borderlink.persist.BorderLinkData();
        var defs = ExampleData.load().definitions();
        data.setDefinitions(defs);
        UUID holder = UUID.randomUUID();
        var rec = data.passports().issue(UUID.randomUUID(), holder, "Alex", defs.country("borderlink_example:aurelia").orElseThrow(), 5).orElseThrow();
        var tx = UUID.randomUUID();
        // the real commit path: ledger and compatibility log together (the ledger is the authority on load)
        var cleared = new io.github.alexpitcher.borderlink.core.border.BorderEvent(tx, tx, "", io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY,
                io.github.alexpitcher.borderlink.core.border.Outcome.CLEARED, "", holder, "Alex", rec.id(), rec.serial(), rec.countryId(),
                "borderlink_example:aurelia", "borderlink_example:borealis_to_aurelia", "Gate", null, "borderlink_example:borealis", "borderlink_example:aurelia", 1_700_000_000_000L, false);
        io.github.alexpitcher.borderlink.admin.BorderRecorder.commitCleared(data, new CrossingRecord(tx, rec.id(), holder, "borderlink_example:borealis_to_aurelia", "borderlink_example:borealis", "borderlink_example:aurelia", 9), Retention.UNLIMITED, cleared);

        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("borderlink-gt");
        java.io.File file = dir.resolve("borderlink.dat").toFile();
        data.save(file); // twice: the second write must leave a readable .bak of the first
        data.setDirty();
        data.save(file);
        expect(h, file.isFile() && java.nio.file.Files.exists(dir.resolve("borderlink.dat.bak")), "file and backup must exist");
        expect(h, !java.nio.file.Files.exists(dir.resolve("borderlink.dat.tmp")), "no temp file may remain");

        CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(file);
        var back = io.github.alexpitcher.borderlink.persist.BorderLinkData.load(root.getCompound("data"));
        expect(h, back.passports().get(rec.id()).isPresent(), "passport must be restored");
        expect(h, back.crossings().contains(tx), "crossing must be restored");
        expect(h, back.ledger().hasTransaction(tx), "ledger event must be restored");
        expect(h, back.definitions().countries().size() == defs.countries().size(), "definitions must be restored");
        h.succeed();
    }
}
