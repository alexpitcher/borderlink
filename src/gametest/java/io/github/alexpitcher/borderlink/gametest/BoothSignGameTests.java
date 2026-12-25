package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import io.github.alexpitcher.borderlink.block.BlockBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockBoothFascia;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothFascia;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.booth.BoothSettings;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Layout;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The booth sign band across neighbouring booths, and across runs longer than one sign (#261). */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class BoothSignGameTests {

    private static final int Y = LaneRig.Y;

    /** Two staffed booths side by side make one unbroken run of band: each keeps its own title, state, link and brush target. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void neighbouringBoothsKeepTheirOwnSigns(GameTestHelper h) {
        LaneRig.clearTestVolume(h);
        // two booth prefabs as close as their footprints allow; an administrator then fills the gap, making one unbroken run across both
        Spec spec = new Spec(Variant.STANDARD, Layout.LEGACY, 2, false, true);
        var columns = CheckpointPlan.pieces(spec).stream().mapToInt(p -> CheckpointPrefab.pos(BlockPos.ZERO, Direction.EAST, spec, p).getZ()).summaryStatistics();
        int lowZ = -columns.getMin(), highZ = lowZ + columns.getMax() - columns.getMin() + 1;
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= highZ + columns.getMax(); z++) h.setBlock(new BlockPos(x, Y - 1, z), net.minecraft.world.level.block.Blocks.STONE);
        List<CheckpointPrefab.Built> built = new ArrayList<>();
        List<BlockPos> band = new ArrayList<>();
        for (int z : new int[]{lowZ, highZ}) {
            var b = CheckpointPrefab.place(h.getLevel(), h.absolutePos(new BlockPos(3, Y, z)), Direction.EAST, spec, null);
            if (!b.placed() || !b.laneValid()) h.fail("booth at z=" + z + " did not build: " + b.survey().issues() + " " + b.laneProblem());
            built.add(b);
            for (var c : b.survey().cells()) if (h.getLevel().getBlockState(c.pos()).is(Blocks.BOOTH_FASCIA.get())) band.add(c.pos());
        }
        built.sort(Comparator.comparingInt(b -> b.reader().getZ()));
        band.sort(Comparator.comparingInt(BlockPos::getZ));
        if (band.size() != 10) h.fail("two bands of five: " + band);
        List<BlockPos> lowBand = List.copyOf(band.subList(0, 5)), highBand = List.copyOf(band.subList(5, 10));
        var fascia = h.getLevel().getBlockState(band.get(0));
        for (BlockPos p = lowBand.get(4).south(); p.getZ() < highBand.get(0).getZ(); p = p.south()) {
            h.getLevel().setBlockAndUpdate(p, fascia);
            band.add(p);
        }
        band.sort(Comparator.comparingInt(BlockPos::getZ));
        int n = band.size();
        if (band.get(n - 1).getZ() - band.get(0).getZ() != n - 1) h.fail("one unbroken run: " + band);
        BlockPos first = built.get(0).reader(), second = built.get(1).reader();
        desk(h, first).apply(new BoothSettings("1", "Arrivals", true, 0, 0));
        desk(h, second).apply(new BoothSettings("2", "Residents", false, 0, 0));

        h.startSequence()
                .thenWaitUntil(() -> {
                    for (BlockPos p : lowBand) if (!first.equals(fascia(h, p).linkedReader())) h.fail(p + " belongs to the first booth, links " + fascia(h, p).linkedReader());
                    for (BlockPos p : highBand) if (!second.equals(fascia(h, p).linkedReader())) h.fail(p + " belongs to the second booth, links " + fascia(h, p).linkedReader());
                    // the run reads from the passengers' left, which is its low z end for a band facing west
                    var a = fascia(h, band.get(0));
                    var leads = band.stream().map(p -> fascia(h, p)).filter(BlockEntityBoothFascia::lead).toList();
                    if (leads.size() != 2 || !a.lead() || a.span() + leads.get(1).span() != n) h.fail("two signs covering the run: " + leads.size() + " from " + a.span());
                    var b = leads.get(1);
                    if (!second.equals(b.linkedReader())) h.fail("the second sign is the second booth's");
                    if (!a.title().equals("Arrivals") || !b.title().equals("Residents")) h.fail("each booth's own title: " + a.title() + ", " + b.title());
                    if (a.state() == b.state()) h.fail("the closed booth shows a different state from the open one: " + a.state());
                })
                .thenExecute(() -> {
                    ServerPlayer admin = LaneRig.mockPlayer(h), visitor = LaneRig.mockPlayer(h);
                    var ops = h.getLevel().getServer().getPlayerList().getOps();
                    ops.add(new ServerOpListEntry(admin.getGameProfile(), 4, false));
                    try {
                        for (BlockPos cell : List.of(lowBand.get(0), lowBand.get(4), highBand.get(0), highBand.get(4))) {
                            brush(h, admin, cell);
                            var open = DashboardSessions.positionOf(admin.getUUID());
                            BlockPos want = lowBand.contains(cell) ? first : second;
                            if (open.isEmpty() || !open.get().pos().equals(want)) h.fail("the brush on " + cell + " opens " + want + ": " + open);
                            DashboardSessions.close(admin.getUUID());
                        }
                        brush(h, visitor, highBand.get(0));
                        if (DashboardSessions.isOpen(visitor.getUUID())) h.fail("a visitor's brush opens nothing");
                    } finally {
                        ops.remove(admin.getGameProfile());
                    }
                })
                .thenSucceed();
    }

    /** A run longer than one sign is several signs, so every cell is painted by one of them. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aLongRunIsSplitIntoSigns(GameTestHelper h) {
        int length = BlockEntityBoothFascia.MAX_SPAN + 3;
        BlockPos start = h.absolutePos(new BlockPos(0, Y + 20, 0));
        var state = Blocks.BOOTH_FASCIA.get().defaultBlockState().setValue(BlockBoothFascia.FACING, Direction.NORTH);
        Direction right = BlockEntityBoothFascia.right(Direction.NORTH);
        for (int i = 0; i < length; i++) h.getLevel().setBlockAndUpdate(start.relative(right, i), state);
        try {
            fascia(h, start.relative(right, length - 1)).refresh(h.getLevel(), start.relative(right, length - 1), Direction.NORTH);
            int painted = 0;
            for (int i = 0; i < length; i++) {
                var cell = fascia(h, start.relative(right, i));
                boolean lead = i % BlockEntityBoothFascia.MAX_SPAN == 0;
                if (cell.lead() != lead) h.fail("cell " + i + " lead " + cell.lead());
                if (cell.lead()) painted += cell.span();
            }
            if (painted != length) h.fail("the signs cover " + painted + " of " + length + " cells");
        } finally {
            for (int i = 0; i < length; i++) h.getLevel().removeBlock(start.relative(right, i), false);
        }
        h.succeed();
    }

    private static void brush(GameTestHelper h, ServerPlayer player, BlockPos cell) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mtr", "brush"));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        if (player.getMainHandItem().isEmpty()) h.fail("MTR's brush is not registered in this run");
        h.getLevel().getBlockState(cell).use(h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(cell), Direction.WEST, cell, false));
    }

    private static BlockEntityBoothFascia fascia(GameTestHelper h, BlockPos p) { return (BlockEntityBoothFascia) h.getLevel().getBlockEntity(p); }

    private static BlockEntityBoothDesk desk(GameTestHelper h, BlockPos reader) {
        return (BlockEntityBoothDesk) h.getLevel().getBlockEntity(BlockBoothDesk.deskPos(reader, h.getLevel().getBlockState(reader)));
    }
}
