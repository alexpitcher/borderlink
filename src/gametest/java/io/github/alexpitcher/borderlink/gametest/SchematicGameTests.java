package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Layout;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Copy-and-paste of a built lane, run through Minecraft's own {@link StructureTemplate} (the mechanism vanilla structure blocks use and the
 * one WorldEdit and Create schematics ultimately feed: block states plus block-entity NBT, optionally rotated or mirrored). It proves what the
 * <em>mod</em> does with pasted block entities. It does not run WorldEdit or Create themselves, which are not part of this test setup.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class SchematicGameTests {

    private static final int T = 300;
    private static final int Y = LaneRig.Y;

    private static List<BlockEntityGateReader> readers(GameTestHelper h) {
        List<BlockEntityGateReader> out = new ArrayList<>();
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 10; z++) {
            if (h.getBlockState(new BlockPos(x, Y, z)).getBlock() instanceof BlockGateReader && h.getBlockEntity(new BlockPos(x, Y, z)) instanceof BlockEntityGateReader r) out.add(r);
        }
        return out;
    }

    /** Build a lane at the left of the volume, copy it, paste it at the right with the given rotation and mirror, then judge both. */
    private static void pasteCase(GameTestHelper h, Variant variant, Layout layout, Rotation rot, Mirror mirror) {
        TerminalRig t = new TerminalRig(h);
        Spec spec = new Spec(variant, layout, 2, false);
        var built = CheckpointPrefab.place(h.getLevel(), h.absolutePos(new BlockPos(2, Y, 2)), Direction.SOUTH, spec, null);
        if (!built.placed()) { h.fail("prefab refused: " + built.survey().issues()); return; }
        var original = (BlockEntityGateReader) h.getLevel().getBlockEntity(built.reader());
        java.util.UUID originalId = original.equipmentId();
        if (originalId == null) { h.fail("the original has no identity"); return; }

        ScopeGameTests.govern(h, t, "borderlink_example:borealis");
        var cfg = io.github.alexpitcher.borderlink.admin.TerritoryService.configureGate(t.data, TerritoryGameTests.ADMIN, originalId,
                io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL, "borderlink_example:aurelia", "", io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, 1L);
        if (!cfg.ok()) { h.fail("could not configure the original: " + cfg.failure()); return; }
        h.startSequence().thenIdle(10).thenExecute(() -> {
        if (original.checkpointId().isEmpty() || !original.autoBound()) { h.fail("the original did not get a generated checkpoint: '" + original.checkpointId() + "'"); return; }
        BlockPos lo = h.absolutePos(new BlockPos(0, Y, 1)), hi = h.absolutePos(new BlockPos(5, Y + 4, 6));
        Vec3i size = new Vec3i(hi.getX() - lo.getX() + 1, hi.getY() - lo.getY() + 1, hi.getZ() - lo.getZ() + 1);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(h.getLevel(), lo, size, false, net.minecraft.world.level.block.Blocks.STRUCTURE_VOID);
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rot).setMirror(mirror).setIgnoreEntities(true);
        BlockPos at = h.absolutePos(new BlockPos(6, Y, 6));
        var box = template.getBoundingBox(settings, at);
        BlockPos pos = at.offset(h.absolutePos(new BlockPos(6, Y, 6)).getX() - box.minX(), 0, h.absolutePos(new BlockPos(6, Y, 6)).getZ() - box.minZ());
        // the pasted lane must stay clear of the original: it lands in x 6.., z 6..
        template.placeInWorld(h.getLevel(), pos, pos, settings, h.getLevel().getRandom(), 2);
        }).thenIdle(15).thenExecute(() -> {
            List<BlockEntityGateReader> all = readers(h);
            if (all.size() != 2) { h.fail("expected the original and one pasted reader, found " + all.size()); return; }
            BlockEntityGateReader copy = all.get(0) == h.getLevel().getBlockEntity(built.reader()) ? all.get(1) : all.get(0);
            String what = variant + "/" + layout + " " + rot + " " + mirror;
            if (!copy.checkpointId().isEmpty() && copy.checkpointId().equals(original.checkpointId())) h.fail(what + ": the pasted gate kept the original's generated checkpoint " + copy.checkpointId());
            if (copy.equipmentId() == null || copy.equipmentId().equals(originalId)) h.fail(what + ": the pasted reader shares the original's identity");
            if (original.equipmentId() == null || !original.equipmentId().equals(originalId)) h.fail(what + ": the original lost its identity");
            if (original.lane() == null) h.fail(what + ": pasting broke the original lane: " + original.problem());
            if (copy.lane() == null) h.fail(what + ": the pasted lane is not valid: " + copy.problem());
            if (copy.lane() != null) {
                for (BlockPos d : copy.lane().entryDoors()) owner(h, d, copy, what);
                for (BlockPos d : copy.lane().exitDoors()) owner(h, d, copy, what);
                if (!LaneSides.open(h.getLevel(), copy.lane(), copy.getBlockPos()).isEmpty()) h.fail(what + ": the pasted lane has open sides");
            }
            if (original.lane() != null) {
                for (BlockPos d : original.lane().entryDoors()) owner(h, d, original, what + " (original)");
                for (BlockPos d : original.lane().exitDoors()) owner(h, d, original, what + " (original)");
            }
            var reg = t.data.territory().equipment();
            if (reg.get(copy.equipmentId()).isEmpty() || reg.get(originalId).isEmpty()) h.fail(what + ": both lanes should be registered");
            if (reg.get(copy.equipmentId()).isPresent() && !reg.get(copy.equipmentId()).get().setting().equals(io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE)) h.fail(what + ": a pasted gate inherited its original's settings");
        }).thenSucceed();
    }

    private static void owner(GameTestHelper h, BlockPos door, BlockEntityGateReader reader, String what) {
        if (!(h.getLevel().getBlockEntity(door) instanceof BlockEntityGateDoor d) || !reader.equipmentId().equals(d.owner())) {
            h.fail(what + ": door " + door.toShortString() + " is not owned by its own reader");
        }
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPlainPasteIsAFreshIndependentLane(GameTestHelper h) { pasteCase(h, Variant.STANDARD, Layout.CHAMBER, Rotation.NONE, Mirror.NONE); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRotatedPasteStillWorks(GameTestHelper h) { pasteCase(h, Variant.STANDARD, Layout.CHAMBER, Rotation.CLOCKWISE_90, Mirror.NONE); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aMirroredAccessiblePasteStillWorks(GameTestHelper h) { pasteCase(h, Variant.ACCESSIBLE, Layout.CHAMBER, Rotation.NONE, Mirror.LEFT_RIGHT); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLegacyLayoutRotatedAndMirroredPasteStillWorks(GameTestHelper h) { pasteCase(h, Variant.ACCESSIBLE, Layout.LEGACY, Rotation.CLOCKWISE_180, Mirror.FRONT_BACK); }
}
