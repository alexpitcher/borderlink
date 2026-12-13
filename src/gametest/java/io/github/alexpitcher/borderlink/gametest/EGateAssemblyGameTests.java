package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.item.ItemEGateAssembly;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The one-item e-gate: placement geometry, validation, the lane it builds, and complete removal. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class EGateAssemblyGameTests {

    private static BlockPos clear(GameTestHelper h, BlockPos centre) {
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) for (int y = 0; y <= 4; y++) {
            BlockPos p = centre.offset(x, y, z);
            if (!h.getLevel().getBlockState(h.absolutePos(p)).isAir()) h.setBlock(p, net.minecraft.world.level.block.Blocks.AIR);
        }
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) h.setBlock(centre.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE);
        // entities left by neighbouring tests (dropped items, mobs) must not block a placement
        BlockPos abs = h.absolutePos(centre);
        h.getLevel().getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(abs).inflate(8, 4, 8), e -> !(e instanceof net.minecraft.world.entity.player.Player))
                .forEach(net.minecraft.world.entity.Entity::discard);
        return centre;
    }

    private static void placeAndRemove(GameTestHelper h, Direction facing, int width) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        String why = ItemEGateAssembly.problem(level, base, facing, width);
        if (why != null) h.fail("free area must validate: " + why);
        BlockPos reader = ItemEGateAssembly.place(level, base, facing, width);
        var be = (BlockEntityGateReader) level.getBlockEntity(reader);
        if (be == null || be.lane() == null) h.fail("the placed lane must assemble: " + (be == null ? "no reader" : be.problem()));
        if (be.lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("the placed lane is the chamber layout: " + be.lane().flow());
        if (be.lane().entryDoors().size() != width || be.lane().exitDoors().size() != width) h.fail("door lines have the configured width");
        if (!LaneSides.open(level, be.lane(), reader).isEmpty()) h.fail("the side walls must close the chamber: " + LaneSides.open(level, be.lane(), reader));
        // the footprint is occupied now: a second item on the same spot is refused
        if (ItemEGateAssembly.problem(level, base, facing, width) == null) h.fail("an occupied footprint must be refused");
        int removed = ItemEGateAssembly.remove(level, reader);
        if (removed < 2 * width + 1) h.fail("removal removes doors, reader and walls: " + removed);
        for (BlockPos p : ItemEGateAssembly.footprint(base, facing, width)) if (!level.getBlockState(p).isAir()) h.fail("footprint must be empty after removal: " + p + " " + level.getBlockState(p));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardNorth(GameTestHelper h) { placeAndRemove(h, Direction.NORTH, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardEast(GameTestHelper h) { placeAndRemove(h, Direction.EAST, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardSouth(GameTestHelper h) { placeAndRemove(h, Direction.SOUTH, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateStandardWest(GameTestHelper h) { placeAndRemove(h, Direction.WEST, 1); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateAccessibleEast(GameTestHelper h) { placeAndRemove(h, Direction.EAST, 2); }
    @GameTest(template = "empty", timeoutTicks = 100) public static void eGateAccessibleSouth(GameTestHelper h) { placeAndRemove(h, Direction.SOUTH, 2); }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void eGateRefusesBlockedOrFloorlessFootprints(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.STONE);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("a solid block in the footprint blocks placement");
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(centre.offset(2, -1, 0), net.minecraft.world.level.block.Blocks.AIR);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("a missing floor blocks placement");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void breakingAnyWallPieceRemovesTheWholeAssemblyAndDropsOneItem(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        BlockPos reader = ItemEGateAssembly.place(level, base, Direction.EAST, 1);
        BlockPos wall = null;
        for (BlockPos p : ItemEGateAssembly.footprint(base, Direction.EAST, 1)) if (level.getBlockState(p).getBlock() == Blocks.EGATE_WALL.get()) { wall = p; break; }
        if (wall == null) h.fail("the assembly must contain wall pieces");
        var state = level.getBlockState(wall);
        var player = h.makeMockSurvivalPlayer();
        var around = new net.minecraft.world.phys.AABB(base).inflate(4);
        // items dropped by neighbouring tests must not be counted: clear the area first, count only the area of this assembly
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around).forEach(net.minecraft.world.entity.Entity::discard);
        state.getBlock().playerWillDestroy(level, wall, state, player);
        for (BlockPos p : ItemEGateAssembly.footprint(base, Direction.EAST, 1)) if (!level.getBlockState(p).isAir()) h.fail("the whole assembly must be gone: " + p + " " + level.getBlockState(p));
        long drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around).stream().filter(e -> e.getItem().is(io.github.alexpitcher.borderlink.Items.EGATE_STANDARD.get())).count();
        if (drops != 1) h.fail("exactly one assembly item is returned, got " + drops);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void wallPiecesStandAtTheLaneEdgeAtFenceHeight(GameTestHelper h) {
        for (Direction f : Direction.Plane.HORIZONTAL) for (boolean left : new boolean[]{true, false}) {
            var st = Blocks.EGATE_WALL.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.FACING, f).setValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.LEFT, left);
            Direction inner = io.github.alexpitcher.borderlink.block.BlockEGateWall.inner(st);
            if (inner.getAxis() == f.getAxis()) h.fail("the inner face is lateral to the direction of travel");
            if (left && inner != f.getClockWise()) h.fail("a left wall faces the lane clockwise of travel");
            var shape = io.github.alexpitcher.borderlink.block.BlockEGateWall.shape(inner);
            if (shape.max(net.minecraft.core.Direction.Axis.Y) < 1.5) h.fail("fence height");
            double thick = inner.getAxis() == Direction.Axis.X ? shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X) : shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z);
            if (thick > 0.26) h.fail("the wall is a slim slab, not a block: " + thick);
        }
        h.succeed();
    }

    private static int count(net.minecraft.world.level.Level level, BlockPos base, Direction f, int w) {
        int n = 0;
        for (BlockPos p : ItemEGateAssembly.footprint(base, f, w)) if (!level.getBlockState(p).isAir()) n++;
        return n;
    }

    /** Two assemblies side by side (pitch 3 = adjacent lanes, each with its own walls): tearing one down never touches the other. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void tearingDownOneOfTwoAdjacentAssembliesLeavesTheOther(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos a = h.absolutePos(centre), b = a.relative(Direction.EAST.getCounterClockWise(), 3);
        BlockPos ra = ItemEGateAssembly.place(level, a, Direction.EAST, 1);
        BlockPos rb = ItemEGateAssembly.place(level, b, Direction.EAST, 1);
        int before = count(level, b, Direction.EAST, 1);
        var player = h.makeMockSurvivalPlayer();
        BlockPos piece = null;
        for (BlockPos p : ItemEGateAssembly.ownedCells(level, ra)) if (level.getBlockState(p).getBlock() == Blocks.EGATE_WALL.get()) { piece = p; break; }
        level.getBlockState(piece).getBlock().playerWillDestroy(level, piece, level.getBlockState(piece), player);
        if (count(level, a, Direction.EAST, 1) != 0) h.fail("the broken assembly is gone");
        if (count(level, b, Direction.EAST, 1) != before) h.fail("the neighbouring assembly is untouched");
        if (ItemEGateAssembly.ownedCells(level, rb) == null) h.fail("the neighbour is still an intact assembly");
        h.succeed();
    }

    private static final Direction F = Direction.EAST;

    /** Three lanes at the minimum pitch (2): a shared one-block divider between neighbours. Returns the readers, leftmost lane first. */
    private static BlockPos[] bank(GameTestHelper h, BlockPos centre, int[] widthsAndOrder) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        BlockPos[] readers = new BlockPos[3];
        // lanes grow to the right of the first one: base, base + cw*2, base + cw*4 (pitch = width + 1 = 2 for the standard lane)
        for (int i = 0; i < 3; i++) {
            BlockPos b = base.relative(F.getClockWise(), 2 * i);
            String why = ItemEGateAssembly.problem(level, b, F, 1);
            if (why != null) h.fail("lane " + i + " must be placeable next to its neighbour: " + why);
            readers[i] = ItemEGateAssembly.place(level, b, F, 1);
        }
        return readers;
    }

    private static void requireLane(GameTestHelper h, BlockPos reader, String what) {
        var level = h.getLevel();
        if (ItemEGateAssembly.ownedCells(level, reader) == null) h.fail(what + " must be an intact assembly");
        var be = (io.github.alexpitcher.borderlink.block.BlockEntityGateReader) level.getBlockEntity(reader);
        if (be == null || be.lane() == null) h.fail(what + " must assemble as a lane: " + (be == null ? "no reader" : be.problem()));
        if (!LaneSides.open(level, be.lane(), reader).isEmpty()) h.fail(what + " must stay sealed: " + LaneSides.open(level, be.lane(), reader));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lanesAtPitchTwoShareADividerAndStayIndependentLanes(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 5));
        var level = h.getLevel();
        BlockPos[] r = bank(h, centre, null);
        for (int i = 0; i < 3; i++) requireLane(h, r[i], "lane " + i);
        // the column between lane 0 and lane 1: its three wall rows are dividers, the reader row is lane 0's shared console
        for (int i = 0; i < 2; i++) {
            for (int a = 0; a < 3; a++) {
                BlockPos p = r[i].relative(F, a - 3);
                var st = level.getBlockState(p);
                if (!(st.getBlock() instanceof io.github.alexpitcher.borderlink.block.BlockEGateWall) || !st.getValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.PART).divider())
                    h.fail("lane " + i + "'s right column row " + a + " is a shared divider, got " + st);
            }
            if (!level.getBlockState(r[i]).getValue(BlockGateReader.SHARED)) h.fail("a console with a lane beside it is shared");
        }
        if (level.getBlockState(r[2]).getValue(BlockGateReader.SHARED)) h.fail("the outer console has nothing beside it");
        // the shared column is exactly one block wide: no gap between neighbouring lanes
        if (r[0].distSqr(r[1]) != 4) h.fail("neighbouring consoles are two blocks apart");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void removingTheMiddleLaneHandsItsColumnsBackToTheNeighbours(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 5));
        var level = h.getLevel();
        BlockPos[] r = bank(h, centre, null);
        if (ItemEGateAssembly.remove(level, r[1]) == 0) h.fail("the middle assembly is intact and removable");
        if (level.getBlockState(r[1]).getBlock() instanceof BlockGateReader) h.fail("the middle console is gone (its cell is now the right lane's exit wall piece)");
        requireLane(h, r[0], "the left lane");
        requireLane(h, r[2], "the right lane");
        if (level.getBlockState(r[0]).getValue(BlockGateReader.SHARED)) h.fail("the left console is no longer shared");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void breakingAnOuterLaneOrADividerNeverDamagesAnotherLane(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 5));
        var level = h.getLevel();
        BlockPos[] r = bank(h, centre, null);
        var player = h.makeMockSurvivalPlayer();
        // break a divider between lanes 1 and 2: it belongs to lane 1's scanner side, so lane 1 goes and lanes 0 and 2 stay whole
        BlockPos divider = r[1].relative(F, -2);
        level.getBlockState(divider).getBlock().playerWillDestroy(level, divider, level.getBlockState(divider), player);
        if (ItemEGateAssembly.ownedCells(level, r[1]) != null) h.fail("the lane that owns the broken divider is gone");
        requireLane(h, r[0], "lane 0");
        requireLane(h, r[2], "lane 2");
        // breaking lane 0's console (shared with lane 1's absence now: converted) must not touch lane 2
        level.getBlockState(r[0]).getBlock().playerWillDestroy(level, r[0], level.getBlockState(r[0]), player);
        requireLane(h, r[2], "lane 2");
        h.succeed();
    }

    /** A modified or incomplete assembly is not torn down as a unit: only the block that was broken goes. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aModifiedOrIncompleteAssemblyIsNeverTornDown(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        BlockPos reader = ItemEGateAssembly.place(level, base, Direction.EAST, 1);
        var owned = ItemEGateAssembly.ownedCells(level, reader);
        if (owned == null) h.fail("fresh assembly is owned");
        BlockPos wall = null;
        for (BlockPos p : owned) if (level.getBlockState(p).getBlock() == Blocks.EGATE_WALL.get()) { wall = p; break; }
        BlockPos other = null;
        for (BlockPos p : owned) if (!p.equals(wall) && !p.equals(reader) && level.getBlockState(p).getBlock() == Blocks.EGATE_WALL.get()) { other = p; break; }
        level.setBlock(other, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);   // someone replaced one piece
        if (ItemEGateAssembly.ownedCells(level, reader) != null) h.fail("a replaced piece makes the assembly not ours");
        if (ItemEGateAssembly.remove(level, reader) != 0) h.fail("removal of a modified assembly is refused");
        int before = count(level, base, Direction.EAST, 1);
        level.getBlockState(wall).getBlock().playerWillDestroy(level, wall, level.getBlockState(wall), h.makeMockSurvivalPlayer());
        if (count(level, base, Direction.EAST, 1) != before) h.fail("breaking a piece of a modified assembly changes nothing else");
        // a lane built by hand from the same kinds of blocks is no assembly either
        h.succeed();
    }

    /** A mirrored or rotated copy turns the wall with the lane: a wall on the lane's left is on its right after a mirror. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void mirroredAndRotatedWallsFollowTheLane(GameTestHelper h) {
        var st = Blocks.EGATE_WALL.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.FACING, Direction.EAST)
                .setValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.LEFT, true);
        var m = st.mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT);
        if (m.getValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.LEFT)) h.fail("mirror flips LEFT");
        var r = st.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        if (r.getValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.FACING) != Direction.SOUTH || !r.getValue(io.github.alexpitcher.borderlink.block.BlockEGateWall.LEFT)) h.fail("rotation turns FACING only");
        h.succeed();
    }

    /** Placement never replaces plants/fluids or lands on someone: only air footprints are accepted. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void placementIsNonDestructive(GameTestHelper h) {
        BlockPos centre = clear(h, new BlockPos(8, LaneRig.Y, 8));
        var level = h.getLevel();
        BlockPos base = h.absolutePos(centre);
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.POPPY);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("a flower in the footprint is not silently replaced");
        h.setBlock(centre.offset(1, 0, 0), net.minecraft.world.level.block.Blocks.AIR);
        var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        pig.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5);
        level.addFreshEntity(pig);
        if (ItemEGateAssembly.problem(level, base, Direction.EAST, 1) == null) h.fail("an entity in the footprint refuses placement");
        pig.discard();
        h.succeed();
    }
}
