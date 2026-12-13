package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Large-terminal scenarios: several prefab-built chamber lanes side by side, mock players crossing them at the same time, and
 * what happens to a lane's neighbours when it is closed, broken or abandoned. These are single-process GameTest simulations on a
 * real level with embedded-connection mock players; they are not a multiplayer session and say nothing about network latency,
 * real clients, or a dedicated server.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class TerminalScenarioGameTests {

    private static final int T = 900;
    private static final int Y = LaneRig.Y;

    /** A prefab lane facing SOUTH whose entry door is at (x, Y, 2): chamber z=3..4, exit door z=5. */
    private record Bay(TerminalRig t, BlockPos reader, BlockPos entry, BlockPos exit, BlockEntityGateReader be) {
        static Bay build(TerminalRig t, int x) {
            var b = CheckpointPrefab.place(t.h.getLevel(), t.h.absolutePos(new BlockPos(x, Y, 2)), Direction.SOUTH, Spec.DEFAULT, null);
            if (!b.placed()) t.h.fail("prefab refused: " + b.survey().issues());
            if (!b.laneValid()) t.h.fail("prefab lane invalid: " + b.laneProblem());
            var be = (BlockEntityGateReader) t.h.getLevel().getBlockEntity(b.reader());
            be.bind(TerminalRig.BOR_TO_AUR);
            return new Bay(t, new BlockPos(x - 1, Y, 2), new BlockPos(x, Y, 2), new BlockPos(x, Y, 5), be);
        }
        DoorPhase entryPhase() { return t.phase(entry); }
        DoorPhase exitPhase() { return t.phase(exit); }
        Vec3 at(int dz) { return t.h.absoluteVec(new Vec3(entry.getX() + 0.5, Y, entry.getZ() + dz + 0.5)); }
        void put(ServerPlayer p, int dz) { Vec3 v = at(dz); p.moveTo(v.x, v.y, v.z); }
        void tap(ServerPlayer p) { t.h.useBlock(reader, p); }
    }

    private static UUID give(TerminalRig t, ServerPlayer p) {
        var country = t.data.definitions().country("borderlink_example:borealis").orElseThrow();
        var r = Issuance.admin(t.data.passports(), country, p.getUUID(), p.getGameProfile().getName(), t.h.getLevel().getGameTime(), UUID.randomUUID());
        p.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
        return r.passport().id();
    }

    private static String dbg(TerminalRig t, Bay a, ServerPlayer p) {
        var ev = t.data.ledger().query(io.github.alexpitcher.borderlink.core.border.Scope.ALL, io.github.alexpitcher.borderlink.core.border.EventQuery.all(0, 20)).rows();
        return "phase=" + a.be.phase() + " zone=" + a.be.lane().layout().zoneOf(p.getX(), p.getY(), p.getZ()) + " reader=" + a.reader + " mine=" + ev.stream().filter(e -> p.getUUID().equals(e.playerId())).map(e -> e.outcome() + ":" + e.reason()).toList() + " " + " problem=" + a.be.problem() + " cp=" + a.be.checkpointId() + " pos=" + p.position() + " held=" + p.getMainHandItem();
    }

    private static long crossings(TerminalRig t, ServerPlayer p) { return t.data.crossings().forHolder(p.getUUID(), 1000).size(); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void twoPassengersCrossAdjacentLanesAtTheSameTime(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4), b = Bay.build(t, 8);
        ServerPlayer pa = LaneRig.mockPlayer(h), pb = LaneRig.mockPlayer(h);
        give(t, pa); give(t, pb);
        a.put(pa, -1); b.put(pb, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN || b.entryPhase() != DoorPhase.OPEN) h.fail("both entries must rest open"); })
                .thenExecute(() -> { a.put(pa, 2); b.put(pb, 2); })
                .thenWaitUntil(() -> {
                    if (a.be.phase() != GatePhase.AWAITING_PASSPORT || b.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("both lanes should await a passport: " + a.be.phase() + " / " + b.be.phase());
                })
                .thenExecute(() -> {
                    a.tap(pa);
                })
                .thenWaitUntil(() -> {
                    if (a.exitPhase() != DoorPhase.OPEN) h.fail("lane A exit should open for its own passenger: " + dbg(t, a, pa));
                    if (b.exitPhase() != DoorPhase.CLOSED) h.fail("lane B exit must stay closed: B has not tapped");
                    if (b.entryPhase() != DoorPhase.CLOSED) h.fail("lane B entry stays closed behind its own passenger");
                })
                .thenExecute(() -> { b.tap(pb); a.put(pa, 5); })
                .thenWaitUntil(() -> {
                    if (crossings(t, pa) != 1) h.fail("A's passenger should have one crossing, has " + crossings(t, pa));
                    if (b.exitPhase() != DoorPhase.OPEN) h.fail("lane B exit should open for its passenger");
                    if (crossings(t, pb) != 0) h.fail("B's passenger has not left yet");
                })
                .thenExecute(() -> b.put(pb, 5))
                .thenWaitUntil(() -> {
                    if (crossings(t, pb) != 1) h.fail("B's passenger should have one crossing");
                    if (crossings(t, pa) != 1) h.fail("A's passenger must not gain a second crossing: " + crossings(t, pa));
                })
                .thenWaitUntil(() -> {
                    if (a.entryPhase() != DoorPhase.OPEN || b.entryPhase() != DoorPhase.OPEN) h.fail("entries reopen when the lanes are empty");
                    if (a.exitPhase() != DoorPhase.CLOSED || b.exitPhase() != DoorPhase.CLOSED) h.fail("exits close behind");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerWithoutAPassportInOneLaneDoesNotOpenTheNeighbour(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4), b = Bay.build(t, 8);
        ServerPlayer pa = LaneRig.mockPlayer(h), pb = LaneRig.mockPlayer(h);
        give(t, pb);
        a.put(pa, -1); b.put(pb, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN) h.fail("entry open"); })
                .thenExecute(() -> { a.put(pa, 2); b.put(pb, 2); })
                .thenWaitUntil(() -> { if (a.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("A awaits"); })
                .thenExecute(() -> a.tap(pa))
                .thenExecute(() -> b.tap(pb))
                .thenWaitUntil(() -> { if (b.exitPhase() != DoorPhase.OPEN) h.fail("B's valid passenger should be let out"); })
                .thenExecute(() -> {
                    if (a.exitPhase() == DoorPhase.OPEN) h.fail("A's passenger has no passport; the exit must stay shut");
                    if (crossings(t, pa) != 0) h.fail("no crossing without a passport");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void closingAnOccupiedLaneLeavesTheNeighbourAlone(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4), b = Bay.build(t, 8);
        ServerPlayer pa = LaneRig.mockPlayer(h), pb = LaneRig.mockPlayer(h);
        give(t, pa); give(t, pb);
        a.put(pa, -1); b.put(pb, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN || b.entryPhase() != DoorPhase.OPEN) h.fail("entries open"); })
                .thenExecute(() -> { a.put(pa, 2); b.put(pb, 2); })
                .thenWaitUntil(() -> { if (a.be.phase() != GatePhase.AWAITING_PASSPORT || b.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("both await"); })
                .thenExecute(() -> t.data.bms().setOps(a.be.equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis()))
                .thenWaitUntil(() -> {
                    // someone is inside A: it must not strand them behind two shut doors
                    if (a.entryPhase() != DoorPhase.OPEN && a.exitPhase() != DoorPhase.OPEN) h.fail("a closed lane must give the person inside a way out: " + a.entryPhase() + "/" + a.exitPhase());
                })
                .thenExecute(() -> {
                    if (crossings(t, pa) != 0) h.fail("closing a lane must not record a crossing for the occupant");
                    b.tap(pb);
                })
                .thenWaitUntil(() -> { if (b.exitPhase() != DoorPhase.OPEN) h.fail("lane B is unaffected and must still process its passenger"); })
                .thenExecute(() -> b.put(pb, 5))
                .thenWaitUntil(() -> { if (crossings(t, pb) != 1) h.fail("B crossing recorded"); })
                .thenExecute(() -> a.put(pa, -1))
                .thenWaitUntil(() -> {
                    if (a.entryPhase() != DoorPhase.CLOSED || a.exitPhase() != DoorPhase.CLOSED) h.fail("once empty, the closed lane shuts both doors: " + a.entryPhase() + "/" + a.exitPhase());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void removingOneReaderDoesNotMoveTheNeighboursDoors(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4), b = Bay.build(t, 8);
        ServerPlayer pb = LaneRig.mockPlayer(h);
        give(t, pb);
        b.put(pb, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN || b.entryPhase() != DoorPhase.OPEN) h.fail("entries open"); })
                .thenExecute(() -> h.setBlock(a.reader, net.minecraft.world.level.block.Blocks.AIR))
                .thenExecute(() -> b.put(pb, 2))
                .thenWaitUntil(() -> { if (b.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("B still works: " + b.be.phase()); })
                .thenExecute(() -> b.tap(pb))
                .thenWaitUntil(() -> { if (b.exitPhase() != DoorPhase.OPEN) h.fail("B exit should open for its passenger"); })
                .thenExecute(() -> {
                    if (a.exitPhase() == DoorPhase.OPEN) h.fail("A's orphaned exit must not open because B cleared someone");
                    b.put(pb, 5);
                })
                .thenWaitUntil(() -> { if (crossings(t, pb) != 1) h.fail("B crossing recorded once"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerWhoLeavesMidTransactionFreesTheLane(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4);
        ServerPlayer p1 = LaneRig.mockPlayer(h), p2 = LaneRig.mockPlayer(h);
        give(t, p1); give(t, p2);
        a.put(p1, -1); p2.moveTo(a.at(-3).x, a.at(-3).y, a.at(-3).z);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN) h.fail("entry open"); })
                .thenExecute(() -> a.put(p1, 2))
                .thenWaitUntil(() -> { if (a.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("awaiting"); })
                .thenExecute(() -> p1.discard())
                .thenWaitUntil(() -> {
                    if (a.be.phase() != GatePhase.IDLE) h.fail("lane should reset after its passenger vanished: " + a.be.phase());
                    if (a.entryPhase() != DoorPhase.OPEN || a.exitPhase() != DoorPhase.CLOSED) h.fail("doors back to resting state");
                })
                .thenExecute(() -> {
                    if (crossings(t, p1) != 0) h.fail("a vanished passenger has no crossing");
                    a.put(p2, 2);
                })
                .thenWaitUntil(() -> { if (a.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("next passenger is served: " + a.be.phase()); })
                .thenExecute(() -> a.tap(p2))
                .thenWaitUntil(() -> { if (a.exitPhase() != DoorPhase.OPEN) h.fail("exit opens for the second passenger"); })
                .thenExecute(() -> a.put(p2, 5))
                .thenWaitUntil(() -> { if (crossings(t, p2) != 1) h.fail("second passenger crosses once"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerCannotCrossTwiceOnOnePass(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        Bay a = Bay.build(t, 4);
        ServerPlayer p = LaneRig.mockPlayer(h);
        give(t, p);
        a.put(p, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (a.entryPhase() != DoorPhase.OPEN) h.fail("entry open"); })
                .thenExecute(() -> a.put(p, 2))
                .thenWaitUntil(() -> { if (a.be.phase() != GatePhase.AWAITING_PASSPORT) h.fail("awaiting"); })
                .thenExecute(() -> { a.tap(p); a.tap(p); a.tap(p); })
                .thenWaitUntil(() -> { if (a.exitPhase() != DoorPhase.OPEN) h.fail("exit opens"); })
                .thenExecute(() -> a.put(p, 5))
                .thenWaitUntil(() -> { if (crossings(t, p) != 1) h.fail("one crossing, got " + crossings(t, p)); })
                .thenExecute(() -> { a.put(p, 6); })
                .thenWaitUntil(() -> { if (crossings(t, p) != 1) h.fail("no extra crossing from lingering: " + crossings(t, p)); })
                .thenSucceed();
    }
}
