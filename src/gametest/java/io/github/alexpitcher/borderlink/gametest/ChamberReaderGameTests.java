package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockConnecting;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** The reader-inside-the-chamber layout: sequence, refusal, safety, and the glass side walls. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class ChamberReaderGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_citizens_only";
    private static final int T = 900;

    private static void crossing(GameTestHelper h, Direction dir, int width, LaneRig.DoorKind kind) {
        LaneRig lane = LaneRig.chamber(h, dir, width, BOR_TO_AUR, kind);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(() -> {
                    if (lane.reader().lane() == null || lane.reader().lane().flow() != GateFlow.CHAMBER_SCAN) h.fail("expected a chamber-scan lane: " + lane.dbg());
                    if (lane.entry() != DoorPhase.OPEN) h.fail("entry must rest open: " + lane.dbg());
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("exit must rest closed");
                })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("waiting for the passport: " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("first gate must have closed behind the passenger");
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("exit stays closed until the scan");
                    lane.tap(p);
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open after approval: " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("entry stays closed");
                    if (lane.crossingsOf(p) != 0) h.fail("not crossed yet");
                    lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing should be recorded: " + lane.dbg(p)); })
                .thenWaitUntil(() -> {
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("exit closes behind");
                    if (lane.entry() != DoorPhase.OPEN) h.fail("entry reopens for the next passenger: " + lane.dbg());
                })
                .thenExecute(() -> {
                    var ev = lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().filter(e -> e.outcome() == Outcome.CLEARED).count() != 1) h.fail("one CLEARED BMS event expected: " + ev);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void chamberCrossingNorth(GameTestHelper h) { crossing(h, Direction.NORTH, 1, LaneRig.DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberCrossingEast(GameTestHelper h) { crossing(h, Direction.EAST, 1, LaneRig.DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberCrossingSouth(GameTestHelper h) { crossing(h, Direction.SOUTH, 1, LaneRig.DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberCrossingWest(GameTestHelper h) { crossing(h, Direction.WEST, 1, LaneRig.DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberAccessibleWide(GameTestHelper h) { crossing(h, Direction.SOUTH, 2, LaneRig.DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberWidePairedDoors(GameTestHelper h) { crossing(h, Direction.EAST, 2, LaneRig.DoorKind.WIDE); }
    @GameTest(template = "empty", timeoutTicks = T) public static void chamberCompactAndPremium(GameTestHelper h) { crossing(h, Direction.NORTH, 1, LaneRig.DoorKind.PREMIUM); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void refusedInsideReopensTheEntrance(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, AUR_TO_BOR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");   // wrong nationality for this lane
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("rest open: " + lane.dbg()); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + lane.dbg(p)); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("refusal must reopen the entrance: " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("exit must never open for a refused passenger");
                    if (lane.crossingsOf(p) != 0) h.fail("no crossing");
                    lane.moveTo(p, -4, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("idle again: " + lane.dbg()); })
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.OPEN) h.fail("rests open");
                    var ev = lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.REFUSED)) h.fail("refusal must be recorded in the BMS: " + ev);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void scanFromOutsideDoesNothingAndPocketPassportKeepsWaiting(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("rest open"); })
                .thenExecute(() -> lane.tap(p))
                .thenIdle(10)
                .thenExecute(() -> {
                    if (lane.reader().phase() != GatePhase.IDLE || lane.reader().machineForTests().hasActiveTransaction()) h.fail("a scan from outside must do nothing: " + lane.dbg());
                    lane.moveTo(p, -1, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + lane.dbg(p)); })
                .thenExecute(() -> {
                    var inv = p.getInventory();
                    inv.items.set(5, inv.items.get(0)); inv.items.set(0, net.minecraft.world.item.ItemStack.EMPTY);   // into the pocket
                    lane.tap(p);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("still waiting, not refused: " + lane.dbg(p));
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("entry stays closed while waiting");
                    var inv = p.getInventory();
                    inv.items.set(0, inv.items.get(5)); inv.items.set(5, net.minecraft.world.item.ItemStack.EMPTY);
                    lane.tap(p);
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("held passport is accepted: " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void redstoneEmergencyReleasesAWaitingPassenger(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.moveTo(p, -4, 0);
        BlockPos power = lane.rel(1, -2);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("rest open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + lane.dbg(p)); })
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN || lane.exit() != DoorPhase.OPEN) h.fail("both doors open in an emergency: " + lane.dbg()); })
                .thenExecute(() -> { h.setBlock(power, net.minecraft.world.level.block.Blocks.AIR); lane.moveTo(p, -4, 0); })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("recovers: " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void originalLayoutIsStillEntryScan(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    if (lane.reader().lane() == null || lane.reader().lane().flow() != GateFlow.ENTRY_SCAN) h.fail("an installed gate keeps its sequence: " + lane.dbg());
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("original gates rest closed");
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------ side walls

    private static boolean reachable(GameTestHelper h, LaneRig lane, int fromA, int toA, int l) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        BlockPos start = lane.rel(fromA, l), goal = lane.rel(toA, l);
        q.add(start); seen.add(start);
        while (!q.isEmpty()) {
            BlockPos c = q.poll();
            if (c.equals(goal)) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = c.relative(d);
                if (seen.contains(n) || Math.abs(n.getX() - LaneRig.CX) > 8 || Math.abs(n.getZ() - LaneRig.CZ) > 8) continue;
                var low = h.getBlockState(n);
                var high = h.getBlockState(n.above());
                if (!low.getCollisionShape(h.getLevel(), h.absolutePos(n)).isEmpty() || !high.getCollisionShape(h.getLevel(), h.absolutePos(n.above())).isEmpty()) continue;
                seen.add(n); q.add(n);
            }
        }
        return false;
    }

    private static void sides(GameTestHelper h, boolean chamberReader, int width) {
        LaneRig lane = chamberReader ? LaneRig.chamber(h, Direction.EAST, width, BOR_TO_AUR) : new LaneRig(h, Direction.EAST, width, BOR_TO_AUR);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    if (lane.reader().lane() == null) h.fail("lane valid: " + lane.dbg());
                    if (!reachable(h, lane, -4, -1, 0)) h.fail("test premise: with open sides a person can reach the chamber past the closed doors");
                    int placed = lane.reader().sealSides();
                    if (placed <= 0) h.fail("glass panels should have been placed");
                    var lanePos = lane.reader().lane();
                    var abs = h.absolutePos(lane.readerRel);
                    if (!LaneSides.open(h.getLevel(), lanePos, abs).isEmpty()) h.fail("no open side cell may remain: " + LaneSides.open(h.getLevel(), lanePos, abs));
                    if (reachable(h, lane, -4, -1, 0)) h.fail("after sealing nobody can reach the chamber from the side");
                    for (BlockPos c : LaneSides.cells(lanePos, abs)) {
                        var st = h.getLevel().getBlockState(c);
                        if (st.getBlock() instanceof BlockConnecting) {
                            double top = st.getCollisionShape(h.getLevel(), c).max(Direction.Axis.Y);
                            if (top < 1.5) h.fail("panel too low to be a barrier at " + c);
                        }
                    }
                    if (lane.reader().lane() == null || !lane.reader().problem().isEmpty()) h.fail("panels must not break the lane: " + lane.dbg());
                    for (BlockPos c : lane.reader().lane().chamberCells()) {
                        if (!h.getLevel().getBlockState(c).isAir()) h.fail("passage must stay clear at " + c);
                    }
                    // a continuous run: every pair of neighbouring panels along the lane is joined
                    Direction f = Direction.EAST;
                    for (BlockPos c : LaneSides.cells(lanePos, abs)) {
                        var st = h.getLevel().getBlockState(c);
                        var nx = h.getLevel().getBlockState(c.relative(f));
                        if (st.getBlock() instanceof BlockConnecting && nx.getBlock() instanceof BlockConnecting
                                && (!st.getValue(BlockConnecting.EAST) || !nx.getValue(BlockConnecting.WEST))) h.fail("neighbouring panels must connect at " + c);
                    }
                    // and the doors still work: a closed door line stays the only way through
                    if (lane.entry() == null) h.fail("doors intact");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200) public static void sealingChamberLaneBlocksTheWayAround(GameTestHelper h) { sides(h, true, 1); }
    @GameTest(template = "empty", timeoutTicks = 200) public static void sealingOriginalLaneBlocksTheWayAround(GameTestHelper h) { sides(h, false, 1); }
    @GameTest(template = "empty", timeoutTicks = 200) public static void sealingAccessibleLaneKeepsBothCellsClear(GameTestHelper h) { sides(h, true, 2); }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void glassJoinsDoorHousingsAndReaderButQueuePostsDoNot(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(2).thenExecute(() -> {
            var glass = (BlockConnecting) Blocks.GLASS_PARTITION.get();
            var post = (BlockConnecting) Blocks.QUEUE_POST.get();
            var doorState = h.getBlockState(lane.rel(-2, 0));
            var readerState = h.getBlockState(lane.readerRel);
            // the door is to the glass's side (north/south for east travel); the reader is ahead of it along the lane
            if (!glass.connectsAt(doorState, false, Direction.NORTH) || !glass.connectsAt(doorState, false, Direction.SOUTH)) h.fail("glass must meet a door housing at its side");
            if (glass.connectsAt(doorState, false, Direction.EAST) || glass.connectsAt(doorState, false, Direction.WEST)) h.fail("glass never closes onto a door's lane axis");
            // The reader faces EAST (travel); its screen and scan deck face WEST. A piece ahead of it (east of it) has the reader to its
            // west and joins the front; a piece behind it (west) has the reader to its east and must stop short of the screen.
            if (!glass.connectsAt(readerState, false, Direction.WEST)) h.fail("glass ahead of the reader must run into its front");
            if (glass.connectsAt(readerState, false, Direction.EAST)) h.fail("glass must never run into the reader's screen face");
            if (glass.connectsAt(readerState, false, Direction.NORTH) || glass.connectsAt(readerState, false, Direction.SOUTH)) h.fail("glass never joins a reader's side");
            if (post.connectsAt(doorState, false, Direction.NORTH) || post.connectsAt(readerState, false, Direction.EAST)) h.fail("queue posts stay decorative");
        }).thenSucceed();
    }

    /** The AABB of a cell's collision shape in world space. */
    private static net.minecraft.world.phys.AABB worldBox(GameTestHelper h, BlockPos rel) {
        BlockPos abs = h.absolutePos(rel);
        return h.getLevel().getBlockState(abs).getCollisionShape(h.getLevel(), abs).bounds().move(abs);
    }

    /**
     * Reported from play: the auto-built side wall of a chamber-reader gate ran into the middle of the reader's screen and hid it. The
     * wall now ends one post short of the screen. It must still seal (the gap to the reader is narrower than a player, 0.6) and must
     * not touch the reader.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sideWallStopsShortOfTheReadersScreenButStillSeals(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            lane.reader().sealSides();
            BlockPos behind = lane.rel(0, -1);   // the cell on the screen side of the reader (the chamber side)
            var st = h.getBlockState(behind);
            if (!(st.getBlock() instanceof BlockConnecting)) h.fail("the cell beside the screen still gets a glass post: " + st);
            if (st.getValue(BlockConnecting.EAST)) h.fail("the wall must not run into the reader's screen: " + st);
            if (!st.getValue(BlockConnecting.WEST)) h.fail("the wall still joins its own run: " + st);
            var wall = worldBox(h, behind);
            var reader = worldBox(h, lane.readerRel);
            double gap = reader.minX - wall.maxX;   // EAST travel: the screen side is the reader's west face
            if (gap <= 0) h.fail("the wall touches or overlaps the reader (gap " + gap + ")");
            if (gap >= 0.6) h.fail("a player (0.6 wide) could slip between the wall end and the reader (gap " + gap + ")");
            if (!LaneSides.open(h.getLevel(), lane.reader().lane(), h.absolutePos(lane.readerRel)).isEmpty()) h.fail("no side cell may stay open");
        }).thenSucceed();
    }

    /** A wall built before the rule changed still has the old arm into the screen; sealing again repairs it. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sealingAgainRepairsAnOldWallThatRanIntoTheScreen(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            lane.reader().sealSides();
            BlockPos behind = lane.rel(0, -1);
            h.setBlock(behind, h.getBlockState(behind).setValue(BlockConnecting.EAST, true));   // the saved state of an older wall
            if (!h.getBlockState(behind).getValue(BlockConnecting.EAST)) h.fail("test premise: the stale arm is set");
            lane.reader().sealSides();
            if (h.getBlockState(behind).getValue(BlockConnecting.EAST)) h.fail("sealing again must drop the arm into the screen");
        }).thenSucceed();
    }

    /** The other layout (reader beside the entry line, chamber ahead of it): the wall still runs into the reader's front, which has no screen. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sideWallStillJoinsTheFrontOfAnEntryScanReader(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            lane.reader().sealSides();
            var ahead = h.getBlockState(lane.rel(-1, -1));   // the cell ahead of the reader
            if (!(ahead.getBlock() instanceof BlockConnecting)) h.fail("glass ahead of the reader: " + ahead);
            if (!ahead.getValue(BlockConnecting.WEST)) h.fail("the wall joins the reader's front: " + ahead);
        }).thenSucceed();
    }

    /**
     * Smallest sideways distance (across the lane, EAST travel: Z) between the wall piece at {@code wallRel} and the door housings of the
     * door cell at {@code doorRel}, over the housing boxes that lie beside the wall along the lane. Open-door shape = the housings only.
     */
    private static double housingGap(GameTestHelper h, BlockPos wallRel, BlockPos doorRel) {
        BlockPos w = h.absolutePos(wallRel), d = h.absolutePos(doorRel);
        var wall = h.getLevel().getBlockState(w).getCollisionShape(h.getLevel(), w).move(w.getX(), w.getY(), w.getZ());
        var housings = io.github.alexpitcher.borderlink.block.GateStyle.STANDARD.openShape(io.github.alexpitcher.borderlink.block.DoorPart.SINGLE, Direction.EAST).move(d.getX(), d.getY(), d.getZ());
        double best = Double.MAX_VALUE;
        for (var a : wall.toAabbs()) for (var b : housings.toAabbs()) {
            // The stub arm of an old centred wall runs across the lane into the housing, so it always touches: the gap the report was
            // about is the one along the wall, between the housing and the post and the arms that run with the lane.
            if (a.maxZ - a.minZ > a.maxX - a.minX + 1e-9) continue;
            if (a.maxX <= b.minX || b.maxX <= a.minX) continue;   // not beside each other along the lane
            best = Math.min(best, Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ)));
        }
        return best;
    }

    /**
     * Reported from play, and left open by the design pass (#40): the auto-built glass stood in the middle of its cell, half a block
     * away from the door housings, whose outer face is the cell boundary. It now stands on the lane's edge of the cell: flush.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sealedGlassStandsFlushAgainstTheDoorHousings(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            // before: a centred piece is 0.4 block off the housings (the premise: this is the gap the report was about)
            BlockPos probe = lane.rel(-2, 1);
            h.setBlock(probe, Blocks.GLASS_PARTITION.get());
            double before = housingGap(h, probe, lane.rel(-2, 0));
            if (before < 0.3) h.fail("test premise: a centred panel is about 0.4 block from the housings, was " + before);
            lane.reader().sealSides();
            for (BlockPos wall : new BlockPos[]{lane.rel(-2, 1), lane.rel(-2, -1), lane.rel(1, 1)}) {
                var st = h.getBlockState(wall);
                if (!st.is(Blocks.GLASS_PARTITION.get())) h.fail("expected a glass panel at " + wall + ", found " + st);
            }
            double a = housingGap(h, lane.rel(-2, 1), lane.rel(-2, 0)), b = housingGap(h, lane.rel(-2, -1), lane.rel(-2, 0)), c = housingGap(h, lane.rel(1, 1), lane.rel(1, 0));
            if (a > 1e-6 || b > 1e-6 || c > 1e-6) h.fail("the glass must touch the housings, gaps in blocks: " + a + ", " + b + ", " + c);
        }).thenSucceed();
    }

    /** Every panel of a sealed lane stands against the lane, runs only along the wall (no stub arm towards the housings) and the run stays closed. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sealedPanelsStandOnTheLaneEdgeAndRunAlongTheWall(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            lane.reader().sealSides();
            var lanePos = lane.reader().lane();
            var readerAbs = h.absolutePos(lane.readerRel);
            int glass = 0;
            for (BlockPos c : LaneSides.cells(lanePos, readerAbs)) {
                var st = h.getLevel().getBlockState(c);
                if (!st.is(Blocks.GLASS_PARTITION.get())) continue;
                glass++;
                Direction towards = LaneSides.towardLane(lanePos, c);
                if (st.getValue(BlockConnecting.OFFSET).dir() != towards) h.fail("panel at " + c + " must stand on the lane's edge (" + towards + "): " + st);
                if (st.getValue(BlockConnecting.NORTH) || st.getValue(BlockConnecting.SOUTH)) h.fail("no stub arm across the lane at " + c + ": " + st);
            }
            if (glass < 5) h.fail("expected a wall of panels, found " + glass);
            if (!LaneSides.open(h.getLevel(), lanePos, readerAbs).isEmpty()) h.fail("no side cell may stay open");
            if (reachable(h, lane, -4, -1, 0)) h.fail("the lane edge wall still seals the chamber");
        }).thenSucceed();
    }

    /** Walls built before the flush state (centred, with a stub arm into the housing) are moved to the lane edge by sealing again. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sealingAgainMovesAnOldCentredWallToTheLaneEdge(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            lane.reader().sealSides();
            BlockPos wall = lane.rel(-2, 1);   // beside the entry door line
            h.setBlock(wall, h.getBlockState(wall).setValue(BlockConnecting.OFFSET, BlockConnecting.Offset.NONE).setValue(BlockConnecting.SOUTH, true));
            if (h.getBlockState(wall).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.NONE) h.fail("test premise: the old wall is centred");
            lane.reader().sealSides();
            var st = h.getBlockState(wall);
            if (st.getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.SOUTH) h.fail("the old wall moves to the lane edge: " + st);
            if (st.getValue(BlockConnecting.SOUTH)) h.fail("the stub arm into the housing is gone: " + st);
        }).thenSucceed();
    }

    /** A stack is drawn from the centred models, so putting a panel on top of a flush one resets it (and the stack is not left invisible). */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void stackingOnAFlushPanelResetsItToTheCentredVariant(GameTestHelper h) {
        BlockPos p = new BlockPos(2, 2, 2);
        h.setBlock(p, Blocks.GLASS_PARTITION.get().defaultBlockState().setValue(BlockConnecting.OFFSET, BlockConnecting.Offset.NORTH));
        h.setBlock(p.above(), Blocks.GLASS_PARTITION.get());
        if (h.getBlockState(p).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.NONE) h.fail("stacking resets the offset: " + h.getBlockState(p));
        if (!h.getBlockState(p).getValue(BlockConnecting.UP)) h.fail("stack joins: " + h.getBlockState(p));
        h.succeed();
    }

    /** Pasting a rotated or mirrored schematic turns the edge a panel stands on with it. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aFlushPanelTurnsItsEdgeWithRotationAndMirror(GameTestHelper h) {
        var north = Blocks.GLASS_PARTITION.get().defaultBlockState().setValue(BlockConnecting.OFFSET, BlockConnecting.Offset.NORTH);
        if (north.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.EAST) h.fail("clockwise 90: north -> east");
        if (north.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_180).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.SOUTH) h.fail("180: north -> south");
        if (north.rotate(net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.WEST) h.fail("counter-clockwise 90: north -> west");
        if (north.mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.SOUTH) h.fail("left-right mirror flips north/south");
        if (north.mirror(net.minecraft.world.level.block.Mirror.FRONT_BACK).getValue(BlockConnecting.OFFSET) != BlockConnecting.Offset.NORTH) h.fail("front-back mirror leaves north");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sealingNeverFillsAnotherLanesChamber(GameTestHelper h) {
        LaneRig a = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        // a second lane directly beside it, reader on its far side
        var door = Blocks.GATE_DOOR.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockGateDoor.FACING, Direction.EAST);
        h.setBlock(a.rel(-2, 1), door);
        h.setBlock(a.rel(1, 1), door);
        BlockPos rb = a.rel(1, 2);
        h.setBlock(rb, Blocks.GATE_READER.get().defaultBlockState()
                .setValue(io.github.alexpitcher.borderlink.block.BlockGateReader.FACING, Direction.EAST)
                .setValue(io.github.alexpitcher.borderlink.block.BlockGateReader.DOORS_LEFT, false));
        h.startSequence().thenIdle(3).thenExecute(() -> {
            a.reader().sealSides();
            for (int x = -1; x <= 0; x++) if (!h.getBlockState(a.rel(x, 1)).isAir()) h.fail("the neighbouring lane's chamber must stay clear at a=" + x);
            h.setBlock(a.rel(-1, -1), net.minecraft.world.level.block.Blocks.AIR);
        }).thenSucceed();
    }

    // ---- #147: a passport of another dimension's network -------------------------------------------------------------------------

    private static final String BOREALIS = "borderlink_example:borealis";
    private static java.util.List<io.github.alexpitcher.borderlink.core.territory.Region> borealisRegionsBefore = java.util.List.of();

    /** Runs whether the test passed or failed: the shared data goes back to what other tests expect. */
    @net.minecraft.gametest.framework.AfterBatch(batch = "networks")
    public static void restoreNetworks(net.minecraft.server.level.ServerLevel level) {
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(level.getServer());
        data.setPassportsAcrossDimensions(false);
        var map = data.territory().map();
        map.removeCountry(BOREALIS);
        for (var r : borealisRegionsBefore) map.applyBatch(java.util.List.of(new io.github.alexpitcher.borderlink.core.territory.Edit.Add(r.countryId(), r.dimension(), r.rect())), map.revision(), id -> true);
        borealisRegionsBefore = java.util.List.of();
    }

    @GameTest(template = "empty", timeoutTicks = 2 * T, batch = "networks")
    public static void aPassportOfAnotherDimensionsCountryIsRefusedAtTheGateUntilTheServerAcceptsThemAcross(GameTestHelper h) {
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        var map = lane.data.territory().map();
        borealisRegionsBefore = map.removeCountry(BOREALIS);
        // Borealis now exists only in the Nether; this gate is in the overworld.
        map.applyBatch(java.util.List.of(new io.github.alexpitcher.borderlink.core.territory.Edit.Add(BOREALIS, "minecraft:the_nether",
                new io.github.alexpitcher.borderlink.core.territory.Rect(0, 0, 49, 49))), map.revision(), id -> true);
        lane.data.setPassportsAcrossDimensions(false);
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("rest open: " + lane.dbg()); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + lane.dbg(p)); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("the refusal must reopen the entrance: " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("the exit must stay closed for another network's passport");
                    var ev = lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.REFUSED && e.reason().toLowerCase(java.util.Locale.ROOT).contains("other_network"))) h.fail("refused as OTHER_NETWORK: " + ev);
                    lane.data.setPassportsAcrossDimensions(true);
                    lane.moveTo(p, -4, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("idle again: " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await again: " + lane.dbg(p)); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("with passports accepted across dimensions the exit opens: " + lane.dbg(p)); })
                .thenSucceed();
    }
}
