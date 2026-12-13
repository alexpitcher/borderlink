package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.LaneInspector;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Layout;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What the checkpoint inspector reports for a healthy lane, a broken one, a stray door and a door two readers could operate. Runs the real server code on a real level. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class InspectorGameTests {

    private static final int T = 300;
    private static final int Y = LaneRig.Y;

    private static Set<String> keys(List<Component> lines) {
        Set<String> out = new HashSet<>();
        for (Component c : lines) {
            if (c.getContents() instanceof TranslatableContents tc) out.add(tc.getKey());
            for (Object a : c.getContents() instanceof TranslatableContents tc ? tc.getArgs() : new Object[0]) {
                if (a instanceof Component ac && ac.getContents() instanceof TranslatableContents atc) out.add(atc.getKey());
            }
        }
        return out;
    }

    private static CheckpointPrefab.Built lane(GameTestHelper h, BlockPos anchor, Spec spec) {
        var b = CheckpointPrefab.place(h.getLevel(), h.absolutePos(anchor), Direction.SOUTH, spec, null);
        if (!b.placed()) h.fail("prefab refused: " + b.survey().issues());
        return b;
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aHealthyLaneIsReportedWorkingWithNothingToFix(GameTestHelper h) {
        new TerminalRig(h);
        var b = lane(h, new BlockPos(5, Y, 3), Spec.DEFAULT);
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        var report = LaneInspector.report(h.getLevel(), reader, "reader", b.reader());
        var k = keys(report);
        if (!k.contains("borderlink.inspect.status.ok")) h.fail("a healthy lane is not reported working: " + k);
        if (k.contains("borderlink.inspect.problem")) h.fail("a healthy lane reports a problem: " + k);
        if (!k.contains("borderlink.inspect.layout.chamber")) h.fail("layout missing: " + k);
        if (!k.contains("borderlink.inspect.sides.closed")) h.fail("a prefab's side walls should be closed: " + k);
        if (!k.contains("borderlink.inspect.display.some")) h.fail("the prefab's indicator is not counted: " + k);
        if (k.stream().filter(x -> x.startsWith("borderlink.inspect.door.")).count() != 1 || !k.contains("borderlink.inspect.door.mine")) h.fail("every door should be this lane's own: " + k);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aMissingDoorIsNamedWithARepair(GameTestHelper h) {
        new TerminalRig(h);
        var b = lane(h, new BlockPos(5, Y, 3), Spec.DEFAULT);
        // remove the far (exit) door: anchor z=3, depth 2 -> exit line at z=6
        h.setBlock(new BlockPos(5, Y, 6), Blocks.AIR);
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        var k = keys(LaneInspector.report(h.getLevel(), reader, "reader", b.reader()));
        if (!k.contains("borderlink.inspect.status.broken")) h.fail("a lane with a missing door is not reported broken: " + k);
        if (!k.contains("borderlink.inspect.advice.no_door") && !k.contains("borderlink.inspect.advice.no_far_door")) h.fail("no repair for the missing door: " + k);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anObstructedChamberIsNamedWithARepair(GameTestHelper h) {
        new TerminalRig(h);
        var b = lane(h, new BlockPos(5, Y, 3), Spec.DEFAULT);
        h.setBlock(new BlockPos(5, Y, 4), Blocks.STONE);
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        var k = keys(LaneInspector.report(h.getLevel(), reader, "reader", b.reader()));
        if (!k.contains("borderlink.inspect.advice.obstructed")) h.fail("no repair for the obstruction: " + k);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDoorWithNoReaderIsAnOrphanAndOpenSidesAreSaid(GameTestHelper h) {
        new TerminalRig(h);
        h.setBlock(new BlockPos(9, Y, 9), TerminalRig.door(Direction.SOUTH));
        var t = LaneInspector.resolve(h.getLevel(), h.absolutePos(new BlockPos(9, Y, 9)));
        if (!(t instanceof LaneInspector.Orphan)) h.fail("a lone door should be an orphan, got " + t);
        var b = lane(h, new BlockPos(5, Y, 3), new Spec(Variant.STANDARD, Layout.CHAMBER, 2, false).withDepth(1));
        // knock out one side panel: the report must say the sides are open and which cell
        h.setBlock(new BlockPos(6, Y, 3), Blocks.AIR);
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        var k = keys(LaneInspector.report(h.getLevel(), reader, "reader", b.reader()));
        if (!k.contains("borderlink.inspect.sides.open")) h.fail("an open side is not reported: " + k);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDoorFindsItsOwnReaderFromAnyOfItsParts(GameTestHelper h) {
        new TerminalRig(h);
        var b = lane(h, new BlockPos(5, Y, 3), new Spec(Variant.ACCESSIBLE, Layout.CHAMBER, 2, false));
        var reader = (BlockEntityGateReader) h.getLevel().getBlockEntity(b.reader());
        for (var d : reader.lane().allBlocks().stream().filter(p -> reader.lane().entryDoors().contains(p) || reader.lane().exitDoors().contains(p)).toList()) {
            var t = LaneInspector.resolve(h.getLevel(), d);
            if (!(t instanceof LaneInspector.Found f) || f.reader() != reader) h.fail("door " + d.toShortString() + " did not resolve to its reader: " + t);
        }
        for (var c : b.survey().cells()) {
            var kind = c.piece().kind();
            if (kind == io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind.PARTITION || kind == io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind.DISPLAY) {
                if (!c.ok()) continue;
                var t = LaneInspector.resolve(h.getLevel(), c.pos());
                if (!(t instanceof LaneInspector.Found f) || f.reader() != reader) h.fail(kind + " at " + c.pos().toShortString() + " did not resolve to its lane: " + t);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anUnprivilegedPlayerMayNotInspect(GameTestHelper h) {
        new TerminalRig(h);
        var b = lane(h, new BlockPos(5, Y, 3), Spec.DEFAULT);
        var p = LaneRig.mockPlayer(h);
        if (LaneInspector.mayInspect(p, b.reader())) h.fail("a player with no administrative role may inspect a lane");
        h.succeed();
    }
}
