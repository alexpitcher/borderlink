package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Failure and recovery scenarios: nobody may be trapped, nothing may be recorded that did not happen. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class SafetyGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    @GameTest(template = "empty", timeoutTicks = T)
    public static void restartDuringCheckReopensEntryAndRecordsNothing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.PROCESSING) h.fail("expected PROCESSING, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    // "Restart": serialise the controller exactly as the chunk save would, then replace it with a fresh
                    // instance loaded from that data. Doors are real blocks and keep whatever state they had.
                    BlockPos abs = h.absolutePos(lane.readerRel);
                    BlockState st = h.getLevel().getBlockState(abs);
                    var tag = lane.reader().saveWithFullMetadata();
                    BlockEntity fresh = BlockEntity.loadStatic(abs, st, tag);
                    if (fresh == null) h.fail("controller could not be reloaded");
                    h.getLevel().setBlockEntity(fresh);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("recovery should reopen the entry side, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must not open from an interrupted transaction");
                    if (lane.crossingsOf(p) != 0) h.fail("an interrupted transaction must not record a crossing");
                    lane.moveTo(p, -4, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should return to idle, " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void restartAfterApprovalDoesNotCrossWithoutExit(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> {
                    BlockPos abs = h.absolutePos(lane.readerRel);
                    var tag = lane.reader().saveWithFullMetadata();
                    h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.crossingsOf(p) != 0) h.fail("no crossing may be recorded: the passenger never left");
                    if (lane.entry() != DoorPhase.OPEN) h.fail("after recovery the passenger must be able to go back out, " + lane.dbg(p));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void playerVanishesDuringCheckLeavesLaneUsable(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        ServerPlayer q = lane.player();
        lane.give(q, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.PROCESSING) h.fail("expected PROCESSING"); })
                .thenExecute(() -> p.remove(Entity.RemovalReason.DISCARDED)) // logout / disconnect
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should be idle again, " + lane.dbg()); })
                .thenExecute(() -> {
                    if (lane.crossingsOf(p) != 0) h.fail("a vanished passenger must not be recorded as crossed");
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("doors should be closed on an empty lane");
                    lane.tap(q);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("the next passenger must be admitted"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokedWhileInChamberIsRefusedAtTheFinalCheck(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> { lane.moveTo(p, -1, 0); lane.data.passports().revoke(id, h.getLevel().getGameTime(), "revoked mid-transaction"); })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("expected a refusal, " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.document_revoked")) h.fail("reason should be revoked, was " + lane.reader().displayKey() + " " + lane.dbg(p));
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must stay closed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void redstoneEmergencyOpensBothDoorsAndRecovers(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos power = lane.rel(-2, -2);
        h.startSequence()
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN || lane.exit() != DoorPhase.OPEN) h.fail("both doors must open in an emergency, " + lane.dbg()); })
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.AIR))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should return to idle after the emergency, " + lane.dbg()); })
                .thenExecute(() -> { if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("doors should close again"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void exitDoesNotCloseOnSomeoneStandingInIt(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        ServerPlayer blocker = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> { lane.moveTo(blocker, 1, 0); lane.moveTo(p, 3, 0); }) // someone steps into the open exit doorway
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing should be recorded"); })
                .thenExecute(() -> { })
                .thenIdle(60)
                .thenExecute(() -> {
                    if (lane.exit() != DoorPhase.OPEN) h.fail("a door must never close on a person standing in it, " + lane.dbg());
                    lane.moveTo(blocker, 4, 0);
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.CLOSED) h.fail("exit should close once clear, " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void personInChamberWithoutTransactionIsReleased(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.moveTo(p, 0, 0); // e.g. squeezed in while the lane was out of service, or teleported in
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("an unexpected occupant must be given a way out, " + lane.dbg()); })
                .thenExecute(() -> lane.moveTo(p, -4, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should settle, " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void breakingTheReaderFailsOpen(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenExecute(() -> h.destroyBlock(lane.readerRel))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN || lane.exit() != DoorPhase.OPEN) h.fail("doors must fail open when the controller is removed"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void doorCollisionMatchesPhaseInAllDirections(GameTestHelper h) {
        AABB centre = new AABB(0.4, 0, 0.4, 0.6, 1.4, 0.6);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (DoorPhase ph : DoorPhase.values()) {
                BlockState s = Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, d).setValue(BlockGateDoor.PHASE, ph);
                var shape = s.getCollisionShape(h.getLevel(), BlockPos.ZERO);
                boolean blocksCentre = !shape.isEmpty() && shape.toAabbs().stream().anyMatch(b -> b.intersects(centre));
                if (ph.passable() == blocksCentre) h.fail(d + "/" + ph + ": passable=" + ph.passable() + " but centre blocked=" + blocksCentre);
                if (!ph.passable() && shape.max(Direction.Axis.Y) < 1.49) h.fail(d + "/" + ph + ": leaf must be 24px (1.5 blocks) high");
            }
        }
        h.succeed();
    }

    /** The visual redesign narrowed the open leaf line to two slim housings: a 0.7-block corridor must stay clear, in every direction. */
    @GameTest(template = "empty", timeoutTicks = T, batch = "door-shapes")
    public static void openDoorKeepsACorridorWiderThanAPlayerInAllDirections(GameTestHelper h) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            boolean alongX = d.getAxis() == Direction.Axis.X; // lateral axis is z when the lane runs along x
            AABB corridor = alongX ? new AABB(0, 0, 0.15, 1, 1.8, 0.85) : new AABB(0.15, 0, 0, 0.85, 1.8, 1);
            for (DoorPhase ph : DoorPhase.values()) {
                BlockState s = Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, d).setValue(BlockGateDoor.PHASE, ph);
                var shape = s.getCollisionShape(h.getLevel(), BlockPos.ZERO);
                boolean intrudes = shape.toAabbs().stream().anyMatch(b -> b.intersects(corridor));
                if (ph.passable() && intrudes) h.fail(d + "/" + ph + ": open door intrudes into the 0.7-block walking corridor");
                if (!ph.passable() && !intrudes) h.fail(d + "/" + ph + ": closed/moving door must block the corridor");
                if (ph.passable()) {
                    Direction.Axis lateral = alongX ? Direction.Axis.Z : Direction.Axis.X;
                    if (shape.min(lateral) > 0.001 || shape.max(lateral) < 0.999) h.fail(d + "/" + ph + ": open door must keep a housing on each side of the cell");
                    if (shape.max(Direction.Axis.Y) < 1.49) h.fail(d + "/" + ph + ": housings are 24px (1.5 blocks) high");
                }
            }
        }
        h.succeed();
    }
}
