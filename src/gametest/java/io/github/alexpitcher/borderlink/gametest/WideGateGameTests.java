package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.DoorPart;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.gametest.LaneRig.DoorKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The connected-housing wide gate (issue #9): one contiguous opening with no pier, real server-side collision, lanes that
 * drive the same controller as the standard gate, in every facing, next to standard lanes, with refusal, emergency, remote
 * closure, structure copy/rotation and a controller restart.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class WideGateGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_to_borealis";
    private static final int T = 900;

    // ------------------------------------------------------------------------------------------------ geometry helpers

    /** Centre of the door line's two cells (lateral midpoint), at the leaf line, feet height. Absolute. */
    private static Vec3 seam(LaneRig lane, int a) {
        Vec3 c0 = lane.feet(a, 0), c1 = lane.feet(a, 1);
        return new Vec3((c0.x + c1.x) / 2, c0.y, (c0.z + c1.z) / 2);
    }

    /** An axis-aligned box {@code lateral} wide, 0.3 deep along travel, 1.8 tall, centred on {@code centre} (feet) — a person-sized probe. */
    private static AABB probe(Direction facing, Vec3 centre, double lateral) {
        boolean alongX = facing.getAxis() == Direction.Axis.X;
        double hx = alongX ? 0.15 : lateral / 2, hz = alongX ? lateral / 2 : 0.15;
        return new AABB(centre.x - hx, centre.y + 0.01, centre.z - hz, centre.x + hx, centre.y + 1.8, centre.z + hz);
    }

    private static void setPhase(LaneRig lane, int a, DoorPhase phase) {
        for (int l = 0; l < lane.width; l++) {
            BlockPos p = lane.rel(a, l);
            lane.h.setBlock(p, lane.h.getBlockState(p).setValue(BlockGateDoor.PHASE, phase));
        }
    }

    /** Door cells only (no reader), so the phase is exactly what the test sets and nothing reconciles it. */
    private static LaneRig doorsOnly(GameTestHelper h, Direction f, DoorKind kind) {
        LaneRig lane = new LaneRig(h, f, 2, null, kind);
        h.setBlock(lane.readerRel, net.minecraft.world.level.block.Blocks.AIR);
        return lane;
    }

    private static void openingIsContiguous(GameTestHelper h, Direction f) {
        LaneRig wide = doorsOnly(h, f, DoorKind.WIDE);
        var level = h.getLevel();
        Vec3 c = seam(wide, -2);
        setPhase(wide, -2, DoorPhase.CLOSED);
        if (level.noCollision(probe(f, c, 0.6))) h.fail("closed wide gate: a 0.6 wide person must be stopped at the seam");
        for (int l = 0; l < 2; l++) if (level.noCollision(probe(f, wide.feet(-2, l), 0.6))) h.fail("closed wide gate: a person must be stopped in cell " + l);
        setPhase(wide, -2, DoorPhase.OPENING);
        if (level.noCollision(probe(f, c, 0.6))) h.fail("an opening wide gate must still collide (the glass is still across the lane)");
        setPhase(wide, -2, DoorPhase.OPEN);
        // a 1.5 block wide probe fits through the whole opening: there is no pier, and no hidden collision between the housings
        if (!level.noCollision(probe(f, c, 1.5))) h.fail("open wide gate: a 1.5 block wide probe must pass (contiguous opening, no pier)");
        for (double w = 0.1; w <= 1.5; w += 0.1) if (!level.noCollision(probe(f, c, w))) h.fail("open wide gate: probe of width " + w + " must pass");
        // ... and the outer housings are real: a probe as wide as both cells collides
        if (level.noCollision(probe(f, c, 1.95))) h.fail("open wide gate: the end housings must still be solid");
        // the housings leave the clear width the contract documents (>= 1.55 blocks)
        if (!level.noCollision(probe(f, c, 1.55))) h.fail("open wide gate: clear width must be at least 1.55 blocks");
        // the same two cells of STANDARD doors keep their 4 px pier between the leaves
        LaneRig std = doorsOnly(h, f, DoorKind.STANDARD);
        Vec3 sc = seam(std, -2);
        setPhase(std, -2, DoorPhase.OPEN);
        if (level.noCollision(probe(f, sc, 0.6))) h.fail("control: two standard cells keep their pier, a person at the seam must be blocked");
        if (!level.noCollision(probe(f, std.feet(-2, 0), 0.6))) h.fail("control: but a person in the middle of a standard cell passes");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60) public static void wideOpeningNorth(GameTestHelper h) { openingIsContiguous(h, Direction.NORTH); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideOpeningEast(GameTestHelper h) { openingIsContiguous(h, Direction.EAST); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideOpeningSouth(GameTestHelper h) { openingIsContiguous(h, Direction.SOUTH); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideOpeningWest(GameTestHelper h) { openingIsContiguous(h, Direction.WEST); }

    /** A real (server-side) player walking along the lane at the seam: blocked when closed, through when open, and blocked by a standard pier. */
    private static void walkThrough(GameTestHelper h, Direction f) {
        LaneRig wide = doorsOnly(h, f, DoorKind.WIDE);
        ServerPlayer p = wide.player();
        Vec3 start = seam(wide, -4);
        double ahead = 3; // from the middle of cell a=-4 to the middle of a=-1: through the entry door line (the exit line stays shut)
        setPhase(wide, -2, DoorPhase.CLOSED);
        p.moveTo(start.x, start.y, start.z);
        double closedTravel = walk(p, f, ahead);
        if (closedTravel > 1.7) h.fail("a person must be stopped by the closed wide gate, travelled " + closedTravel);
        setPhase(wide, -2, DoorPhase.OPEN);
        p.moveTo(start.x, start.y, start.z);
        double openTravel = walk(p, f, ahead);
        if (openTravel < ahead - 0.05) h.fail("a person must walk straight through the open wide gate at its centre, travelled " + openTravel);
        // control: the same walk at the seam of two standard cells hits the pier
        LaneRig std = doorsOnly(h, f, DoorKind.STANDARD);
        setPhase(std, -2, DoorPhase.OPEN);
        Vec3 s2 = seam(std, -4);
        p.moveTo(s2.x, s2.y, s2.z);
        double pier = walk(p, f, ahead);
        if (pier > 1.7) h.fail("control: the pier of two standard cells must stop a person at the seam, travelled " + pier);
        h.succeed();
    }

    /** Server-side collision-resolved movement in small steps; returns how far along {@code f} the player got. */
    private static double walk(ServerPlayer p, Direction f, double distance) {
        Vec3 from = p.position();
        for (int i = 0; i < (int) (distance / 0.1); i++) p.move(MoverType.SELF, new Vec3(f.getStepX() * 0.1, 0, f.getStepZ() * 0.1));
        Vec3 d = p.position().subtract(from);
        return d.x * f.getStepX() + d.z * f.getStepZ();
    }

    @GameTest(template = "empty", timeoutTicks = 60) public static void wideWalkNorth(GameTestHelper h) { walkThrough(h, Direction.NORTH); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideWalkEast(GameTestHelper h) { walkThrough(h, Direction.EAST); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideWalkSouth(GameTestHelper h) { walkThrough(h, Direction.SOUTH); }
    @GameTest(template = "empty", timeoutTicks = 60) public static void wideWalkWest(GameTestHelper h) { walkThrough(h, Direction.WEST); }

    /** Variants share one machine: every style crosses identically and only the wide one has no pier. */
    private static void styleCrossing(GameTestHelper h, Direction f, DoorKind kind, int width) {
        LaneRig lane = new LaneRig(h, f, width, BOR_TO_AUR, kind);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        int l = width - 1;
        h.startSequence()
                .thenExecute(() -> {
                    if (lane.reader().lane() == null) lane.reader().tap(p); // forces an assembly if the first tick did not run yet
                    lane.tap(p);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail(kind + ": entry should open after an accepted scan; " + lane.dbg(p)); })
                .thenExecute(() -> {
                    for (int i = 0; i < width; i++) if (h.getBlockState(lane.rel(-2, i)).getValue(BlockGateDoor.PHASE) != DoorPhase.OPEN) h.fail(kind + ": every entry cell must open together");
                    lane.moveTo(p, -1, l);
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail(kind + ": exit should open after approval; " + lane.dbg(p)); })
                .thenExecute(() -> { if (lane.entry() != DoorPhase.CLOSED) h.fail(kind + ": entry must be closed behind the passenger"); lane.moveTo(p, 3, l); })
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail(kind + ": crossing recorded exactly once"); })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.CLOSED || lane.entry() != DoorPhase.CLOSED) h.fail(kind + ": lane resets"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void wideLaneCrossingNorth(GameTestHelper h) { styleCrossing(h, Direction.NORTH, DoorKind.WIDE, 2); }
    @GameTest(template = "empty", timeoutTicks = T) public static void wideLaneCrossingEast(GameTestHelper h) { styleCrossing(h, Direction.EAST, DoorKind.WIDE, 2); }
    @GameTest(template = "empty", timeoutTicks = T) public static void wideLaneCrossingSouth(GameTestHelper h) { styleCrossing(h, Direction.SOUTH, DoorKind.WIDE, 2); }
    @GameTest(template = "empty", timeoutTicks = T) public static void wideLaneCrossingWest(GameTestHelper h) { styleCrossing(h, Direction.WEST, DoorKind.WIDE, 2); }
    @GameTest(template = "empty", timeoutTicks = T) public static void compactLaneCrossing(GameTestHelper h) { styleCrossing(h, Direction.EAST, DoorKind.COMPACT, 1); }
    @GameTest(template = "empty", timeoutTicks = T) public static void premiumLaneCrossing(GameTestHelper h) { styleCrossing(h, Direction.SOUTH, DoorKind.PREMIUM, 1); }

    /** Every style's end-state collision: closed bar identical, open leaves the documented clear width, all four facings. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void styleCollisionContract(GameTestHelper h) {
        for (var style : io.github.alexpitcher.borderlink.block.GateStyle.values()) {
            for (Direction f : Direction.Plane.HORIZONTAL) {
                var closed = style.collision(DoorPart.SINGLE, f, false);
                var bar = io.github.alexpitcher.borderlink.block.GateStyle.STANDARD.closedShape(f);
                if (!closed.equals(bar) && !closed.bounds().equals(bar.bounds())) h.fail(style + "/" + f + ": every closed gate is the same 2 px bar");
                for (DoorPart part : style.paired() ? new DoorPart[]{DoorPart.LEFT, DoorPart.RIGHT} : new DoorPart[]{DoorPart.SINGLE}) {
                    var open = style.collision(part, f, true);
                    if (open.isEmpty()) h.fail(style + "/" + part + "/" + f + ": open still has its housings");
                    if (open.bounds().maxY > 1.5001) h.fail(style + ": housings are 24 px high");
                    double clear = style.clearWidth(part);
                    if (clear < 11) h.fail(style + "/" + part + ": clear width " + clear + " px is below the 11 px minimum (a 0.6 block person is 9.6 px)");
                }
            }
        }
        h.succeed();
    }

    // ------------------------------------------------------------------------------------------------ neighbours and refusal

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideLaneNextToStandardLane(GameTestHelper h) {
        LaneRig wide = new LaneRig(h, Direction.EAST, 2, BOR_TO_AUR, DoorKind.WIDE);
        // a standard lane directly to the left of the wide one: its doors are at l=2, its reader at l=3 (doors on its right)
        BlockState std = LaneRig.doorState(DoorKind.STANDARD, Direction.EAST, 0);
        h.setBlock(wide.rel(-2, 2), std);
        h.setBlock(wide.rel(1, 2), std);
        BlockPos rb = wide.rel(-2, 3);
        h.setBlock(rb, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST).setValue(BlockGateReader.DOORS_LEFT, false));
        ((BlockEntityGateReader) h.getBlockEntity(rb)).bind(BOR_TO_AUR);
        ServerPlayer p = wide.player();
        wide.give(p, "borealis");
        wide.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> wide.tap(p))
                .thenWaitUntil(() -> { if (wide.entry() != DoorPhase.OPEN) h.fail("wide entry should open"); })
                .thenExecute(() -> {
                    if (h.getBlockState(wide.rel(-2, 2)).getValue(BlockGateDoor.PHASE) != DoorPhase.CLOSED) h.fail("the neighbouring standard lane must stay closed");
                    wide.moveTo(p, -1, 1);
                })
                .thenWaitUntil(() -> { if (wide.exit() != DoorPhase.OPEN) h.fail("wide exit should open; " + wide.dbg(p)); })
                .thenExecute(() -> { if (h.getBlockState(wide.rel(1, 2)).getValue(BlockGateDoor.PHASE) != DoorPhase.CLOSED) h.fail("the neighbouring standard exit must stay closed"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideRefusalReturnsThroughTheEntry(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.WEST, 2, AUR_TO_BOR, DoorKind.WIDE);
        ServerPlayer p = lane.player();
        lane.give(p, "aurelia");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("expected refusal and return, was " + lane.reader().phase()); })
                .thenExecute(() -> {
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("the exit must never open for a refused passenger");
                    if (lane.entry() != DoorPhase.OPEN) h.fail("the entry stays open so the passenger can walk back out");
                    lane.moveTo(p, -4, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should reset after the passenger left, " + lane.dbg()); })
                .thenExecute(() -> { if (lane.crossingsOf(p) != 0) h.fail("a refusal is not a crossing"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideSecondPersonCannotJoin(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.NORTH, 2, BOR_TO_AUR, DoorKind.WIDE);
        ServerPlayer a = lane.player(), b = lane.player();
        lane.give(a, "borealis");
        lane.give(b, "borealis");
        lane.moveTo(a, -4, -1);
        lane.moveTo(b, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(a))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open for the first person"); })
                .thenExecute(() -> { lane.moveTo(a, -1, 0); lane.tap(b); })
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.crossingsOf(b) != 0) h.fail("the second person must not be admitted while the lane is busy");
                    if (lane.reader().phase() == GatePhase.IDLE) h.fail("the first person's transaction must go on");
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------ emergency, remote closure

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideEmergencyOpensEveryCell(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.SOUTH, 2, BOR_TO_AUR, DoorKind.WIDE);
        BlockPos power = lane.readerRel.relative(lane.facing.getOpposite()).atY(LaneRig.Y);
        h.startSequence()
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> {
                    for (int a : new int[]{-2, 1}) for (int l = 0; l < 2; l++) {
                        if (h.getBlockState(lane.rel(a, l)).getValue(BlockGateDoor.PHASE) != DoorPhase.OPEN) h.fail("emergency opens all four cells, " + lane.dbg());
                    }
                })
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.AIR))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane returns to idle after the emergency, " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideRemoteClosureAndReopen(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 2, BOR_TO_AUR, DoorKind.WIDE);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered yet"); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis()))
                .thenIdle(10)
                .thenExecute(() -> lane.tap(p))
                .thenIdle(30)
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("a remotely closed wide gate must not admit anyone, " + lane.dbg(p));
                    lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.NORMAL, "tester", System.currentTimeMillis());
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("reopened gate returns to idle, " + lane.dbg()); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("a reopened wide gate admits again, " + lane.dbg(p)); })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------ pairing integrity

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void widePairIsAllOrNothing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 2, null, DoorKind.WIDE);
        var level = h.getLevel();
        BlockPos readerAbs = h.absolutePos(lane.readerRel), secondAbs = h.absolutePos(lane.rel(-2, 0));
        BlockState right = level.getBlockState(secondAbs), left = level.getBlockState(h.absolutePos(lane.rel(-2, 1)));
        // everything below happens inside one tick and without neighbour updates (flag 2), so no door reacts to the broken pairing
        level.setBlock(secondAbs, left, 18); // two LEFT halves: not a pair
        var bad = io.github.alexpitcher.borderlink.block.LaneAssembler.assemble(level, readerAbs, Direction.EAST, true, 2);
        level.setBlock(secondAbs, right, 18);
        var good = io.github.alexpitcher.borderlink.block.LaneAssembler.assemble(level, readerAbs, Direction.EAST, true, 2);
        var narrow = io.github.alexpitcher.borderlink.block.LaneAssembler.assemble(level, readerAbs, Direction.EAST, true, 1);
        if (bad.valid() || bad.problem() == null || !bad.problem().contains("pair")) h.fail("two LEFT halves must not assemble a lane, problem=" + bad.problem());
        if (!good.valid()) h.fail("a matching pair assembles: " + good.problem());
        if (narrow.valid() || !narrow.problem().contains("pair")) h.fail("a wide half beside a width-1 reader is not a lane: " + narrow.problem());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void brokenHalfTakesItsPartner(GameTestHelper h) {
        LaneRig lane = doorsOnly(h, Direction.NORTH, DoorKind.WIDE);
        BlockPos a = lane.rel(-2, 0), b = lane.rel(-2, 1);
        h.getLevel().destroyBlock(h.absolutePos(a), false);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> { if (!h.getBlockState(b).isAir()) h.fail("the other half must go when one half is broken, found " + h.getBlockState(b)); })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------ copy / paste / restart

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wideLaneSurvivesStructureCopyRotationAndRestart(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 2, BOR_TO_AUR, DoorKind.WIDE);
        var level = h.getLevel();
        // capture the lane's blocks (reader + both door lines) with the template machinery that schematics and /clone use, paste it rotated
        BlockPos lo = h.absolutePos(new BlockPos(LaneRig.CX - 2, LaneRig.Y, LaneRig.CZ - 3)), hi = h.absolutePos(new BlockPos(LaneRig.CX + 1, LaneRig.Y + 3, LaneRig.CZ + 3));
        var tpl = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
        tpl.fillFromWorld(level, lo, hi.subtract(lo).offset(1, 1, 1), false, null);
        // The quarter-turned copy occupies x 2..8, z 7..10 of this test's own 11x11 volume (the original lane stands at x 3..6, z 4..6), so it
        // never reaches into a neighbouring test's volume. Rotation is about the template origin, hence the target in the corner.
        BlockPos target = h.absolutePos(new BlockPos(8, LaneRig.Y, 7));
        for (int x = 2; x <= 8; x++) for (int z = 7; z <= 10; z++) for (int y = 0; y <= 3; y++) level.setBlock(h.absolutePos(new BlockPos(x, LaneRig.Y + y, z)), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setRotation(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        tpl.placeInWorld(level, target, target, settings, level.getRandom(), 2);
        // find the pasted reader
        BlockPos pasted = null;
        for (BlockPos q : BlockPos.betweenClosed(h.absolutePos(new BlockPos(2, LaneRig.Y, 7)), h.absolutePos(new BlockPos(8, LaneRig.Y + 1, 10)))) {
            if (level.getBlockState(q).getBlock() instanceof BlockGateReader) { pasted = q.immutable(); break; }
        }
        if (pasted == null) { h.fail("the pasted structure has no reader"); return; }
        final BlockPos reader = pasted;
        BlockEntityGateReader copy = (BlockEntityGateReader) level.getBlockEntity(reader);
        Direction rotated = level.getBlockState(reader).getValue(BlockGateReader.FACING);
        if (rotated != Direction.SOUTH) h.fail("a clockwise quarter turn of an EAST lane faces SOUTH, found " + rotated);
        copy.bind(BOR_TO_AUR);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    if (copy.lane() == null) {
                        StringBuilder dump = new StringBuilder();
                        Direction fwd = level.getBlockState(reader).getValue(BlockGateReader.FACING);
                        Direction lat = io.github.alexpitcher.borderlink.block.LaneAssembler.lateral(fwd, level.getBlockState(reader).getValue(BlockGateReader.DOORS_LEFT));
                        for (int i = 0; i <= 5; i++) for (int k = 0; k <= 2; k++) {
                            BlockPos q = reader.relative(lat, k).relative(fwd, i);
                            dump.append(i).append('/').append(k).append('=').append(level.getBlockState(q).isAir() ? "air" : level.getBlockState(q).toString().replace("Block{borderlink:", "").replace("}", "")).append("; ");
                        }
                        h.fail("the rotated paste must assemble a valid wide lane: " + copy.problem() + " facing=" + fwd + " " + dump);
                    }
                    if (copy.equipmentId() == null || copy.equipmentId().equals(lane.reader().equipmentId())) h.fail("a copied gate gets its own identity");
                    // restart: rebuild the original controller from its saved data; the doors (block states) stay as they are
                    var tag = lane.reader().saveWithFullMetadata();
                    level.setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity.loadStatic(h.absolutePos(lane.readerRel), level.getBlockState(h.absolutePos(lane.readerRel)), tag));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (lane.reader().lane() == null) h.fail("the lane re-assembles after a controller restart: " + lane.reader().problem());
                    if (lane.reader().phase() != GatePhase.IDLE) h.fail("and is idle again: " + lane.dbg());
                })
                .thenSucceed();
    }
}
