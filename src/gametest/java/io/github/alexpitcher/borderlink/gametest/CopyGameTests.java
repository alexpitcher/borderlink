package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * What a copy of BorderLink equipment (structure paste, /clone, schematics) may and may not carry (#10): the copy gets its own identity, and a
 * binding to a country that a hand set on the original is kept only where the copy stands in the same country as the original. A copy put
 * in another country (or outside any) comes up unbound and out of service, so a builder cannot make a country's gate or kiosk work somewhere
 * else just by copying it.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class CopyGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static Rect area(GameTestHelper h, int x1, int z1, int x2, int z2) {
        BlockPos a = h.absolutePos(new BlockPos(x1, LaneRig.Y, z1)), b = h.absolutePos(new BlockPos(x2, LaneRig.Y, z2));
        return Rect.ofCorners(a.getX(), a.getZ(), b.getX(), b.getZ());
    }

    private static void regions(GameTestHelper h, LaneRig lane, Edit... edits) {
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(), List.of(edits), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
    }

    /** Copy the lane's blocks with the template machinery /clone and schematics use, turned a quarter, into the free corner of the test volume. */
    private static BlockEntityGateReader pasteLane(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos lo = h.absolutePos(new BlockPos(LaneRig.CX - 2, LaneRig.Y, LaneRig.CZ - 3)), hi = h.absolutePos(new BlockPos(LaneRig.CX + 1, LaneRig.Y + 3, LaneRig.CZ + 3));
        var tpl = new StructureTemplate();
        tpl.fillFromWorld(level, lo, hi.subtract(lo).offset(1, 1, 1), false, null);
        BlockPos target = h.absolutePos(new BlockPos(8, LaneRig.Y, 7));
        for (int x = 2; x <= 8; x++) for (int z = 7; z <= 10; z++) for (int y = 0; y <= 3; y++) level.setBlock(h.absolutePos(new BlockPos(x, LaneRig.Y + y, z)), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        tpl.placeInWorld(level, target, target, new StructurePlaceSettings().setRotation(net.minecraft.world.level.block.Rotation.CLOCKWISE_90), level.getRandom(), 2);
        for (BlockPos q : BlockPos.betweenClosed(h.absolutePos(new BlockPos(2, LaneRig.Y, 7)), h.absolutePos(new BlockPos(8, LaneRig.Y + 1, 10)))) {
            if (level.getBlockState(q).getBlock() instanceof BlockGateReader && level.getBlockEntity(q) instanceof BlockEntityGateReader r) return r;
        }
        h.fail("the pasted structure has no reader");
        return null;
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aHandBoundGateCopiedIntoAnotherCountryComesUpUnbound(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        regions(h, lane, new Edit.Add(AUR, TerritoryGameTests.dim(h), area(h, 0, 0, 10, 6)), new Edit.Add(BOR, TerritoryGameTests.dim(h), area(h, 0, 7, 10, 10)));
        BlockEntityGateReader[] c = new BlockEntityGateReader[1];
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("the original is not registered yet"); })
                .thenExecute(() -> c[0] = pasteLane(h))
                .thenIdle(25)
                .thenExecute(() -> {
                    BlockEntityGateReader copy = c[0];
                    if (copy.equipmentId() == null || copy.equipmentId().equals(lane.reader().equipmentId())) h.fail("a copied gate gets its own identity");
                    if (!copy.checkpointId().isEmpty()) h.fail("a hand binding must not follow a copy into another country: " + copy.checkpointId());
                    if (!BOR_TO_AUR.equals(lane.reader().checkpointId())) h.fail("the original keeps its hand binding, got '" + lane.reader().checkpointId() + "'");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aHandBoundGateCopiedWithinTheSameCountryKeepsItsBinding(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        regions(h, lane, new Edit.Add(AUR, TerritoryGameTests.dim(h), area(h, 0, 0, 10, 10)));
        BlockEntityGateReader[] c = new BlockEntityGateReader[1];
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("the original is not registered yet"); })
                .thenExecute(() -> c[0] = pasteLane(h))
                .thenIdle(25)
                .thenExecute(() -> {
                    BlockEntityGateReader copy = c[0];
                    if (copy.equipmentId() == null || copy.equipmentId().equals(lane.reader().equipmentId())) h.fail("a copied gate gets its own identity");
                    if (!BOR_TO_AUR.equals(copy.checkpointId())) h.fail("a copy in the same country keeps the hand binding (a second lane next to the first), got '" + copy.checkpointId() + "'");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAutoBoundGateCopiedOutsideTheBorderDoesNotKeepTheOriginalsCheckpoint(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        regions(h, lane, new Edit.Add(AUR, TerritoryGameTests.dim(h), area(h, 0, 0, 4, 6)), new Edit.Add(BOR, TerritoryGameTests.dim(h), area(h, 5, 0, 10, 6)));
        BlockEntityGateReader[] copy = new BlockEntityGateReader[1];
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().checkpointId().isEmpty()) h.fail("the original is not bound yet"); })
                .thenExecute(() -> copy[0] = pasteLane(h))
                .thenIdle(25)
                .thenExecute(() -> {
                    if (copy[0].equipmentId() == null || copy[0].equipmentId().equals(lane.reader().equipmentId())) h.fail("a copied gate gets its own identity");
                    if (copy[0].checkpointId().equals(lane.reader().checkpointId())) h.fail("the copy must not stay bound to the original's checkpoint");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aHandBoundKioskCopiedIntoAnotherCountryIssuesForNobody(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        BlockPos origRel = new BlockPos(2, LaneRig.Y, 2), copyRel = new BlockPos(2, LaneRig.Y, 9), sameRel = new BlockPos(3, LaneRig.Y, 3);
        regions(h, lane, new Edit.Add(AUR, TerritoryGameTests.dim(h), area(h, 0, 0, 10, 6)));
        h.setBlock(origRel, Blocks.PASSPORT_KIOSK.get());
        h.setBlock(copyRel, Blocks.PASSPORT_KIOSK.get());
        h.setBlock(sameRel, Blocks.PASSPORT_KIOSK.get());
        h.startSequence()
                .thenExecute(() -> {
                    var orig = (BlockEntityPassportKiosk) h.getBlockEntity(origRel);
                    orig.bind(BOR);
                    orig.effectiveCountryId(h.getLevel());   // registers it
                    var saved = orig.saveWithoutMetadata();
                    ((BlockEntityPassportKiosk) h.getBlockEntity(copyRel)).load(saved);
                    ((BlockEntityPassportKiosk) h.getBlockEntity(sameRel)).load(saved);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    var far = (BlockEntityPassportKiosk) h.getBlockEntity(copyRel);
                    String effective = far.effectiveCountryId(h.getLevel());
                    if (!far.countryId().isEmpty() || !effective.isEmpty()) h.fail("a hand-bound kiosk copied outside its country must not issue for it: bound='" + far.countryId() + "' effective='" + effective + "'");
                    var near = (BlockEntityPassportKiosk) h.getBlockEntity(sameRel);
                    near.effectiveCountryId(h.getLevel());   // registers it
                    if (!BOR.equals(near.countryId())) h.fail("a copy standing where the original stands keeps its hand binding, got '" + near.countryId() + "'");
                    if (near.equipmentId() == null || near.equipmentId().equals(((BlockEntityPassportKiosk) h.getBlockEntity(origRel)).equipmentId())) h.fail("a copied kiosk gets its own identity");
                })
                .thenSucceed();
    }
}
